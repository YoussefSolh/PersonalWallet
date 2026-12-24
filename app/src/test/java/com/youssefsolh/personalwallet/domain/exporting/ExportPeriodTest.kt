package com.youssefsolh.personalwallet.domain.exporting

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.util.TimeZone

class ExportPeriodTest {

    @get:Rule
    val time = FixedTime()

    private fun days(period: ExportPeriod, now: String, monthStartDay: Int = 1): String? {
        val range = period.range(Periods(monthStartDay, TimeZone.getDefault()), time.at(now)) ?: return null
        fun day(millis: Long) = java.time.Instant.ofEpochMilli(millis).atZone(TimeZone.getDefault().toZoneId()).toLocalDate()
        // Whole days, from the first moment to the last one
        assertThat(range.start).isEqualTo(time.at(day(range.start).toString()))
        assertThat(range.end + 1).isEqualTo(time.at(day(range.end).plusDays(1).toString()))
        return "${day(range.start)} to ${day(range.end)}"
    }

    @Test
    fun `years are those of the calendar, and this one is whole`() {
        assertThat(days(ExportPeriod.THIS_YEAR, "2026-12-24T16:00")).isEqualTo("2026-01-01 to 2026-12-31")
        assertThat(days(ExportPeriod.LAST_YEAR, "2026-12-24T16:00")).isEqualTo("2025-01-01 to 2025-12-31")
        assertThat(days(ExportPeriod.LAST_YEAR, "2026-01-01T00:00", monthStartDay = 25)).isEqualTo("2025-01-01 to 2025-12-31")
    }

    @Test
    fun `last month is the one before, as the user counts months`() {
        assertThat(days(ExportPeriod.LAST_MONTH, "2026-03-31T23:59")).isEqualTo("2026-02-01 to 2026-02-28")
        assertThat(days(ExportPeriod.LAST_MONTH, "2026-01-05T08:00")).isEqualTo("2025-12-01 to 2025-12-31")
        // With a pay day on the 25th the month of Christmas has begun already
        assertThat(days(ExportPeriod.LAST_MONTH, "2026-12-24T16:00", monthStartDay = 25)).isEqualTo("2026-10-25 to 2026-11-24")
        assertThat(days(ExportPeriod.LAST_MONTH, "2026-12-25T00:00", monthStartDay = 25)).isEqualTo("2026-11-25 to 2026-12-24")
        assertThat(days(ExportPeriod.LAST_MONTH, "2026-03-01T12:00", monthStartDay = 31)).isEqualTo("2026-01-31 to 2026-02-27")
    }

    @Test
    fun `a month in which the clocks change is whole as well`() {
        time.moveTo("America/Santiago")
        assertThat(days(ExportPeriod.LAST_MONTH, "2026-10-10T12:00")).isEqualTo("2026-09-01 to 2026-09-30")
        time.moveTo("Europe/Berlin")
        assertThat(days(ExportPeriod.LAST_MONTH, "2026-04-10T12:00")).isEqualTo("2026-03-01 to 2026-03-31")
    }

    @Test
    fun `everything and the dates of the user have no range of their own`() {
        assertThat(days(ExportPeriod.ALL, "2026-12-24T16:00")).isNull()
        assertThat(days(ExportPeriod.OWN_DATES, "2026-12-24T16:00")).isNull()
    }
}
