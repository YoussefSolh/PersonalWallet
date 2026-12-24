package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.GoalPlan
import com.youssefsolh.personalwallet.domain.model.GoalStep
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.ReportBuckets.Range
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Works out what to put aside so that a goal is reached by its date.
 *
 * What is missing is spread evenly over the months that are left. In the last eight weeks it is
 * spread over the weeks, because a month says too little then. Whoever puts the part aside in
 * every step is on track all the time and has the whole amount on the date.
 */
object GoalPlanner {

    /**
     * The plan as of [now], or null when there is nothing to plan: no date, a date that has
     * passed, or nothing missing. It counts from the goal's [Wallet.createdAt].
     */
    fun plan(
        goal: Wallet,
        /** What went into the goal and out of it. */
        history: List<Transaction>,
        now: Long,
        zone: TimeZone = TimeZone.getDefault(),
        /** The month that a moment is in, and the week. */
        monthOf: (Long) -> Range = { ReportBuckets.unitContaining(it, ReportGranularity.MONTH, zone) },
        weekOf: (Long) -> Range = { ReportBuckets.unitContaining(it, ReportGranularity.WEEK, zone) }
    ): GoalPlan? {
        val target = goal.goalAmount ?: return null
        val date = goal.goalDate ?: return null
        val missing = target - goal.balance
        if (missing.signum() <= 0 || now > date) return null

        val decimals = decimalsOf(goal)
        fun savedSince(moment: Long): BigDecimal =
            history.filter { it.timestamp >= moment }.changesByWallet()[goal.id] ?: BigDecimal.ZERO

        val day = ReportBuckets.unitContaining(date, ReportGranularity.DAY, zone).start
        val isShort = date - goal.createdAt <= LAST_WEEKS
        val lastWeeksStart = if (isShort) goal.createdAt else date - LAST_WEEKS
        val isClose = isShort || now >= lastWeeksStart
        val months = if (isShort) emptyList() else stepsBetween(goal.createdAt, day, monthOf)
        val weeks = if (isClose) stepsBetween(lastWeeksStart, day, weekOf) else emptyList()

        val steps = if (isClose) weeks else months
        val stepsStart = if (isClose) lastWeeksStart else goal.createdAt
        val current = steps.firstOrNull { now in it.start..it.end }
        // What came before the first step is part of what was there. Money that was taken out again
        // does not make this step's part larger: it is spread over all of them
        val doneNow = current?.let { savedSince(maxOf(it.start, stepsStart)).max(BigDecimal.ZERO) } ?: BigDecimal.ZERO
        val left = steps.count { it.end >= now }.coerceAtLeast(1)
        // Rounded up, so that the parts are never a little short of the amount
        val part = (missing + doneNow).divide(BigDecimal(left), decimals, RoundingMode.CEILING)

        val atStart = (goal.balance - savedSince(goal.createdAt)).min(target)
        fun growing(from: BigDecimal, during: List<Range>, until: Long): BigDecimal = from + (target - from)
            .multiply(BigDecimal(during.count { it.end < until }))
            .divide(BigDecimal(during.size), decimals, RoundingMode.DOWN)
        val expected = when {
            isShort -> growing(atStart, weeks, now)
            !isClose -> growing(atStart, months, now)
            // Some go on with their part for the month, some take the weekly one: both are on track
            else -> growing(atStart, months, now).min(growing(growing(atStart, months, lastWeeksStart), weeks, now))
        }

        return GoalPlan(
            step = if (isClose) GoalStep.WEEK else GoalStep.MONTH,
            part = part,
            leftNow = current?.let { (part - doneNow).max(BigDecimal.ZERO) },
            stepsLeft = left,
            behind = (expected - goal.balance).max(BigDecimal.ZERO)
        )
    }

    /**
     * What a regular transfer has to bring each time, so that [missing] is there on [date]. Null
     * when its first date is later than that.
     */
    fun regularPart(goal: Wallet, missing: BigDecimal, date: Long, firstDate: Long, frequency: RecurrenceFrequency): BigDecimal? {
        val times = Recurrence.firstIndexAfter(date, firstDate, frequency, from = 0)
        return if (times == 0) null else missing.divide(BigDecimal(times), decimalsOf(goal), RoundingMode.CEILING)
    }

    /**
     * The calendar months (or weeks) from [start] to the beginning of the goal's [day] in which
     * something is put aside.
     *
     * The first and the last are usually not whole. Together they count for as many as they add
     * up to, so that it is six months from 24 December to 1 July, as anyone would count. The first
     * one only counts when at least half of it is left. Never empty.
     */
    private fun stepsBetween(start: Long, day: Long, unitOf: (Long) -> Range): List<Range> {
        val units = generateSequence(unitOf(start)) { unitOf(it.end + 1) }
            .takeWhile { it.start < day }
            .take(MAX_STEPS)
            .toList()
        if (units.size < 2) return listOf(unitOf(start))

        val first = units.first().let { (it.end + 1 - start).toDouble() / it.length }
        val last = units.last().let { (day - it.start).toDouble() / it.length }.coerceAtMost(1.0)
        val withFirst = first >= 0.5
        val withLast = (first + last).roundToInt() > (if (withFirst) 1 else 0)
        return units
            .drop(if (withFirst) 0 else 1)
            .dropLast(if (withLast) 0 else 1)
            .ifEmpty { listOf(units.last()) }
    }

    private val Range.length: Long get() = end + 1 - start

    /** Two are enough for a currency that has three. */
    private fun decimalsOf(goal: Wallet): Int = goal.currencyDecimals.coerceIn(0, 2)

    private const val LAST_WEEKS = 56L * 24 * 60 * 60 * 1000

    /** A hundred years of months. A later date comes from a file made elsewhere. */
    private const val MAX_STEPS = 1_200
}
