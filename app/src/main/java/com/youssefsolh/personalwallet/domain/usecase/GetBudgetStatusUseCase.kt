package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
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
        /** How the amounts are written. */
        val unit: MoneyUnit,
        /** The most used-up budget first. */
        val budgets: List<BudgetStatus>,
        /** The codes of currencies whose spending is missing here, because they have no exchange rate. */
        val withoutRate: List<String> = emptyList()
    )

    suspend operator fun invoke(now: Long): Result<Month> = resultOf {
        val month = ReportBuckets.unitContaining(now, ReportGranularity.MONTH)
        val period = reportAmounts.load(month.start, month.end)
        val spentByCategory = period.rows
            .filter { it.transaction.type == TransactionType.EXPENSE }
            .groupBy { it.transaction.categoryId }
            .mapValues { (_, rows) -> period.sum(rows) }
        val categories: Map<String, Category> =
            categoryRepository.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }

        Month(
            start = month.start,
            end = month.end,
            currencyCode = period.defaultCurrencyCode,
            unit = period.unit,
            withoutRate = period.withoutRate,
            budgets = budgetRepository.getBudgets().first().map { budget ->
                BudgetStatus(
                    budget = budget,
                    category = categories[budget.categoryId],
                    limit = limitInDefault(budget, currencies),
                    spent = spentByCategory[budget.categoryId] ?: period.sum(emptyList())
                )
            }.sortedWith(compareByDescending<BudgetStatus> { it.fraction }.thenBy { it.budget.categoryId })
        )
    }

    /**
     * A budget is set in the default currency. When another one becomes the default, both have a
     * rate, so the limit can always be converted. The fallback is for a damaged backup.
     */
    private fun limitInDefault(budget: Budget, currencies: Map<String, Currency>): BigDecimal {
        val default = currencies.values.firstOrNull { it.isDefault } ?: return budget.amount
        return currencies[budget.currency]?.convert(budget.amount, default) ?: budget.amount
    }
}
