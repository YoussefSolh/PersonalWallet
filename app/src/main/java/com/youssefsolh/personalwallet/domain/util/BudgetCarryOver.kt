package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import java.math.BigDecimal

/** The period of this budget that [moment] falls in. */
fun Periods.of(budget: Budget, moment: Long): ReportBuckets.Range = when (budget.period) {
    BudgetPeriod.MONTH -> month(moment)
    BudgetPeriod.WEEK -> week(moment)
    BudgetPeriod.TWO_WEEKS -> twoWeeks(moment, countedFrom = budget.startDate ?: budget.createdAt)
}

/**
 * What a budget takes along from its earlier periods. The rules:
 *
 * - What is left at the end of a period is added to the next one, and what was spent too much is
 *   taken from it. That goes on from period to period, without a limit in either direction.
 * - Counting starts with the period in which the budget was set or last changed, as a whole. How
 *   much the periods before would have had cannot be known, because only the present amount is
 *   stored. So a change of the amount, the category or the period starts it anew.
 * - Everything is calculated from the transactions each time, never stored. An entry that is
 *   added or corrected later counts in the period of its date, and with another first day of the
 *   month the periods are cut anew.
 */
object BudgetCarryOver {

    /** 1 January 2000. No budget is older, whatever a damaged file says. */
    private const val EARLIEST = 946_684_800_000L

    /** The time that counts: from the start of the first period to the end of the one before the current. */
    data class Past(val start: Long, val end: Long, val periods: Int)

    /** Null when the budget carries nothing over, or is still in its first period. */
    fun past(budget: Budget, periods: Periods, now: Long): Past? {
        if (!budget.carriesOver) return null
        val current = periods.of(budget, now)
        val first = periods.of(budget, budget.updatedAt.coerceAtLeast(EARLIEST).coerceAtMost(now))
        var count = 0
        var period = first
        while (period.start < current.start) {
            count++
            period = periods.of(budget, period.end + 1)
        }
        return if (count == 0) null else Past(first.start, current.start - 1, count)
    }

    /** [amount] is what each of the periods had, and [spent] what was spent in all of them together. */
    fun amount(past: Past, amount: BigDecimal, spent: BigDecimal): BigDecimal =
        amount * BigDecimal(past.periods) - spent
}
