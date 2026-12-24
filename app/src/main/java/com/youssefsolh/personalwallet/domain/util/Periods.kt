package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import java.util.Calendar
import java.util.TimeZone

/**
 * Answers which period a day is in, the way the user counts: months from the day chosen in
 * Settings, which for many is the pay day, weeks from the first day of the week in their region,
 * and two weeks from a day of their choice.
 *
 * Budgets, reports and Home all ask here, so that they mean the same month. Nothing that is
 * stored depends on the answer: with another day the same transactions are only cut differently.
 *
 * To step from one period to the next, ask for the one that contains the moment after its end.
 */
class Periods(
    monthStartDay: Int = 1,
    private val zone: TimeZone = TimeZone.getDefault(),
    /** One of the constants of [Calendar], such as [Calendar.MONDAY]. */
    val firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek
) {
    /** From 1 to 31. A month with fewer days starts on its last one. */
    val monthStartDay: Int = monthStartDay.coerceIn(MONTH_START_DAYS)

    /** The period of this kind that [moment] falls in. Days and years are those of the calendar. */
    fun containing(moment: Long, unit: ReportGranularity): ReportBuckets.Range {
        val day = LocalDays.number(moment, zone)
        return when (unit) {
            ReportGranularity.DAY -> range(day, day + 1)
            ReportGranularity.WEEK -> {
                val first = day - (weekday(day) - firstDayOfWeek).mod(DAYS_IN_WEEK)
                range(first, first + DAYS_IN_WEEK)
            }
            ReportGranularity.MONTH -> monthOf(day)
            ReportGranularity.YEAR -> {
                val year = dateOf(day).get(Calendar.YEAR)
                range(dayNumber(year, Calendar.JANUARY, 1), dayNumber(year + 1, Calendar.JANUARY, 1))
            }
        }
    }

    fun month(moment: Long): ReportBuckets.Range = containing(moment, ReportGranularity.MONTH)

    fun week(moment: Long): ReportBuckets.Range = containing(moment, ReportGranularity.WEEK)

    /**
     * The two weeks that [moment] falls in, when such a period starts on the day of [countedFrom].
     * They reach back before that day as well, so that a pay day still to come can be chosen.
     */
    fun twoWeeks(moment: Long, countedFrom: Long): ReportBuckets.Range {
        val start = LocalDays.number(countedFrom, zone)
        val first = start + (LocalDays.number(moment, zone) - start).floorDiv(DAYS_IN_TWO_WEEKS) * DAYS_IN_TWO_WEEKS
        return range(first, first + DAYS_IN_TWO_WEEKS)
    }

    /** How many days of the period are left, with the day of [now] as one of them. */
    fun daysLeft(period: ReportBuckets.Range, now: Long): Int =
        (LocalDays.number(period.end, zone) - LocalDays.number(now, zone) + 1).coerceAtLeast(0).toInt()

    private fun monthOf(day: Long): ReportBuckets.Range {
        val date = dateOf(day)
        val year = date.get(Calendar.YEAR)
        val month = date.get(Calendar.MONTH)
        // Until the start day of this month has come, the one before is still going on
        val first = if (day >= monthStart(year, month)) month else month - 1
        return range(monthStart(year, first), monthStart(year, first + 1))
    }

    /** [month] may also be one before January or one after December. */
    private fun monthStart(year: Int, month: Int): Long {
        val first = dateOf(dayNumber(year, month, 1))
        val lastDay = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        return dayNumber(year, month, minOf(monthStartDay, lastDay))
    }

    private fun range(first: Long, firstOfNext: Long) =
        ReportBuckets.Range(LocalDays.start(first, zone), LocalDays.start(firstOfNext, zone) - 1)

    companion object {
        val MONTH_START_DAYS = 1..31
        private const val DAYS_IN_WEEK = 7
        private const val DAYS_IN_TWO_WEEKS = 14

        private val utc: TimeZone = TimeZone.getTimeZone("UTC")

        /** 1 January 1970 was a Thursday. */
        private fun weekday(day: Long): Int = (day + Calendar.THURSDAY - Calendar.SUNDAY).mod(DAYS_IN_WEEK) + Calendar.SUNDAY

        private fun dateOf(day: Long): Calendar =
            Calendar.getInstance(utc).apply { timeInMillis = day * LocalDays.DAY_MILLIS }

        private fun dayNumber(year: Int, month: Int, dayOfMonth: Int): Long = Calendar.getInstance(utc).apply {
            clear()
            set(year, month, dayOfMonth)
        }.timeInMillis.floorDiv(LocalDays.DAY_MILLIS)
    }
}
