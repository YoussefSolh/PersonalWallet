package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test

class ReminderTimesTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private val nine = 9 * 60
    private val eight = 20 * 60

    private fun day(text: String) = LocalDays.number(time.at(text))

    private fun next(now: String, lastDay: String?, minute: Int = nine) =
        ReminderTimes.next(time.at(now), minute, lastDay?.let { day(it) })

    @Test
    fun `it comes today when its time is still ahead, otherwise tomorrow`() {
        assertThat(next("2026-03-10T07:00", lastDay = "2026-03-09")).isEqualTo(time.at("2026-03-10T09:00"))
        assertThat(next("2026-03-10T09:00", lastDay = "2026-03-10")).isEqualTo(time.at("2026-03-11T09:00"))
        assertThat(next("2026-03-10T23:30", lastDay = "2026-03-10")).isEqualTo(time.at("2026-03-11T09:00"))
    }

    @Test
    fun `it comes at nine by the clock on the wall when the clocks change`() {
        // Summer time starts on 29 March and ends on 25 October
        assertThat(next("2026-03-28T09:00", lastDay = "2026-03-28") - time.at("2026-03-28T09:00")).isEqualTo(23 * 3_600_000L)
        assertThat(next("2026-10-24T09:00", lastDay = "2026-10-24") - time.at("2026-10-24T09:00")).isEqualTo(25 * 3_600_000L)
        // Half past two does not exist that night
        assertThat(next("2026-03-28T12:00", lastDay = "2026-03-28", minute = 150)).isEqualTo(time.at("2026-03-29T03:30"))
    }

    @Test
    fun `a time that was missed is made up for at once`() {
        assertThat(next("2026-03-10T14:00", lastDay = "2026-03-09")).isEqualTo(time.at("2026-03-10T14:00"))
        assertThat(next("2026-03-10T14:00", lastDay = "2026-02-01")).isEqualTo(time.at("2026-03-10T14:00"))
        assertThat(next("2026-03-10T14:00", lastDay = null)).isEqualTo(time.at("2026-03-10T14:00"))
        assertThat(next("2026-03-10T14:00", lastDay = "2026-03-10")).isEqualTo(time.at("2026-03-11T09:00"))
    }

    @Test
    fun `in another time zone it comes at the local time, and once for each day`() {
        val doneInBerlin = day("2026-03-10")
        val now = time.at("2026-03-10T10:00")

        // Six hours behind: it is four in the morning of the same day there
        time.moveTo("America/New_York")
        assertThat(ReminderTimes.next(now, nine, doneInBerlin)).isEqualTo(time.at("2026-03-11T09:00"))
        // Done late in the evening in Tokyo, it is still the day before in Honolulu
        time.moveTo("Asia/Tokyo")
        val tokyo = time.at("2026-03-10T21:00")
        val doneInTokyo = LocalDays.number(tokyo)
        time.moveTo("Pacific/Honolulu")
        assertThat(LocalDays.number(tokyo)).isEqualTo(doneInTokyo)
        assertThat(LocalDays.number(time.at("2026-03-09T20:00"))).isEqualTo(doneInTokyo - 1)
        assertThat(ReminderTimes.next(time.at("2026-03-09T20:00"), nine, doneInTokyo)).isEqualTo(time.at("2026-03-10T09:00"))
    }

    @Test
    fun `a clock that was wrong for a while does not hold it up`() {
        // Somebody had set the phone to the year 2030
        assertThat(next("2026-03-10T07:00", lastDay = "2030-01-01")).isEqualTo(time.at("2026-03-10T09:00"))
        assertThat(ReminderTimes.wasDoneOn(day("2026-03-10"), day("2026-03-11"))).isTrue()
        assertThat(ReminderTimes.wasDoneOn(day("2026-03-10"), day("2026-03-12"))).isFalse()
        assertThat(ReminderTimes.wasDoneOn(day("2026-03-10"), null)).isFalse()
    }

    @Test
    fun `the evening question may come late, but not at night or the next morning`() {
        fun isEvening(now: String, minute: Int = eight) = ReminderTimes.isEveningNow(time.at(now), minute)
        assertThat(isEvening("2026-03-10T19:59")).isFalse()
        assertThat(isEvening("2026-03-10T20:00")).isTrue()
        assertThat(isEvening("2026-03-10T22:40")).isTrue()
        assertThat(isEvening("2026-03-10T23:30")).isFalse()
        assertThat(isEvening("2026-03-11T07:00")).isFalse()
        assertThat(isEvening("2026-03-11T00:10", minute = 23 * 60)).isFalse()
    }

    @Test
    fun `later is in three hours, and never at night`() {
        fun later(now: String, morning: Int = nine) = ReminderTimes.later(time.at(now), morning)
        assertThat(later("2026-03-10T09:05")).isEqualTo(time.at("2026-03-10T12:05"))
        assertThat(later("2026-03-10T18:00")).isEqualTo(time.at("2026-03-10T21:00"))
        assertThat(later("2026-03-10T18:01")).isEqualTo(time.at("2026-03-11T09:00"))
        assertThat(later("2026-03-10T23:30")).isEqualTo(time.at("2026-03-11T09:00"))
        assertThat(later("2026-03-11T01:00")).isEqualTo(time.at("2026-03-11T09:00"))
        assertThat(later("2026-03-10T20:00", morning = 6 * 60)).isEqualTo(time.at("2026-03-11T06:00"))
    }
}
