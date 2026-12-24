package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.DataMaintenance
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.canReturnTo
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** A deleted transaction that can be put back. */
data class DeletedEntry(
    val row: ListedTransaction,
    /** For how many days it is still kept. */
    val daysLeft: Int,
    /** What a transfer cost. The two were deleted together, and stay together. */
    val fee: ListedTransaction? = null
) {
    val id: String get() = row.id
}

data class RecentlyDeleted(
    /** What was deleted last comes first. */
    val entries: List<DeletedEntry> = emptyList(),
    /** Those that can't be put back, see [RecentlyDeletedUseCase]. */
    val lostIds: List<String> = emptyList()
)

/**
 * What was deleted in the last days, to put it back or to delete it for good.
 *
 * Two kinds can't be put back. Income and expenses of a wallet that is gone would count nowhere; a
 * transfer can, as long as one of its wallets is there. As long as a wallet has another currency it
 * can't take them either, see [canReturnTo]. And money that was lent to somebody, or paid back, belongs
 * to a debt, which books it by itself.
 */
class RecentlyDeletedUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val attachmentRepository: AttachmentRepository,
    private val listTransactions: ListTransactionsUseCase,
    private val undoDelete: UndoDeleteTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    /** Follows every change. */
    suspend fun observe(now: Long): Flow<RecentlyDeleted> =
        combine(
            listTransactions(TransactionFilter(deletedSince = now - KEPT_MILLIS)), walletRepository.getAllWallets()
        ) { list, wallets ->
            val (possible, lost) = list.rows.toList().partition { it.item.transaction.belongsInto(wallets) }
            RecentlyDeleted(entries = entries(possible, now), lostIds = lost.map { it.id })
        }

    private fun Transaction.belongsInto(wallets: List<Wallet>): Boolean =
        categoryId !in SystemCategories.personDebtIds &&
            canReturnTo(from = wallets.find { it.id == fromWalletId }, to = wallets.find { it.id == toWalletId })

    private fun entries(rows: List<ListedTransaction>, now: Long): List<DeletedEntry> {
        val byId = rows.associateBy { it.id }
        val feesByTransfer = rows.filter { row ->
            val fee = row.item.transaction
            byId[fee.relatedTransactionId]?.let { fee.wentWith(it.item.transaction) } == true
        }.associateBy { it.item.transaction.relatedTransactionId }
        return (rows - feesByTransfer.values.toSet())
            .sortedByDescending { it.item.transaction.updatedAt }
            .map { DeletedEntry(it, daysLeft(it.item.transaction, now), fee = feesByTransfer[it.id]) }
    }

    private fun daysLeft(deleted: Transaction, now: Long): Int {
        val left = deleted.updatedAt + KEPT_MILLIS - now
        // A day that has begun counts. The clock may have been set back since
        return ((left + LocalDays.DAY_MILLIS - 1) / LocalDays.DAY_MILLIS).toInt().coerceIn(1, DataMaintenance.KEEP_DELETED_DAYS)
    }

    /**
     * Puts these back, with their photos and with their effect on the balances, all of them at once.
     * Returns how many had to stay: what settled a debt can only come back while that is open.
     */
    suspend fun putBack(ids: Set<String>): Result<Int> = resultOf {
        transactionRunner.runInTransaction {
            val wallets = walletRepository.getAllWallets().first()
            val (possible, lost) = findDeleted().partition { it.belongsInto(wallets) }
            // A debt before what settled it, and a transfer before its fee
            val inOrder = possible.filter { it.id in ids }.sortedBy { if (it.isDebt) 0 else if (it.isTransferFee) 2 else 1 }
            lost.count { it.id in ids } + inOrder.count { !putBack(it, possible) }
        }
    }

    /** Returns false if it has to stay. Its fee comes with it if it is among the [possible] ones. */
    private suspend fun putBack(transaction: Transaction, possible: List<Transaction>): Boolean {
        val settledDebtId = transaction.relatedTransactionId.takeIf { transaction.categoryId == SystemCategories.SETTLEMENT }
        if (settledDebtId != null) {
            val debt = transactionRepository.getTransactionById(settledDebtId)
            if (debt == null || !debt.isDebt || debt.debtSettled) return false
        }
        undoDelete(
            DeletedTransaction(
                transaction = if (transaction.isTransferFee) asFee(transaction) else transaction,
                reopenedDebtId = settledDebtId,
                fee = possible.firstOrNull { it.wentWith(transaction) }
            )
        ).getOrThrow()
        return true
    }

    /** A fee that comes back by itself: to its transfer if that can take it, otherwise as an expense like any other. */
    private suspend fun asFee(fee: Transaction): Transaction {
        val transfer = fee.relatedTransactionId?.let { transactionRepository.getTransactionById(it) }
        val canTakeIt = transfer != null && transfer.type == TransactionType.TRANSFER &&
            transfer.fromWalletId == fee.fromWalletId && transactionRepository.findFeeOf(transfer.id) == null
        return if (canTakeIt) fee.copy(timestamp = transfer.timestamp) else fee.copy(relatedTransactionId = null)
    }

    /** Removes these and their photos, so that nothing can bring them back. */
    suspend fun deleteForGood(ids: Set<String>): Result<Unit> = resultOf {
        val removed = transactionRunner.runInTransaction {
            val deleted = findDeleted()
            val chosen = deleted.filter { it.id in ids }
            val withFees = (chosen + deleted.filter { fee -> chosen.any { fee.wentWith(it) } }).map { it.id }.distinct()
            transactionRepository.removeDeleted(withFees)
            withFees
        }
        // What this leaves behind is cleared away when the app is opened next time
        resultOf { attachmentRepository.discardUnsaved(removed) }
    }

    private suspend fun findDeleted(): List<Transaction> = transactionRepository.search(TransactionFilter(deletedSince = 0L)).first()

    /** Whether this is the fee of [transfer] and was deleted with it, at the same moment, and not before. */
    private fun Transaction.wentWith(transfer: Transaction): Boolean =
        isTransferFee && relatedTransactionId == transfer.id && updatedAt == transfer.updatedAt

    private companion object {
        const val KEPT_MILLIS = DataMaintenance.KEEP_DELETED_DAYS * LocalDays.DAY_MILLIS
    }
}
