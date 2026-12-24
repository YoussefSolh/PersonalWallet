package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Saves the form of a budget, new or changed. There is one budget for a category: it takes the
 * place of another one.
 *
 * What a budget carries over counts from its last change, so saving the form without having
 * changed anything must not look like a change.
 */
class SaveBudgetUseCase @Inject constructor(private val budgetRepository: BudgetRepository) {

    suspend operator fun invoke(budget: Budget, now: Long): Result<Unit> = resultOf {
        val stored = budgetRepository.getBudgets().first().firstOrNull { it.id == budget.id }
        budgetRepository.setBudget(
            budget.copy(
                startDate = budget.startDate.takeIf { budget.period == BudgetPeriod.TWO_WEEKS },
                createdAt = stored?.createdAt ?: now,
                updatedAt = if (stored != null && isSame(stored, budget)) stored.updatedAt else now
            )
        )
    }

    private fun isSame(stored: Budget, budget: Budget): Boolean =
        stored.categoryId == budget.categoryId &&
            stored.amount.compareTo(budget.amount) == 0 &&
            stored.currency == budget.currency &&
            stored.carriesOver == budget.carriesOver &&
            stored.period == budget.period &&
            (budget.period != BudgetPeriod.TWO_WEEKS || dayOf(stored) == dayOf(budget))

    private fun dayOf(budget: Budget): Long = LocalDays.number(budget.startDate ?: budget.createdAt)
}
