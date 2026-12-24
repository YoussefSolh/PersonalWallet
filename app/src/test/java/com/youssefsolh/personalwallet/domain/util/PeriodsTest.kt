package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Calendar
import java.util.TimeZone

class PeriodsTest {

    private fun at(text: String, zone: String = "UTC"): Long =
        LocalDateTime.parse(text).atZone(ZoneId.of(zone)).toInstant().toEpochMilli()

    /** The first and the last day of a period, after checking that it begins and ends with a day. */
    private fun days(range: ReportBuckets.Range, zone: String = "UTC"): String {
        val id = ZoneId.of(zone)
        val first = Instant.ofEpochMilli(range.start).atZone(id).toLocalDate()
        val last = Instant.ofEpochMilli(range.end).atZone(id).toLocalDate()
        assertThat(range.start).isEqualTo(first.atStartOfDay(id).toInstant().toEpochMilli())
        assertThat(range.end + 1).isEqualTo(last.plusDays(1).atStartOfDay(id).toInstant().toEpochMilli())
        return "$first to $last"
    }

    private fun periods(startDay: Int = 1, zone: String = "UTC", firstDayOfWeek: Int = Calendar.MONDAY) =
        Periods(startDay, TimeZone.getTimeZone(zone), firstDayOfWeek)

    private fun month(startDay: Int, moment: String, zone: String = "UTC") = days(periods(startDay, zone).month(at(moment, zone)), zone)

    @Test
    fun `without a day of its own the month is the calendar month`() {
        assertThat(month(1, "2026-02-01T00:00")).isEqualTo("2026-02-01 to 2026-02-28")
        assertThat(month(1, "2026-02-28T23:59")).isEqualTo("2026-02-01 to 2026-02-28")
        val moment = at("2026-03-15T10:30")
        assertThat(periods().month(moment)).isEqualTo(
            ReportBuckets.unitContaining(moment, ReportGranularity.MONTH, TimeZone.getTimeZone("UTC"), Calendar.MONDAY)
        )
    }

    @Test
    fun `a month from pay day runs until the day before the next one`() {
        assertThat(month(25, "2026-03-25T00:00")).isEqualTo("2026-03-25 to 2026-04-24")
        assertThat(month(25, "2026-03-24T23:59")).isEqualTo("2026-02-25 to 2026-03-24")
        // Across the end of a year, from both sides
        assertThat(month(27, "2026-12-31T12:00")).isEqualTo("2026-12-27 to 2027-01-26")
        assertThat(month(27, "2027-01-01T12:00")).isEqualTo("2026-12-27 to 2027-01-26")
    }

    @Test
    fun `a pay day on the 31st is the last day of a shorter month`() {
        assertThat(month(31, "2026-01-31T00:00")).isEqualTo("2026-01-31 to 2026-02-27")
        assertThat(month(31, "2026-02-27T12:00")).isEqualTo("2026-01-31 to 2026-02-27")
        assertThat(month(31, "2026-02-28T00:00")).isEqualTo("2026-02-28 to 2026-03-30")
        assertThat(month(31, "2026-03-31T00:00")).isEqualTo("2026-03-31 to 2026-04-29")
        assertThat(month(31, "2026-04-30T00:00")).isEqualTo("2026-04-30 to 2026-05-30")
        assertThat(month(30, "2026-03-01T00:00")).isEqualTo("2026-02-28 to 2026-03-29")
    }

    @Test
    fun `in a leap year February has one day more`() {
        assertThat(month(31, "2028-02-28T12:00")).isEqualTo("2028-01-31 to 2028-02-28")
        assertThat(month(31, "2028-02-29T00:00")).isEqualTo("2028-02-29 to 2028-03-30")
        assertThat(month(29, "2028-02-29T00:00")).isEqualTo("2028-02-29 to 2028-03-28")
        assertThat(month(29, "2027-02-28T00:00")).isEqualTo("2027-02-28 to 2027-03-28")
        // 2100 is not a leap year
        assertThat(month(29, "2100-02-28T00:00")).isEqualTo("2100-02-28 to 2100-03-28")
    }

    @Test
    fun `a day that no month has is brought back into the month`() {
        assertThat(Periods(monthStartDay = 0).monthStartDay).isEqualTo(1)
        assertThat(Periods(monthStartDay = 99).monthStartDay).isEqualTo(31)
    }

    @Test
    fun `the week starts on the day of the region`() {
        // A Sunday
        val moment = at("2026-03-15T12:00")
        assertThat(days(periods(firstDayOfWeek = Calendar.MONDAY).week(moment))).isEqualTo("2026-03-09 to 2026-03-15")
        assertThat(days(periods(firstDayOfWeek = Calendar.SUNDAY).week(moment))).isEqualTo("2026-03-15 to 2026-03-21")
        assertThat(days(periods(firstDayOfWeek = Calendar.SATURDAY).week(moment))).isEqualTo("2026-03-14 to 2026-03-20")
        // The day the month starts on has nothing to do with it
        assertThat(days(periods(startDay = 20).week(moment))).isEqualTo("2026-03-09 to 2026-03-15")
    }

    @Test
    fun `two weeks are counted from the chosen day, forwards and backwards`() {
        val friday = at("2026-01-02T18:45")
        fun twoWeeks(moment: String) = days(periods().twoWeeks(at(moment), friday))

        assertThat(twoWeeks("2026-01-02T00:00")).isEqualTo("2026-01-02 to 2026-01-15")
        assertThat(twoWeeks("2026-01-15T23:59")).isEqualTo("2026-01-02 to 2026-01-15")
        assertThat(twoWeeks("2026-01-16T00:00")).isEqualTo("2026-01-16 to 2026-01-29")
        // Pay day is still to come: the two weeks before it are going on
        assertThat(twoWeeks("2026-01-01T23:59")).isEqualTo("2025-12-19 to 2026-01-01")
        assertThat(twoWeeks("2025-12-18T12:00")).isEqualTo("2025-12-05 to 2025-12-18")
    }

    @Test
    fun `periods start and end with a day when the clocks change in them`() {
        val newYork = "America/New_York"
        // On 8 March 2026 New York loses an hour, on 1 November it gains one
        assertThat(month(8, "2026-03-08T12:00", newYork)).isEqualTo("2026-03-08 to 2026-04-07")
        assertThat(month(1, "2026-11-01T01:30", newYork)).isEqualTo("2026-11-01 to 2026-11-30")
        assertThat(days(periods(zone = newYork).twoWeeks(at("2026-03-15T00:00", newYork), at("2026-03-01T00:00", newYork)), newYork))
            .isEqualTo("2026-03-15 to 2026-03-28")
        // In Beirut midnight of 29 March 2026 does not exist, the day starts at one o'clock
        assertThat(month(29, "2026-03-29T01:00", "Asia/Beirut")).isEqualTo("2026-03-29 to 2026-04-28")
        assertThat(month(29, "2026-03-28T23:59", "Asia/Beirut")).isEqualTo("2026-02-28 to 2026-03-28")
    }

    @Test
    fun `each moment is in exactly one period, whatever the day, the zone and the kind`() {
        for (zone in listOf("UTC", "Asia/Beirut", "America/Havana", "America/Nuuk", "Pacific/Chatham")) {
            val countedFrom = at("2026-05-17T09:00", zone)
            for (startDay in listOf(1, 15, 28, 29, 30, 31)) {
                val periods = periods(startDay, zone, Calendar.SATURDAY)
                val kinds: List<(Long) -> ReportBuckets.Range> = listOf(
                    { periods.month(it) }, { periods.week(it) }, { periods.twoWeeks(it, countedFrom) },
                    { periods.containing(it, ReportGranularity.DAY) }, { periods.containing(it, ReportGranularity.YEAR) }
                )
                for (kind in kinds) {
                    var range = kind(at("2027-10-20T00:00", zone))
                    val end = at("2028-11-20T00:00", zone)
                    while (range.start < end) {
                        days(range, zone)
                        for (moment in listOf(range.start, (range.start + range.end) / 2, range.end)) {
                            assertWithMessage("start day %s in %s", startDay, zone).that(kind(moment)).isEqualTo(range)
                        }
                        val next = kind(range.end + 1)
                        assertThat(next.start).isEqualTo(range.end + 1)
                        range = next
                    }
                }
            }
        }
    }

    @Test
    fun `days and years are those of the calendar`() {
        val moment = at("2026-07-04T22:15")
        assertThat(days(periods(25).containing(moment, ReportGranularity.DAY))).isEqualTo("2026-07-04 to 2026-07-04")
        assertThat(days(periods(25).containing(moment, ReportGranularity.YEAR))).isEqualTo("2026-01-01 to 2026-12-31")
    }

    @Test
    fun `today is one of the days that are left`() {
        val periods = periods()
        val march = periods.month(at("2026-03-15T10:30"))
        assertThat(periods.daysLeft(march, at("2026-03-01T00:00"))).isEqualTo(31)
        assertThat(periods.daysLeft(march, at("2026-03-15T10:30"))).isEqualTo(17)
        assertThat(periods.daysLeft(march, at("2026-03-31T23:59"))).isEqualTo(1)
        assertThat(periods.daysLeft(march, at("2026-04-01T00:00"))).isEqualTo(0)
    }

    @Test
    fun `an hour more or less does not change how many days are left`() {
        val zone = "Europe/Berlin"
        val periods = periods(zone = zone)
        for (month in 1..12) {
            val first = LocalDate.of(2026, month, 1)
            val range = periods.month(at("${first}T00:00", zone))
            for (day in 1..first.lengthOfMonth()) {
                val left = first.lengthOfMonth() - day + 1
                assertThat(periods.daysLeft(range, at("${first.withDayOfMonth(day)}T00:00", zone))).isEqualTo(left)
                assertThat(periods.daysLeft(range, at("${first.withDayOfMonth(day)}T23:59", zone))).isEqualTo(left)
            }
        }
    }
}
