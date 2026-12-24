package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ReportBucketsTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val newYork = TimeZone.getTimeZone("America/New_York")

    private fun at(
        zone: TimeZone,
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 0,
        minute: Int = 0,
        second: Int = 0,
        millis: Int = 0
    ): Long = Calendar.getInstance(zone).apply {
        clear()
        set(year, month, day, hour, minute, second)
        set(Calendar.MILLISECOND, millis)
    }.timeInMillis

    private fun endOfDay(zone: TimeZone, year: Int, month: Int, day: Int) = at(zone, year, month, day + 1) - 1

    private fun split(start: Long, end: Long, granularity: ReportGranularity, firstDayOfWeek: Int = Calendar.MONDAY, zone: TimeZone = utc) =
        ReportBuckets.split(start, end, granularity, zone, firstDayOfWeek)

    /** Every moment of the period is in exactly one step. */
    private fun assertCoversWithoutGaps(ranges: List<ReportBuckets.Range>, start: Long, end: Long) {
        assertThat(ranges.first().start).isEqualTo(start)
        assertThat(ranges.last().end).isEqualTo(end)
        ranges.zipWithNext { a, b -> assertThat(b.start).isEqualTo(a.end + 1) }
        ranges.forEach { assertThat(it.start).isAtMost(it.end) }
    }

    @Test
    fun `the month a moment falls in runs from its first to its last millisecond`() {
        val range = ReportBuckets.unitContaining(at(utc, 2026, Calendar.MARCH, 15, 10, 30), ReportGranularity.MONTH, utc, Calendar.MONDAY)

        assertThat(range.start).isEqualTo(at(utc, 2026, Calendar.MARCH, 1))
        assertThat(range.end).isEqualTo(at(utc, 2026, Calendar.MARCH, 31, 23, 59, 59, 999))
    }

    @Test
    fun `the week depends on which day the locale starts it on`() {
        // 15 March 2026 is a Sunday
        val sunday = at(utc, 2026, Calendar.MARCH, 15, 12)

        val mondayFirst = ReportBuckets.unitContaining(sunday, ReportGranularity.WEEK, utc, Calendar.MONDAY)
        assertThat(mondayFirst.start).isEqualTo(at(utc, 2026, Calendar.MARCH, 9))
        assertThat(mondayFirst.end).isEqualTo(endOfDay(utc, 2026, Calendar.MARCH, 15))

        val sundayFirst = ReportBuckets.unitContaining(sunday, ReportGranularity.WEEK, utc, Calendar.SUNDAY)
        assertThat(sundayFirst.start).isEqualTo(at(utc, 2026, Calendar.MARCH, 15))
        assertThat(sundayFirst.end).isEqualTo(endOfDay(utc, 2026, Calendar.MARCH, 21))
    }

    @Test
    fun `a week can run across the end of a year`() {
        // 1 January 2026 is a Thursday
        val range = ReportBuckets.unitContaining(at(utc, 2026, Calendar.JANUARY, 1, 8), ReportGranularity.WEEK, utc, Calendar.MONDAY)

        assertThat(range.start).isEqualTo(at(utc, 2025, Calendar.DECEMBER, 29))
        assertThat(range.end).isEqualTo(endOfDay(utc, 2026, Calendar.JANUARY, 4))
    }

    @Test
    fun `the year and the day a moment falls in`() {
        val moment = at(newYork, 2026, Calendar.JULY, 4, 22, 15)

        val year = ReportBuckets.unitContaining(moment, ReportGranularity.YEAR, newYork, Calendar.SUNDAY)
        assertThat(year.start).isEqualTo(at(newYork, 2026, Calendar.JANUARY, 1))
        assertThat(year.end).isEqualTo(at(newYork, 2027, Calendar.JANUARY, 1) - 1)

        // The day is the one in the given time zone, not the UTC day (which is already 5 July)
        val day = ReportBuckets.unitContaining(moment, ReportGranularity.DAY, newYork, Calendar.SUNDAY)
        assertThat(day.start).isEqualTo(at(newYork, 2026, Calendar.JULY, 4))
        assertThat(day.end).isEqualTo(endOfDay(newYork, 2026, Calendar.JULY, 4))
    }

    @Test
    fun `a week is cut into its seven days`() {
        val start = at(utc, 2026, Calendar.MARCH, 9)
        val end = endOfDay(utc, 2026, Calendar.MARCH, 15)

        val days = split(start, end, ReportGranularity.DAY)

        assertThat(days).hasSize(7)
        assertCoversWithoutGaps(days, start, end)
        assertThat(days[2]).isEqualTo(
            ReportBuckets.Range(at(utc, 2026, Calendar.MARCH, 11), endOfDay(utc, 2026, Calendar.MARCH, 11))
        )
    }

    @Test
    fun `a month is cut into weeks, with short ones at its ends`() {
        val start = at(utc, 2026, Calendar.MARCH, 1)
        val end = endOfDay(utc, 2026, Calendar.MARCH, 31)

        // Monday first: Sunday 1 March is the tail of a week that began in February
        val mondayFirst = split(start, end, ReportGranularity.WEEK, Calendar.MONDAY)
        assertThat(mondayFirst).hasSize(6)
        assertCoversWithoutGaps(mondayFirst, start, end)
        assertThat(mondayFirst[0].end).isEqualTo(endOfDay(utc, 2026, Calendar.MARCH, 1))
        assertThat(mondayFirst[1].start).isEqualTo(at(utc, 2026, Calendar.MARCH, 2))
        assertThat(mondayFirst[5].start).isEqualTo(at(utc, 2026, Calendar.MARCH, 30))

        val sundayFirst = split(start, end, ReportGranularity.WEEK, Calendar.SUNDAY)
        assertThat(sundayFirst).hasSize(5)
        assertCoversWithoutGaps(sundayFirst, start, end)
        assertThat(sundayFirst[0].end).isEqualTo(endOfDay(utc, 2026, Calendar.MARCH, 7))
        assertThat(sundayFirst[4].start).isEqualTo(at(utc, 2026, Calendar.MARCH, 29))
    }

    @Test
    fun `a year is cut into its twelve months`() {
        val start = at(utc, 2026, Calendar.JANUARY, 1)
        val end = at(utc, 2027, Calendar.JANUARY, 1) - 1

        val months = split(start, end, ReportGranularity.MONTH)

        assertThat(months).hasSize(12)
        assertCoversWithoutGaps(months, start, end)
        assertThat(months[1].start).isEqualTo(at(utc, 2026, Calendar.FEBRUARY, 1))
        assertThat(months[1].end).isEqualTo(endOfDay(utc, 2026, Calendar.FEBRUARY, 28))
    }

    @Test
    fun `a period that starts and ends mid-day keeps its own bounds`() {
        val start = at(utc, 2026, Calendar.MARCH, 10, 12)
        val end = at(utc, 2026, Calendar.MARCH, 12, 8)

        val days = split(start, end, ReportGranularity.DAY)

        assertThat(days).hasSize(3)
        assertCoversWithoutGaps(days, start, end)
        assertThat(days[1]).isEqualTo(
            ReportBuckets.Range(at(utc, 2026, Calendar.MARCH, 11), endOfDay(utc, 2026, Calendar.MARCH, 11))
        )
    }

    @Test
    fun `days stay whole when the clocks change`() {
        // Clocks in New York go forward on Sunday 8 March 2026
        val start = at(newYork, 2026, Calendar.MARCH, 2)
        val end = endOfDay(newYork, 2026, Calendar.MARCH, 15)

        val days = split(start, end, ReportGranularity.DAY, Calendar.SUNDAY, newYork)

        assertThat(days).hasSize(14)
        assertCoversWithoutGaps(days, start, end)
        val shortDay = days[6]
        assertThat(shortDay.start).isEqualTo(at(newYork, 2026, Calendar.MARCH, 8))
        assertThat(shortDay.end - shortDay.start + 1).isEqualTo(23L * 60 * 60 * 1000)
    }

    @Test
    fun `a day that starts at one o'clock still ends at midnight`() {
        // In Lebanon the clocks go from 00:00 straight to 01:00 on the last Sunday of March
        val beirut = TimeZone.getTimeZone("Asia/Beirut")
        val firstMoment = at(utc, 2026, Calendar.MARCH, 28, 22)
        val nextMidnight = at(utc, 2026, Calendar.MARCH, 29, 21)

        val day = ReportBuckets.unitContaining(at(beirut, 2026, Calendar.MARCH, 29, 12), ReportGranularity.DAY, beirut, Calendar.MONDAY)
        assertThat(day.start).isEqualTo(firstMoment)
        assertThat(day.end).isEqualTo(nextMidnight - 1)
        assertThat(day.end - day.start + 1).isEqualTo(23L * 60 * 60 * 1000)

        val start = at(beirut, 2026, Calendar.MARCH, 28)
        val end = at(beirut, 2026, Calendar.MARCH, 31) - 1
        val days = split(start, end, ReportGranularity.DAY, Calendar.MONDAY, beirut)
        assertThat(days).hasSize(3)
        assertCoversWithoutGaps(days, start, end)
        assertThat(days[1]).isEqualTo(ReportBuckets.Range(firstMoment, nextMidnight - 1))
        assertThat(days[2].start).isEqualTo(at(beirut, 2026, Calendar.MARCH, 30))

        // A week is counted back from that Sunday to a Monday that does start at midnight
        val week = ReportBuckets.unitContaining(at(beirut, 2026, Calendar.MARCH, 29, 0, 30), ReportGranularity.WEEK, beirut, Calendar.MONDAY)
        assertThat(week.start).isEqualTo(at(beirut, 2026, Calendar.MARCH, 23))
        assertThat(week.end).isEqualTo(nextMidnight - 1)

        // The month that begins right after such a day starts at its own midnight too
        val april = ReportBuckets.unitContaining(at(beirut, 2026, Calendar.APRIL, 10), ReportGranularity.MONTH, beirut, Calendar.MONDAY)
        val march = ReportBuckets.unitContaining(april.start - 1, ReportGranularity.MONTH, beirut, Calendar.MONDAY)
        assertThat(march.start).isEqualTo(at(beirut, 2026, Calendar.MARCH, 1))
        assertThat(march.end + 1).isEqualTo(april.start)
    }

    @Test
    fun `a period that ends before it starts has no steps`() {
        assertThat(split(1_000, 999, ReportGranularity.DAY)).isEmpty()
    }

    @Test
    fun `a single moment is one step`() {
        val moment = at(utc, 2026, Calendar.MARCH, 10, 12)
        assertThat(split(moment, moment, ReportGranularity.MONTH)).containsExactly(ReportBuckets.Range(moment, moment))
    }

    @Test
    fun `the step size grows with the period so there are never too many steps`() {
        fun granularity(start: Long, end: Long) = ReportBuckets.granularityFor(start, end, utc, Calendar.MONDAY)
        val march1 = at(utc, 2026, Calendar.MARCH, 1)

        // One day, a week, two weeks: days
        assertThat(granularity(march1, endOfDay(utc, 2026, Calendar.MARCH, 1))).isEqualTo(ReportGranularity.DAY)
        assertThat(granularity(at(utc, 2026, Calendar.MARCH, 9), endOfDay(utc, 2026, Calendar.MARCH, 15)))
            .isEqualTo(ReportGranularity.DAY)
        assertThat(granularity(march1, endOfDay(utc, 2026, Calendar.MARCH, 14))).isEqualTo(ReportGranularity.DAY)
        // Fifteen days, a month: weeks
        assertThat(granularity(march1, endOfDay(utc, 2026, Calendar.MARCH, 15))).isEqualTo(ReportGranularity.WEEK)
        assertThat(granularity(march1, endOfDay(utc, 2026, Calendar.MARCH, 31))).isEqualTo(ReportGranularity.WEEK)
        // A year, fourteen months: months
        assertThat(granularity(at(utc, 2026, Calendar.JANUARY, 1), endOfDay(utc, 2026, Calendar.DECEMBER, 31)))
            .isEqualTo(ReportGranularity.MONTH)
        assertThat(granularity(at(utc, 2025, Calendar.JANUARY, 1), endOfDay(utc, 2026, Calendar.FEBRUARY, 28)))
            .isEqualTo(ReportGranularity.MONTH)
        // Fifteen months, ten years: years
        assertThat(granularity(at(utc, 2025, Calendar.JANUARY, 1), endOfDay(utc, 2026, Calendar.MARCH, 31)))
            .isEqualTo(ReportGranularity.YEAR)
        assertThat(granularity(at(utc, 2016, Calendar.JANUARY, 1), endOfDay(utc, 2025, Calendar.DECEMBER, 31)))
            .isEqualTo(ReportGranularity.YEAR)
    }

    @Test
    fun `the presets get the steps people expect`() {
        val now = at(utc, 2026, Calendar.MARCH, 15, 10, 30)
        fun stepsOf(unit: ReportGranularity): Pair<ReportGranularity, Int> {
            val range = ReportBuckets.unitContaining(now, unit, utc, Calendar.MONDAY)
            val granularity = ReportBuckets.granularityFor(range.start, range.end, utc, Calendar.MONDAY)
            return granularity to ReportBuckets.split(range.start, range.end, granularity, utc, Calendar.MONDAY).size
        }

        assertThat(stepsOf(ReportGranularity.WEEK)).isEqualTo(ReportGranularity.DAY to 7)
        assertThat(stepsOf(ReportGranularity.MONTH)).isEqualTo(ReportGranularity.WEEK to 6)
        assertThat(stepsOf(ReportGranularity.YEAR)).isEqualTo(ReportGranularity.MONTH to 12)
    }
}
