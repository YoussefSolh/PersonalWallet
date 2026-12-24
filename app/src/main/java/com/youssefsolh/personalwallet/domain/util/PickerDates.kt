package com.youssefsolh.personalwallet.domain.util

import java.util.Calendar
import java.util.TimeZone

/**
 * Converts between the app's timestamps and the values a date picker works with.
 *
 * A date picker describes a calendar day as midnight UTC of that day, whatever the
 * device's time zone is. Using such a value directly as a timestamp shows the previous
 * day anywhere west of Greenwich, so every value going into or coming out of a picker
 * passes through here.
 */
object PickerDates {
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    /** The picker's value for the calendar day that [timestamp] falls on in [zone]. */
    fun toPickerMillis(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val local = Calendar.getInstance(zone).apply { timeInMillis = timestamp }
        return Calendar.getInstance(utc).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }.timeInMillis
    }

    /**
     * The day picked in a date picker as a timestamp in [zone], at the time of day of
     * [timeOfDayFrom]. Keeping the time keeps the order of transactions entered on one day.
     */
    fun fromPickerMillis(pickerMillis: Long, timeOfDayFrom: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val picked = Calendar.getInstance(utc).apply { timeInMillis = pickerMillis }
        val time = Calendar.getInstance(zone).apply { timeInMillis = timeOfDayFrom }
        return Calendar.getInstance(zone).apply {
            clear()
            set(
                picked.get(Calendar.YEAR),
                picked.get(Calendar.MONTH),
                picked.get(Calendar.DAY_OF_MONTH),
                time.get(Calendar.HOUR_OF_DAY),
                time.get(Calendar.MINUTE),
                time.get(Calendar.SECOND)
            )
            set(Calendar.MILLISECOND, time.get(Calendar.MILLISECOND))
        }.timeInMillis
    }

    /** The first millisecond of the picked day in [zone]. */
    fun startOfDay(pickerMillis: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val picked = Calendar.getInstance(utc).apply { timeInMillis = pickerMillis }
        return Calendar.getInstance(zone).apply {
            clear()
            set(picked.get(Calendar.YEAR), picked.get(Calendar.MONTH), picked.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }.timeInMillis
    }

    /** The last millisecond of the picked day in [zone]. */
    fun endOfDay(pickerMillis: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val picked = Calendar.getInstance(utc).apply { timeInMillis = pickerMillis }
        // The start of the next day is asked for by its date. Adding a day to the start of
        // this one is an hour off where the clocks go forward at midnight, because that
        // day starts at 01:00
        return Calendar.getInstance(zone).apply {
            clear()
            set(picked.get(Calendar.YEAR), picked.get(Calendar.MONTH), picked.get(Calendar.DAY_OF_MONTH) + 1, 0, 0, 0)
        }.timeInMillis - 1
    }

    /**
     * From the start of the first picked day to the end of the last one, in whichever order they
     * were picked. Without a second one it is the one day.
     */
    fun range(picked: Long, alsoPicked: Long?, zone: TimeZone = TimeZone.getDefault()): ReportBuckets.Range {
        val other = alsoPicked ?: picked
        return ReportBuckets.Range(startOfDay(minOf(picked, other), zone), endOfDay(maxOf(picked, other), zone))
    }
}
