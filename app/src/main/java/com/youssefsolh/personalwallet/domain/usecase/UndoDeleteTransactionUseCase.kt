package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/** Brings a deleted transaction back, with its fee, and with its effect on the balances and on the debt it settled. */
class UndoDeleteTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    private val fees = TransferFees(transactionRepository, balanceUpdater)

    suspend operator fun invoke(deletion: DeletedTransaction): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            // Already back: undoing twice must not count the amount twice
            if (transactionRepository.getTransactionById(deletion.transaction.id) != null) return@runInTransaction
            val kept = transactionRepository.getDeletedTransactionById(deletion.transaction.id)
                ?: throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "It was cleared away, or set aside by a restore")
            // The wallets it belongs to by now
            val deleted = deletion.transaction.copy(fromWalletId = kept.fromWalletId, toWalletId = kept.toWalletId)
            val transaction = if (deleted.isTransferFee) fees.returning(deleted) else deleted
            // A wallet takes its own transactions with it. This one would have been among them
            if (deletion.hadWallet && !balanceUpdater.canReturn(transaction)) {
                throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "The wallet was deleted, or has another currency by now")
            }

            deletion.reopenedDebtId?.let { debtId ->
                val debt = transactionRepository.getTransactionById(debtId)
                if (debt == null || !debt.isDebt || debt.debtSettled) {
                    throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "The debt was changed in the meantime")
                }
            }
            transactionRepository.updateTransaction(
                transaction.copy(isDeleted = false, updatedAt = System.currentTimeMillis())
            )
            balanceUpdater.withoutOverdrawingGoals(transaction) { balanceUpdater.apply(transaction) }
            deletion.reopenedDebtId?.let { transactionRepository.settleDebt(it, transaction.id) }
            deletion.fee?.let { fees.putBack(it) }
        }
    }
}
