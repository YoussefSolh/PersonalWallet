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
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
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
        /** The codes of currencies whose spending, or whose budgets, are missing here, because they have no exchange rate. */
        val withoutRate: List<String> = emptyList()
    )

    /** Can be called from the main thread, although a budget that carries over looks at years of transactions. */
    suspend operator fun invoke(now: Long): Result<Budgets> = withContext(background) { resultOf { status(now) } }

    private suspend fun status(now: Long): Budgets {
        val categories = categoryRepository.getAllCategoriesIncludingDeleted().first()
        val categoriesById = categories.associateBy { it.id }
        val tree = CategoryTree(categories)
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }
        val periods = getPeriods()

        val all = budgetRepository.getBudgets().first()
        // Nobody can say how much of a limit is used up when its currency has no rate
        val limits = all.mapNotNull { budget -> limitInDefault(budget, currencies)?.let { budget to it } }.toMap()
        val counted = limits.map { (budget, limit) ->
            Counted(
                budget = budget,
                limit = limit,
                categoryIds = if (budget.isForAllSpending) null else tree.withChildren(budget.categoryId),
                period = periods.of(budget, now),
                past = BudgetCarryOver.past(budget, periods, now)
            )
        }
        // One look at the transactions for all current periods, and one for what counts from earlier ones
        val amounts = reportAmounts.load(
            startDate = counted.minOfOrNull { it.period.start } ?: now,
            endDate = counted.maxOfOrNull { it.period.end } ?: now
        )
        val earlier = loadPast(counted.filter { it.past != null })

        return Budgets(
            currencyCode = amounts.defaultCurrencyCode,
            unit = amounts.unit,
            withoutRate = (amounts.withoutRate + earlier?.withoutRate.orEmpty() + (all - limits.keys).map { it.currency })
                .distinct().sorted(),
            budgets = counted.map { count ->
                val carriedOver = count.past?.let { past ->
                    BudgetCarryOver.amount(past, count.limit, count.spentIn(checkNotNull(earlier), past.start, past.end))
                }
                BudgetStatus(
                    budget = count.budget,
                    category = categoriesById[count.budget.categoryId],
                    limit = count.limit + (carriedOver ?: BigDecimal.ZERO),
                    spent = count.spentIn(amounts, count.period.start, count.period.end),
                    carriedOver = carriedOver ?: BigDecimal.ZERO,
                    start = count.period.start,
                    end = count.period.end,
                    daysLeft = periods.daysLeft(count.period, now)
                )
            }.sortedWith(compareByDescending<BudgetStatus> { it.fraction }.thenBy { it.budget.categoryId })
        )
    }

    /** What counts for a budget: when, and in which categories. Those are null when it is for all spending. */
    private class Counted(
        val budget: Budget,
        /** In the default currency. */
        val limit: BigDecimal,
        val categoryIds: Set<String>?,
        val period: ReportBuckets.Range,
        val past: BudgetCarryOver.Past?
    ) {
        fun spentIn(amounts: ReportAmounts.Period, start: Long, end: Long): BigDecimal = amounts.sum(
            amounts.rows.filter {
                it.transaction.type == TransactionType.EXPENSE && it.transaction.timestamp in start..end &&
                    (categoryIds == null || it.transaction.categoryId in categoryIds)
            }
        )
    }

    /** That can be years, so only what these budgets count is read. */
    private suspend fun loadPast(carrying: List<Counted>): ReportAmounts.Period? {
        val past = carrying.mapNotNull { it.past }.ifEmpty { return null }
        val categoryIds = carrying.map { it.categoryIds }
        return reportAmounts.load(
            startDate = past.minOf { it.start },
            endDate = past.maxOf { it.end },
            categoryIds = if (null in categoryIds) null else categoryIds.filterNotNull().flatten().toSet()
        )
    }

    /**
     * A budget is set in the default currency. When another one becomes the default, both have a
     * rate. A backup can bring one in a currency that has none on this phone: then this is null.
     */
    private fun limitInDefault(budget: Budget, currencies: Map<String, Currency>): BigDecimal? {
        val default = currencies.values.firstOrNull { it.isDefault } ?: return null
        return currencies[budget.currency]?.convert(budget.amount, default)
    }
}
