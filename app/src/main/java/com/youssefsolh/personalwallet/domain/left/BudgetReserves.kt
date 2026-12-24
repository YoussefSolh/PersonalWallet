package com.youssefsolh.personalwallet.domain.left

import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.util.BudgetCarryOver
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.of
import java.math.BigDecimal
import java.math.RoundingMode

/** Something that is spent on a day, in the default currency. */
internal data class Spending(val day: Long, val categoryId: String, val amount: BigDecimal)

/**
 * What the budgets still have for the days until pay day. The rules:
 *
 * - What is left in a budget is spread evenly over the days that are left in its period, just as the
 *   budget itself says how much there is for a day. The days before pay day count. Periods that begin
 *   before pay day count in the same way, with all that they will have.
 * - Payments that are planned in the budget come first, those after pay day too. They are counted as
 *   payments, so only what is left after them is spread.
 * - An overspent budget has nothing left, and gives nothing back. If it carries over, its next period
 *   has less.
 * - A budget for a subcategory is a part of the one for its main category, and every budget is a part
 *   of the one for all spending. Of a budget and those inside it, the larger one counts: nothing is
 *   counted twice, and nothing that is set aside is forgotten.
 */
internal class BudgetReserves(
    private val budgets: List<BudgetStatus>,
    private val tree: CategoryTree,
    private val periods: Periods,
    private val now: Long,
    /** The day before pay day. */
    private val lastDay: Long,
    /** Those of the default currency. */
    private val decimals: Int,
    plannedUntil: (day: Long) -> List<Spending>,
    /** What is written down for a later day. Budgets count it in the period of its date. */
    private val later: List<Spending>
) {
    private val today = LocalDays.number(now)
    private val planned: List<Spending> = plannedUntil(budgets.maxOfOrNull(::lastDayThatMatters) ?: lastDay)
    private val own: Map<String, BudgetReserve> = budgets.associate { it.budget.id to reserveOf(it) }

    fun all(): List<BudgetReserve> = budgets.map { status ->
        val inside = inside(status).associateWith(::total).filterValues { it.signum() > 0 }
        val sum = inside.values.sumOf { it }
        own.getValue(status.budget.id).copy(amount = total(status) - sum, inside = sum, insideBudgets = inside.keys.toList())
    }

    /** Of a budget together with those inside it. */
    private fun total(status: BudgetStatus): BigDecimal =
        own.getValue(status.budget.id).amount.max(inside(status).sumOf(::total))

    /** The budgets that are directly inside this one. */
    private fun inside(status: BudgetStatus): List<BudgetStatus> = budgets.filter { other ->
        val budget = other.budget
        when {
            budget.id == status.budget.id || budget.isForAllSpending -> false
            status.budget.isForAllSpending -> budgets.none { it.budget.id != budget.id && isMainOf(it, other) }
            else -> isMainOf(status, other)
        }
    }

    private fun isMainOf(main: BudgetStatus, status: BudgetStatus): Boolean =
        tree.mainIdOf(status.budget.categoryId).let { it != status.budget.categoryId && it == main.budget.categoryId }

    /** What a budget has by itself, whatever is inside it. */
    private fun reserveOf(status: BudgetStatus): BudgetReserve {
        val budget = status.budget
        val counted = if (budget.isForAllSpending) null else tree.withChildren(budget.categoryId)
        fun List<Spending>.between(first: Long, last: Long): BigDecimal =
            filter { it.day in first..last && (counted == null || it.categoryId in counted) }.sumOf { it.amount }

        var period = periods.of(budget, now)
        val periodEnd = LocalDays.number(period.end)
        // A bill that is still waiting from an earlier period will take from what is carried over from there
        val countedSince = BudgetCarryOver.past(budget, periods, now)?.start ?: period.start
        val plannedNow = planned.between(LocalDays.number(countedSince), periodEnd)
        val days = (minOf(periodEnd, lastDay) - today + 1).coerceAtLeast(0)
        val daysLeft = periodEnd - today + 1

        var rest = status.remaining - plannedNow
        val forNow = share(rest, days, daysLeft)
        var forLater = BigDecimal.ZERO
        while (LocalDays.number(period.end) < lastDay) {
            period = periods.of(budget, period.end + 1)
            val first = LocalDays.number(period.start)
            val last = LocalDays.number(period.end)
            // What was spent too much moves on. What is left over has been counted, so nothing of it does
            val carriedOver = if (budget.carriesOver) rest.min(BigDecimal.ZERO) else BigDecimal.ZERO
            rest = status.limit - status.carriedOver + carriedOver - later.between(first, last) - planned.between(first, last)
            forLater += share(rest, minOf(last, lastDay) - first + 1, last - first + 1)
        }
        return BudgetReserve(
            status = status,
            // Rounded up, so that what is left is never a little too much
            amount = (forNow + forLater).setScale(decimals, RoundingMode.UP),
            planned = plannedNow,
            days = days.toInt(),
            daysLeft = daysLeft.toInt(),
            forLater = forLater.setScale(decimals, RoundingMode.UP)
        )
    }

    private fun lastDayThatMatters(status: BudgetStatus): Long =
        LocalDays.number(periods.of(status.budget, maxOf(now, LocalDays.start(lastDay))).end)

    private fun share(rest: BigDecimal, days: Long, of: Long): BigDecimal =
        if (rest.signum() <= 0) BigDecimal.ZERO else (rest * BigDecimal(days)).divide(BigDecimal(of), PRECISE, RoundingMode.DOWN)

    private companion object {
        /** So many decimals that the sum of a few shares is not rounded up by mistake. */
        const val PRECISE = 20
    }
}
