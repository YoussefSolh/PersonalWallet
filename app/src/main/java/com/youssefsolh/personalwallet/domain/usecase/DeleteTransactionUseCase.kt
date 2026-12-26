package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject

/** A transaction as it was before it was deleted, so that the deletion can be undone. */
data class DeletedTransaction(
    val transaction: Transaction,
    /** The debt that was opened again because this transaction had settled it. */
    val reopenedDebtId: String? = null,
    /** False for one from an older version whose wallet was gone already. It comes back all the same. */
    val hadWallet: Boolean = true,
    /** The fee of a transfer, which was deleted with it. */
    val fee: Transaction? = null
)

class DeleteTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    private val fees = TransferFees(transactionRepository, balanceUpdater)

    /**
     * Returns what was deleted, or null when it already was. [fromDebt] is for a debt with a
     * person, a savings circle and a loan, which delete their own transactions; nobody else may.
     * [isShared] is for [SharedExpenseUseCase], which deletes the debts of a shared expense with it.
     */
    suspend operator fun invoke(transaction: Transaction, fromDebt: Boolean = false, isShared: Boolean = false): Result<DeletedTransaction?> = resultOf {
        transactionRunner.runInTransaction {
            // Reverse what is actually stored. Deleted rows are not returned, so a
            // repeated delete is a no-op instead of reversing the balance twice.
            val stored = transactionRepository.getTransactionById(transaction.id)
                ?: return@runInTransaction null

            if (stored.isDebt && stored.debtSettled) {
                throw DomainException(
                    DomainError.DEBT_SETTLED_CANNOT_DELETE,
                    "This debt has been settled. Delete its settlement first."
                )
            }

            if (!fromDebt) stored.requireNotElsewhere(transactionRepository)
            if (!isShared) stored.requireNotShared()

            balanceUpdater.withoutOverdrawingGoals(stored) { balanceUpdater.reverse(stored) }

            // Mark transaction as deleted (soft delete)
            val now = System.currentTimeMillis()
            transactionRepository.updateTransaction(stored.copy(isDeleted = true, updatedAt = now))

            // Deleting a settlement reopens the debt it settled
            val debt = transactionRepository.findDebtSettledBy(stored.id)
            if (debt != null) transactionRepository.reopenDebt(debt.id)
            val fee = fees.of(stored)?.also { fees.delete(it, now) }
            DeletedTransaction(stored, reopenedDebtId = debt?.id, hadWallet = balanceUpdater.canReturn(stored), fee = fee)
        }
    }
}
