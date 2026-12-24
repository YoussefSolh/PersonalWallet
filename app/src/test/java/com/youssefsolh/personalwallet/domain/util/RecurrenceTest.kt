package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class RecurrenceTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun format(zone: TimeZone) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = zone }

    private fun dates(start: String, frequency: RecurrenceFrequency, count: Int, zone: TimeZone = utc): List<String> {
        val format = format(zone)
        val first = format.parse(start)!!.time
        return (0 until count).map { format.format(Recurrence.date(first, frequency, it, zone)) }
    }

    @Test
    fun `a rule on the 31st goes back to the 31st after a shorter month`() {
        assertThat(dates("2026-01-31 09:00", RecurrenceFrequency.MONTHLY, 4)).containsExactly(
            "2026-01-31 09:00", "2026-02-28 09:00", "2026-03-31 09:00", "2026-04-30 09:00"
        ).inOrder()
    }

    @Test
    fun `a rule on a leap day falls on the 28th in other years`() {
        assertThat(dates("2028-02-29 09:00", RecurrenceFrequency.YEARLY, 5)).containsExactly(
            "2028-02-29 09:00", "2029-02-28 09:00", "2030-02-28 09:00", "2031-02-28 09:00", "2032-02-29 09:00"
        ).inOrder()
    }

    @Test
    fun `days and weeks keep the time of day when the clocks change`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        assertThat(dates("2026-03-07 09:00", RecurrenceFrequency.DAILY, 3, newYork)).containsExactly(
            "2026-03-07 09:00", "2026-03-08 09:00", "2026-03-09 09:00"
        ).inOrder()
        assertThat(dates("2026-03-01 09:00", RecurrenceFrequency.WEEKLY, 3, newYork)).containsExactly(
            "2026-03-01 09:00", "2026-03-08 09:00", "2026-03-15 09:00"
        ).inOrder()
        assertThat(dates("2026-03-01 09:00", RecurrenceFrequency.EVERY_TWO_WEEKS, 2, newYork)).containsExactly(
            "2026-03-01 09:00", "2026-03-15 09:00"
        ).inOrder()
    }

    @Test
    fun `the dates up to a last day are counted, that day included`() {
        val berlin = TimeZone.getTimeZone("Europe/Berlin")
        val format = format(berlin)
        fun count(start: String, frequency: RecurrenceFrequency, lastDay: String) =
            Recurrence.count(format.parse(start)!!.time, frequency, format.parse(lastDay)!!.time, berlin)

        assertThat(count("2026-01-31 20:00", RecurrenceFrequency.MONTHLY, "2026-01-30 23:00")).isEqualTo(0)
        assertThat(count("2026-01-31 20:00", RecurrenceFrequency.MONTHLY, "2026-01-31 08:00")).isEqualTo(1)
        assertThat(count("2026-01-31 20:00", RecurrenceFrequency.MONTHLY, "2026-02-27 08:00")).isEqualTo(1)
        assertThat(count("2026-01-31 20:00", RecurrenceFrequency.MONTHLY, "2026-02-28 08:00")).isEqualTo(2)
        assertThat(count("2026-01-31 20:00", RecurrenceFrequency.MONTHLY, "2056-01-31 08:00")).isEqualTo(361)
        assertThat(count("2028-02-29 09:00", RecurrenceFrequency.YEARLY, "2032-02-28 09:00")).isEqualTo(4)
        assertThat(count("2028-02-29 09:00", RecurrenceFrequency.YEARLY, "2032-02-29 09:00")).isEqualTo(5)
        // Over both changes of the clocks
        assertThat(count("2026-01-01 23:30", RecurrenceFrequency.DAILY, "2026-12-31 00:10")).isEqualTo(365)
        assertThat(count("2026-01-01 00:10", RecurrenceFrequency.WEEKLY, "2026-12-31 23:30")).isEqualTo(53)
        assertThat(count("2026-01-01 00:10", RecurrenceFrequency.EVERY_TWO_WEEKS, "2026-12-31 23:30")).isEqualTo(27)
    }

    @Test
    fun `the first date after a moment is found`() {
        val format = format(utc)
        val start = format.parse("2026-01-31 09:00")!!.time
        fun after(moment: String, from: Int = 0) =
            Recurrence.firstIndexAfter(format.parse(moment)!!.time, start, RecurrenceFrequency.MONTHLY, from, utc)

        assertThat(after("2026-01-01 00:00")).isEqualTo(0)
        assertThat(after("2026-01-31 09:00")).isEqualTo(1)
        assertThat(after("2026-03-01 00:00")).isEqualTo(2)
        assertThat(after("2026-01-01 00:00", from = 3)).isEqualTo(3)
    }
}
