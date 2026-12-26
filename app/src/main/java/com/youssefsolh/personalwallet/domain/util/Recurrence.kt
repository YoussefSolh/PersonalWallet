package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import java.util.Calendar
import java.util.TimeZone

object Recurrence {
    /**
     * Date number [index] of a rule that starts at [start], which is number 0. Keeps the
     * time of day. A day the month does not have becomes the month's last day.
     */
    fun date(
        start: Long,
        frequency: RecurrenceFrequency,
        index: Int,
        zone: TimeZone = TimeZone.getDefault()
    ): Long = Calendar.getInstance(zone).apply {
        timeInMillis = start
        when (frequency) {
            RecurrenceFrequency.DAILY -> add(Calendar.DAY_OF_MONTH, index)
            RecurrenceFrequency.WEEKLY -> add(Calendar.DAY_OF_MONTH, index * 7)
            RecurrenceFrequency.EVERY_TWO_WEEKS -> add(Calendar.DAY_OF_MONTH, index * 14)
            RecurrenceFrequency.MONTHLY -> add(Calendar.MONTH, index)
            RecurrenceFrequency.YEARLY -> add(Calendar.YEAR, index)
        }
    }.timeInMillis

    /** The same for days, numbers as in LocalDays. No clock and no time zone has a part in it. */
    fun day(startDay: Long, frequency: RecurrenceFrequency, index: Int): Long =
        date(startDay * LocalDays.DAY_MILLIS, frequency, index, TimeZone.getTimeZone("UTC")).floorDiv(LocalDays.DAY_MILLIS)

    /** How many dates there are from [start] up to the day of [lastDay]. */
    fun count(
        start: Long,
        frequency: RecurrenceFrequency,
        lastDay: Long,
        zone: TimeZone = TimeZone.getDefault()
    ): Int {
        val last = LocalDays.number(lastDay, zone)
        val days = last - LocalDays.number(start, zone)
        if (days < 0) return 0
        // At least so many, so that a daily one is not counted day by day
        val longest = when (frequency) {
            RecurrenceFrequency.DAILY -> 1
            RecurrenceFrequency.WEEKLY -> 7
            RecurrenceFrequency.EVERY_TWO_WEEKS -> 14
            RecurrenceFrequency.MONTHLY -> 31
            RecurrenceFrequency.YEARLY -> 366
        }
        return firstIndexAfter(LocalDays.end(last, zone), start, frequency, from = (days / longest).toInt(), zone)
    }

    /** The number of the first date after [moment], never lower than [from]. */
    fun firstIndexAfter(
        moment: Long,
        start: Long,
        frequency: RecurrenceFrequency,
        from: Int,
        zone: TimeZone = TimeZone.getDefault()
    ): Int {
        var index = from
        while (date(start, frequency, index, zone) <= moment) index++
        return index
    }
}
