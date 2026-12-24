package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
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
            val transaction = deletion.transaction
            // Already back: undoing twice must not count the amount twice
            if (transactionRepository.getTransactionById(transaction.id) != null) return@runInTransaction

            deletion.reopenedDebtId?.let { debtId ->
                val debt = transactionRepository.getTransactionById(debtId)
                if (debt == null || !debt.isDebt || debt.debtSettled) {
                    throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "The debt was changed in the meantime")
                }
            }
            transactionRepository.updateTransaction(
                transaction.copy(isDeleted = false, updatedAt = System.currentTimeMillis())
            )
            balanceUpdater.apply(transaction)
            deletion.reopenedDebtId?.let { transactionRepository.settleDebt(it, transaction.id) }
            deletion.fee?.let { fees.putBack(it) }
        }
    }
}
