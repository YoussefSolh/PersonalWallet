package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import java.util.Calendar
import java.util.TimeZone

/**
 * Cuts a period into the calendar days, weeks, months or years it covers, in the
 * device's time zone and with the locale's first day of the week.
 */
object ReportBuckets {
    /** More steps than this no longer fit side by side on a phone. */
    const val MAX_BUCKETS = 14

    /** A stretch of time; [start] and [end] are its first and last millisecond. */
    data class Range(val start: Long, val end: Long)

    /** The whole calendar unit (day, week, month or year) that [moment] falls in. */
    fun unitContaining(
        moment: Long,
        granularity: ReportGranularity,
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek
    ): Range {
        val calendar = calendarFor(zone, firstDayOfWeek)
        calendar.timeInMillis = moment
        toStartOfUnit(calendar, granularity)
        val start = calendar.timeInMillis
        toNextUnit(calendar, granularity)
        return Range(start, calendar.timeInMillis - 1)
    }

    /**
     * The steps of [granularity] between [start] and [end], oldest first. The first and
     * the last step are cut off at the period's own bounds. Empty when the period is.
     */
    fun split(
        start: Long,
        end: Long,
        granularity: ReportGranularity,
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek
    ): List<Range> = splitUpTo(start, end, granularity, zone, firstDayOfWeek, Int.MAX_VALUE).orEmpty()

    /**
     * The finest step that cuts the period into at most [MAX_BUCKETS] pieces: days for up
     * to two weeks, then weeks, months and years.
     */
    fun granularityFor(
        start: Long,
        end: Long,
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek
    ): ReportGranularity =
        ReportGranularity.entries.firstOrNull { granularity ->
            splitUpTo(start, end, granularity, zone, firstDayOfWeek, MAX_BUCKETS) != null
        } ?: ReportGranularity.YEAR

    /** Like [split], but gives up and returns null once there are more than [limit] steps. */
    private fun splitUpTo(
        start: Long,
        end: Long,
        granularity: ReportGranularity,
        zone: TimeZone,
        firstDayOfWeek: Int,
        limit: Int
    ): List<Range>? {
        val ranges = mutableListOf<Range>()
        val calendar = calendarFor(zone, firstDayOfWeek)
        var stepStart = start
        while (stepStart <= end) {
            if (ranges.size == limit) return null
            calendar.timeInMillis = stepStart
            toStartOfUnit(calendar, granularity)
            toNextUnit(calendar, granularity)
            val nextStart = calendar.timeInMillis
            // A calendar that fails to move forward would loop for ever
            if (nextStart <= stepStart) return ranges
            ranges += Range(stepStart, minOf(nextStart - 1, end))
            stepStart = nextStart
        }
        return ranges
    }

    private fun calendarFor(zone: TimeZone, firstDayOfWeek: Int): Calendar =
        Calendar.getInstance(zone).apply { this.firstDayOfWeek = firstDayOfWeek }

    private fun toStartOfUnit(calendar: Calendar, granularity: ReportGranularity) {
        // The date first, then midnight. Where the clocks go forward at midnight a day
        // starts at 01:00, and counting whole days from there would arrive at 01:00 too
        when (granularity) {
            ReportGranularity.DAY -> Unit
            ReportGranularity.WEEK -> {
                val daysIntoWeek = (calendar.get(Calendar.DAY_OF_WEEK) - calendar.firstDayOfWeek + 7) % 7
                calendar.add(Calendar.DAY_OF_MONTH, -daysIntoWeek)
            }
            ReportGranularity.MONTH -> calendar.set(Calendar.DAY_OF_MONTH, 1)
            ReportGranularity.YEAR -> calendar.set(Calendar.DAY_OF_YEAR, 1)
        }
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
    }

    private fun toNextUnit(calendar: Calendar, granularity: ReportGranularity) {
        when (granularity) {
            ReportGranularity.DAY -> calendar.add(Calendar.DAY_OF_MONTH, 1)
            ReportGranularity.WEEK -> calendar.add(Calendar.DAY_OF_MONTH, 7)
            ReportGranularity.MONTH -> calendar.add(Calendar.MONTH, 1)
            ReportGranularity.YEAR -> calendar.add(Calendar.YEAR, 1)
        }
        // Adding keeps the time of day, which is 01:00 after a day whose midnight was
        // skipped: go back to the first moment of the unit arrived in
        toStartOfUnit(calendar, granularity)
    }
}
