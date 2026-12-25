package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.requireStorable
import java.math.BigDecimal
import java.util.UUID

/**
 * What a transfer cost is an expense of its own in the wallet that pays, so that balances, reports
 * and budgets count it like any other. It names its transfer and stays with it, whatever happens
 * to that. The other way round it does not: a transfer is complete without a fee.
 *
 * Callers must run these inside a [com.youssefsolh.personalwallet.domain.repository.TransactionRunner],
 * together with what they do to the transfer.
 */
internal class TransferFees(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater
) {
    suspend fun of(transaction: Transaction): Transaction? =
        if (transaction.type == TransactionType.TRANSFER) transactionRepository.findFeeOf(transaction.id) else null

    suspend fun add(transfer: Transaction, amount: BigDecimal, isChecked: Boolean = false) {
        val fee = Transaction(
            id = UUID.randomUUID().toString(),
            amount = amount,
            type = TransactionType.EXPENSE,
            // The screens name it, in the device's language
            description = "",
            categoryId = DefaultCategories.otherFor(TransactionType.EXPENSE),
            fromWalletId = transfer.fromWalletId,
            toWalletId = null,
            relatedTransactionId = transfer.id,
            timestamp = transfer.timestamp,
            // So it comes right below its transfer in every list
            createdAt = transfer.createdAt - 1,
            // An import that is undone takes back all its transfers, and then their fees as well
            importId = transfer.importId,
            isChecked = isChecked,
            // Money taken out with a card: the bank takes the fee there as well
            debitCardId = transfer.debitCardId
        )
        val toSave = balanceUpdater.prepare(fee).requireStorable()
        transactionRepository.insertTransaction(toSave)
        balanceUpdater.apply(toSave)
    }

    /** [now] is the same moment as for its transfer when that goes too: so they are known to belong together. */
    suspend fun delete(fee: Transaction, now: Long = System.currentTimeMillis()) {
        balanceUpdater.reverse(fee)
        transactionRepository.updateTransaction(fee.copy(isDeleted = true, updatedAt = now))
    }

    /**
     * What a [fee] that was deleted by itself comes back as: the fee of its transfer if that can take it,
     * otherwise an expense like any other. By now the transfer may be gone, or have another wallet or fee.
     */
    suspend fun returning(fee: Transaction): Transaction {
        val transfer = fee.relatedTransactionId?.let { transactionRepository.getTransactionById(it) }
        val canTakeIt = transfer != null && transfer.type == TransactionType.TRANSFER &&
            transfer.fromWalletId == fee.fromWalletId && of(transfer) == null
        if (!canTakeIt) return fee.copy(relatedTransactionId = null)
        val isSameDay = LocalDays.number(fee.timestamp) == LocalDays.number(transfer.timestamp)
        return fee.copy(timestamp = transfer.timestamp, isChecked = fee.isChecked && isSameDay)
    }

    /**
     * Brings a deleted [fee] back the way it was. It stays away when it was cleared away since, or when
     * the wallet that paid it is gone. Then its transfer comes back alone, which is complete without it.
     */
    suspend fun putBack(fee: Transaction) {
        if (transactionRepository.getTransactionById(fee.id) != null) return
        if (transactionRepository.getDeletedTransactionById(fee.id) == null || !balanceUpdater.canReturn(fee)) return
        transactionRepository.updateTransaction(fee.copy(isDeleted = false, updatedAt = System.currentTimeMillis()))
        balanceUpdater.apply(fee)
    }
}
