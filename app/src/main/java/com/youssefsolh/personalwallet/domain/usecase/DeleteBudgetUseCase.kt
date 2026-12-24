package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Deletes a budget. The transactions stay as they are. */
class DeleteBudgetUseCase @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(budget: Budget): Result<Unit> = resultOf { budgetRepository.deleteBudget(budget.id) }

    /** Brings it back. Returns false when its category has got another budget since: there is one for each. */
    suspend fun undo(budget: Budget): Result<Boolean> = resultOf {
        transactionRunner.runInTransaction {
            val isFree = budgetRepository.getBudgets().first().none { it.categoryId == budget.categoryId }
            if (isFree) budgetRepository.setBudget(budget)
            isFree
        }
    }
}
