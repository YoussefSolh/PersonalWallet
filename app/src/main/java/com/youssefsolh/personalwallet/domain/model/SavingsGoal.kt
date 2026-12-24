package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.isFinishedGoal
import java.math.BigDecimal
import java.math.RoundingMode

/** A savings goal the way the user sees it. It is stored as a [Wallet] of its own kind. */
data class SavingsGoal(
    val wallet: Wallet,
    /** What to put aside until the date. Null without a date, once it has passed, and when nothing is missing. */
    val plan: GoalPlan? = null,
    /** The date has passed and something is still missing. */
    val isOverdue: Boolean = false
) {
    private val label = GoalLabel.of(wallet.name)

    val id: String get() = wallet.id
    val symbol: String get() = label.symbol
    val name: String get() = label.name
    val saved: BigDecimal get() = wallet.balance

    /** Zero only in data made elsewhere: the form asks for an amount. */
    val target: BigDecimal get() = wallet.goalAmount ?: BigDecimal.ZERO
    val missing: BigDecimal get() = (target - saved).max(BigDecimal.ZERO)
    val isReached: Boolean get() = target.signum() > 0 && saved >= target
    val isFinished: Boolean get() = wallet.isFinishedGoal

    /** In whole per cent, rounded down: 100 means that it is reached. */
    val percent: Int
        get() = if (target.signum() <= 0 || saved.signum() <= 0) {
            0
        } else {
            saved.movePointRight(2).divide(target, 0, RoundingMode.DOWN).min(MAX_PERCENT).toInt()
        }

    /** The part of the way that is done, from 0 to 1. */
    val fraction: Float get() = (percent / 100f).coerceAtMost(1f)

    private companion object {
        val MAX_PERCENT = BigDecimal(9_999)
    }
}

enum class GoalStep { MONTH, WEEK }

/** How a goal is reached by its date, one step after the other. */
data class GoalPlan(
    /** Months, and weeks once the date is near. */
    val step: GoalStep,
    /** What to put aside in every step that is left, the current one included. */
    val part: BigDecimal,
    /**
     * What is missing of the part for the current step: zero once it is done. Null when the first
     * step is still to come, because the goal was made late in a month.
     */
    val leftNow: BigDecimal?,
    /** How many steps are left, the current one included. */
    val stepsLeft: Int,
    /** How much less is saved than an even pace would have brought by now. Zero for a goal that is on track. */
    val behind: BigDecimal
) {
    val isOnTrack: Boolean get() = behind.signum() == 0

    /** The part of this step is done. */
    val isDoneForNow: Boolean get() = leftNow?.signum() == 0

    /** What to offer when the user puts money aside. */
    val suggestion: BigDecimal get() = leftNow?.takeIf { it.signum() > 0 } ?: part
}
