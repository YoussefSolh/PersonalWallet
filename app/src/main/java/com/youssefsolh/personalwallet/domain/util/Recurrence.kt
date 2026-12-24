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
