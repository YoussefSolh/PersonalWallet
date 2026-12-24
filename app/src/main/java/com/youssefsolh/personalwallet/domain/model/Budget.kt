package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode

enum class BudgetPeriod {
    /** From the day the user's month starts on (Settings), the 1st unless changed. */
    MONTH,

    /** From the first day of the week in the user's region. */
    WEEK,

    /** For people who are paid every other week. Counted from [Budget.startDate]. */
    TWO_WEEKS
}

/** How much the user wants to spend on one category, or on everything, in a [period]. */
@Serializable
data class Budget(
    val id: String,
    /** A main category includes its subcategories. [ALL_SPENDING] stands for all categories together. */
    val categoryId: String,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** The currency the limit was set in. It keeps its value when the default currency changes. */
    val currency: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** When the budget was set or last changed. [carriesOver] counts from the period of this day on. */
    val updatedAt: Long = System.currentTimeMillis(),
    val period: BudgetPeriod = BudgetPeriod.MONTH,
    /** Any day on which the two weeks start, for [BudgetPeriod.TWO_WEEKS]. */
    val startDate: Long? = null,
    /** Whether what is left, or overspent, moves on to the next period. The rules are in BudgetCarryOver. */
    val carriesOver: Boolean = false
) {
    val isForAllSpending: Boolean get() = categoryId == ALL_SPENDING

    companion object {
        /** Stands where other budgets have the id of their category. */
        const val ALL_SPENDING = "all_spending"
    }
}

/** A budget next to what was spent in its current period, all in the default currency. */
data class BudgetStatus(
    val budget: Budget,
    /** Null when the category no longer exists, and for a budget for all spending. */
    val category: Category?,
    /** What may be spent in this period, with what earlier periods left over. */
    val limit: BigDecimal,
    val spent: BigDecimal,
    /** The part of [limit] that comes from earlier periods, below zero when they overspent. */
    val carriedOver: BigDecimal = BigDecimal.ZERO,
    /** First and last millisecond of the period. */
    val start: Long = 0L,
    val end: Long = 0L,
    /** How many days of the period are left, with today as one of them. */
    val daysLeft: Int = 0
) {
    val remaining: BigDecimal get() = limit - spent
    val isOver: Boolean get() = spent > limit

    /** Spending as a part of the limit: 1 is all of it, more than 1 is over. */
    val fraction: Float get() = if (limit.signum() > 0) (spent.toDouble() / limit.toDouble()).toFloat() else 1f

    /** Worth a word on Home. Also true for a budget that is over its limit. */
    val isCloseToLimit: Boolean get() = fraction >= CLOSE_TO_LIMIT

    /**
     * What can be spent on each day that is left, rounded down so that it is enough to the end.
     * Null when nothing is left to spend.
     */
    val perDay: BigDecimal?
        get() = if (daysLeft > 0 && remaining.signum() > 0) {
            remaining.divide(BigDecimal(daysLeft), remaining.scale(), RoundingMode.DOWN)
        } else {
            null
        }

    companion object {
        const val CLOSE_TO_LIMIT = 0.8f
    }
}
