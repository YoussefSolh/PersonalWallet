package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.BudgetCarryOver
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.of
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Every budget with what was spent in the period that it is in at a moment. Each has a period of
 * its own, see [com.youssefsolh.personalwallet.domain.util.Periods].
 */
class GetBudgetStatusUseCase @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val reportAmounts: ReportAmounts,
    private val getPeriods: GetPeriodsUseCase,
    // Tests can do without one, because they have no screen that would stand still
    @Background private val background: CoroutineDispatcher = Dispatchers.Unconfined
) {
    data class Budgets(
        /** The default currency, which all amounts are in. */
        val currencyCode: String,
        /** How the amounts are written. */
        val unit: MoneyUnit,
        /** The most used-up budget first. */
        val budgets: List<BudgetStatus>,
        /** The codes of currencies whose spending is missing here, because they have no exchange rate. */
        val withoutRate: List<String> = emptyList()
    )

    /** Can be called from the main thread, although a budget that carries over looks at years of transactions. */
    suspend operator fun invoke(now: Long): Result<Budgets> = withContext(background) { resultOf { status(now) } }

    private suspend fun status(now: Long): Budgets {
        val budgets = budgetRepository.getBudgets().first()
        val categories = categoryRepository.getAllCategoriesIncludingDeleted().first()
        val categoriesById = categories.associateBy { it.id }
        val tree = CategoryTree(categories)
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }
        val periods = getPeriods()

        val current = budgets.map { periods.of(it, now) }
        val past = budgets.map { BudgetCarryOver.past(it, periods, now) }
        // One look at the transactions, for the current periods and for all that count for later ones
        val amounts = reportAmounts.load(
            startDate = (current.map { it.start } + past.mapNotNull { it?.start }).minOrNull() ?: now,
            endDate = current.maxOfOrNull { it.end } ?: now
        )
        val expenses = amounts.rows.filter { it.transaction.type == TransactionType.EXPENSE }

        return Budgets(
            currencyCode = amounts.defaultCurrencyCode,
            unit = amounts.unit,
            withoutRate = amounts.withoutRate,
            budgets = budgets.mapIndexed { index, budget ->
                val counted = if (budget.isForAllSpending) null else tree.withChildren(budget.categoryId)
                fun spentBetween(start: Long, end: Long): BigDecimal = amounts.sum(
                    expenses.filter {
                        it.transaction.timestamp in start..end && (counted == null || it.transaction.categoryId in counted)
                    }
                )
                val period = current[index]
                val amount = limitInDefault(budget, currencies)
                val carriedOver = past[index]?.let { BudgetCarryOver.amount(it, amount, spentBetween(it.start, it.end)) }
                BudgetStatus(
                    budget = budget,
                    category = categoriesById[budget.categoryId],
                    limit = amount + (carriedOver ?: BigDecimal.ZERO),
                    spent = spentBetween(period.start, period.end),
                    carriedOver = carriedOver ?: BigDecimal.ZERO,
                    start = period.start,
                    end = period.end,
                    daysLeft = periods.daysLeft(period, now)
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
