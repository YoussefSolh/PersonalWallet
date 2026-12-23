package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

/** Every budget with what was spent in its category in the calendar month around a moment. */
class GetBudgetStatusUseCase @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val reportAmounts: ReportAmounts
) {
    data class Month(
        val start: Long,
        val end: Long,
        val currencyCode: String,
        val currencySymbol: String,
        /** The most used-up budget first. */
        val budgets: List<BudgetStatus>
    )

    suspend operator fun invoke(now: Long): Result<Month> = resultOf {
        val month = ReportBuckets.unitContaining(now, ReportGranularity.MONTH)
        val period = reportAmounts.load(month.start, month.end)
        val spentByCategory = period.rows
            .filter { it.transaction.type == TransactionType.EXPENSE }
            .groupBy { it.transaction.categoryId }
            .mapValues { (_, rows) -> ReportAmounts.sum(rows) }
        val categories: Map<String, Category> =
            categoryRepository.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }

        Month(
            start = month.start,
            end = month.end,
            currencyCode = period.defaultCurrencyCode,
            currencySymbol = period.defaultCurrencySymbol,
            budgets = budgetRepository.getBudgets().first().map { budget ->
                BudgetStatus(
                    budget = budget,
                    category = categories[budget.categoryId],
                    limit = limitInDefault(budget, currencies),
                    spent = spentByCategory[budget.categoryId] ?: BigDecimal.ZERO.setScale(2)
                )
            }.sortedWith(compareByDescending<BudgetStatus> { it.fraction }.thenBy { it.budget.categoryId })
        )
    }

    private fun limitInDefault(budget: Budget, currencies: Map<String, Currency>): BigDecimal {
        val currency = currencies[budget.currency]
        val converted = if (currency == null || currency.isDefault || currency.exchangeRateToDefault.signum() <= 0) {
            budget.amount
        } else {
            currency.toDefault(budget.amount)
        }
        return converted.setScale(2, RoundingMode.HALF_UP)
    }
}
