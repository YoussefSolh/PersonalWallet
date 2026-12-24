package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PickerDatesTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val newYork = TimeZone.getTimeZone("America/New_York")
    private val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
    private val kiritimati = TimeZone.getTimeZone("Pacific/Kiritimati") // UTC+14

    private fun at(zone: TimeZone, year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0, second: Int = 0, millis: Int = 0): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month, day, hour, minute, second)
            set(Calendar.MILLISECOND, millis)
        }.timeInMillis

    @Test
    fun `a late evening in New York is still that day in the picker`() {
        // 15 March 22:00 in New York is already 16 March in UTC
        val timestamp = at(newYork, 2026, Calendar.MARCH, 15, 22)
        assertThat(PickerDates.toPickerMillis(timestamp, newYork)).isEqualTo(at(utc, 2026, Calendar.MARCH, 15))
    }

    @Test
    fun `an early morning in Tokyo is still that day in the picker`() {
        // 15 March 03:00 in Tokyo is still 14 March in UTC
        val timestamp = at(tokyo, 2026, Calendar.MARCH, 15, 3)
        assertThat(PickerDates.toPickerMillis(timestamp, tokyo)).isEqualTo(at(utc, 2026, Calendar.MARCH, 15))
    }

    @Test
    fun `a picked day lands on that day west of Greenwich`() {
        val picked = at(utc, 2026, Calendar.MARCH, 15)
        val timeOfDay = at(newYork, 2026, Calendar.JANUARY, 2, 9, 41, 7, 250)

        val result = PickerDates.fromPickerMillis(picked, timeOfDay, newYork)

        assertThat(result).isEqualTo(at(newYork, 2026, Calendar.MARCH, 15, 9, 41, 7, 250))
    }

    @Test
    fun `a picked day lands on that day far east of Greenwich`() {
        val picked = at(utc, 2026, Calendar.MARCH, 15)
        val timeOfDay = at(kiritimati, 2026, Calendar.JANUARY, 2, 23, 59, 59)

        val result = PickerDates.fromPickerMillis(picked, timeOfDay, kiritimati)

        assertThat(result).isEqualTo(at(kiritimati, 2026, Calendar.MARCH, 15, 23, 59, 59))
    }

    @Test
    fun `going to the picker and back gives the same moment`() {
        for (zone in listOf(utc, newYork, tokyo, kiritimati)) {
            val timestamp = at(zone, 2026, Calendar.DECEMBER, 31, 23, 30, 15, 500)
            val roundTrip = PickerDates.fromPickerMillis(PickerDates.toPickerMillis(timestamp, zone), timestamp, zone)
            assertThat(roundTrip).isEqualTo(timestamp)
        }
    }

    @Test
    fun `the time of day is kept across a daylight saving change`() {
        // Clocks in New York go forward on 8 March 2026; 9:00 stays 9:00 on both sides
        val picked = at(utc, 2026, Calendar.MARCH, 9)
        val timeOfDay = at(newYork, 2026, Calendar.MARCH, 7, 9)

        val result = PickerDates.fromPickerMillis(picked, timeOfDay, newYork)

        assertThat(result).isEqualTo(at(newYork, 2026, Calendar.MARCH, 9, 9))
    }

    @Test
    fun `a picked day runs from its first to its last millisecond in the zone`() {
        val picked = at(utc, 2026, Calendar.MARCH, 15)

        assertThat(PickerDates.startOfDay(picked, newYork)).isEqualTo(at(newYork, 2026, Calendar.MARCH, 15))
        assertThat(PickerDates.endOfDay(picked, newYork))
            .isEqualTo(at(newYork, 2026, Calendar.MARCH, 15, 23, 59, 59, 999))
    }

    @Test
    fun `the day the clocks go forward is an hour shorter but still ends at its last millisecond`() {
        val picked = at(utc, 2026, Calendar.MARCH, 8)

        val start = PickerDates.startOfDay(picked, newYork)
        val end = PickerDates.endOfDay(picked, newYork)

        assertThat(end - start + 1).isEqualTo(23L * 60 * 60 * 1000)
        assertThat(end).isEqualTo(at(newYork, 2026, Calendar.MARCH, 9) - 1)
    }

    @Test
    fun `a day whose midnight is skipped still ends where the next day begins`() {
        // In Lebanon the clocks go from 00:00 straight to 01:00 on the last Sunday of March
        val beirut = TimeZone.getTimeZone("Asia/Beirut")
        val picked = at(utc, 2026, Calendar.MARCH, 29)

        val start = PickerDates.startOfDay(picked, beirut)
        val end = PickerDates.endOfDay(picked, beirut)

        assertThat(start).isEqualTo(at(utc, 2026, Calendar.MARCH, 28, 22))
        assertThat(end).isEqualTo(at(utc, 2026, Calendar.MARCH, 29, 21) - 1)
        assertThat(end + 1).isEqualTo(PickerDates.startOfDay(at(utc, 2026, Calendar.MARCH, 30), beirut))
    }
}
