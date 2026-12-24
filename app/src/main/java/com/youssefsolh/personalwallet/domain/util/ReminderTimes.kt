package com.youssefsolh.personalwallet.domain.util

import java.util.Calendar
import java.util.TimeZone

/**
 * When reminders come. They follow the clock on the wall, so every answer holds only until the
 * phone's clock or time zone is changed; then it has to be asked for again.
 */
object ReminderTimes {
    private const val HOUR = 60L * 60 * 1000
    private const val LATER = 3 * HOUR
    private const val EVENING_LASTS = 3 * HOUR

    /** Nobody is reminded "later" outside of these hours. */
    private val DAYTIME = 8 * 60..21 * 60

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    /**
     * The moment at which the clock shows [minuteOfDay] on the day with this number. A time that is
     * left out when the clocks go forward comes as much later.
     */
    fun at(day: Long, minuteOfDay: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val date = Calendar.getInstance(utc).apply { timeInMillis = day * LocalDays.DAY_MILLIS }
        return Calendar.getInstance(zone).apply {
            clear()
            set(
                date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH),
                minuteOfDay / 60, minuteOfDay % 60
            )
        }.timeInMillis
    }

    /**
     * The next time for something that happens once a day. [lastDay] is the day on which it happened
     * last. When today's time has passed without it, because the phone was off or its clock was
     * changed, it is made up for right [now].
     */
    fun next(now: Long, minuteOfDay: Int, lastDay: Long?, zone: TimeZone = TimeZone.getDefault()): Long {
        val today = LocalDays.number(now, zone)
        val isDone = wasDoneOn(today, lastDay)
        return maxOf(at(if (isDone) today + 1 else today, minuteOfDay, zone), now)
    }

    /**
     * Whether it has happened for this day already. After a flight to the west the last day can be
     * tomorrow. Anything further ahead comes from a clock that was wrong, and does not count.
     */
    fun wasDoneOn(day: Long, lastDay: Long?): Boolean = lastDay != null && lastDay in day..day + 1

    /** The question of the evening is for that evening. The phone may deliver it a little late, but not at night or the next day. */
    fun isEveningNow(now: Long, minuteOfDay: Int, zone: TimeZone = TimeZone.getDefault()): Boolean =
        now - at(LocalDays.number(now, zone), minuteOfDay, zone) in 0..EVENING_LASTS

    /** When something comes back that was put off: in three hours, or in the morning if that is at night. */
    fun later(now: Long, morning: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val soon = now + LATER
        val clock = Calendar.getInstance(zone).apply { timeInMillis = soon }
        if (clock.get(Calendar.HOUR_OF_DAY) * 60 + clock.get(Calendar.MINUTE) in DAYTIME) return soon
        val today = LocalDays.number(now, zone)
        return (today..today + 1).map { at(it, morning, zone) }.first { it > now }
    }
}
