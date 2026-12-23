package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject

class DeleteTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(transaction: Transaction): Result<Unit> {
        return try {
            transactionRunner.runInTransaction {
                // Reverse what is actually stored. Deleted rows are not returned, so a
                // repeated delete is a no-op instead of reversing the balance twice.
                val stored = transactionRepository.getTransactionById(transaction.id)
                    ?: return@runInTransaction

                if (stored.isDebt && stored.debtSettled) {
                    throw DomainException(
                        DomainError.DEBT_SETTLED_CANNOT_DELETE,
                        "This debt has been settled. Delete its settlement first."
                    )
                }

                balanceUpdater.reverse(stored)

                // Mark transaction as deleted (soft delete)
                transactionRepository.updateTransaction(
                    stored.copy(
                        isDeleted = true,
                        updatedAt = System.currentTimeMillis()
                    )
                )

                // Deleting a settlement reopens the debt it settled
                transactionRepository.findDebtSettledBy(stored.id)?.let { debt ->
                    transactionRepository.reopenDebt(debt.id)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
