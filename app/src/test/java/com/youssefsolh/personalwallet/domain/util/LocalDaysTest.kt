package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

class LocalDaysTest {

    /** Places that change their clocks at different times of the day, or stopped doing so, and odd offsets. */
    private val zones = listOf(
        "UTC", "Europe/Berlin", "America/New_York", "Asia/Beirut", "America/Havana", "America/Nuuk", "Atlantic/Azores",
        "America/Santiago", "America/Asuncion", "Africa/Cairo", "Asia/Tehran", "Asia/Kolkata", "Asia/Kathmandu",
        "Australia/Lord_Howe", "Pacific/Chatham", "Pacific/Kiritimati", "Pacific/Pago_Pago", "Africa/Casablanca"
    )

    @Test
    fun `the first moment of every day is the one the calendar of Java knows`() {
        for (id in zones) {
            val zone = TimeZone.getTimeZone(id)
            var day = LocalDate.of(2015, 1, 1)
            while (day.year < 2030) {
                val expected = day.atStartOfDay(ZoneId.of(id)).toInstant().toEpochMilli()
                assertWithMessage("%s in %s", day, id).that(LocalDays.start(day.toEpochDay(), zone)).isEqualTo(expected)
                assertThat(LocalDays.number(expected, zone)).isEqualTo(day.toEpochDay())
                assertThat(LocalDays.number(expected - 1, zone)).isEqualTo(day.toEpochDay() - 1)
                day = day.plusDays(1)
            }
        }
    }

    @Test
    fun `days before 1970 have numbers below zero`() {
        val berlin = TimeZone.getTimeZone("Europe/Berlin")
        val day = LocalDate.of(1955, 7, 3)
        val noon = day.atTime(12, 0).atZone(ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli()
        assertThat(LocalDays.number(noon, berlin)).isEqualTo(day.toEpochDay())
        assertThat(LocalDays.start(day.toEpochDay(), berlin)).isEqualTo(noon - LocalDays.DAY_MILLIS / 2)
    }

    @Test
    fun `where a whole day was skipped, the next one is what comes`() {
        val samoa = TimeZone.getTimeZone("Pacific/Apia")
        val skipped = LocalDate.of(2011, 12, 30).toEpochDay()
        assertThat(LocalDays.start(skipped, samoa)).isEqualTo(LocalDays.start(skipped + 1, samoa))
    }
}
