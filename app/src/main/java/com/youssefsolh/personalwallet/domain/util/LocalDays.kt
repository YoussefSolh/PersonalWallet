package com.youssefsolh.personalwallet.domain.util

import java.util.TimeZone

/**
 * Calendar days as numbers, counted from 1 January 1970. Numbers can be added and compared
 * whatever the clocks do, while the time between two midnights is not always 24 hours.
 */
object LocalDays {
    const val DAY_MILLIS = 24L * 60 * 60 * 1000
    private const val SIX_HOURS = DAY_MILLIS / 4

    /** The number of the day that [moment] falls on in [zone]. */
    fun number(moment: Long, zone: TimeZone = TimeZone.getDefault()): Long =
        (moment + zone.getOffset(moment)).floorDiv(DAY_MILLIS)

    /**
     * The first moment of a day. That is midnight, except where the clocks are changed around
     * midnight: then it may not exist, or come twice, and the first one counts.
     */
    fun start(number: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val midnight = number * DAY_MILLIS
        val around = midnight - zone.getOffset(midnight)
        val candidates = listOf(around - SIX_HOURS, around + SIX_HOURS)
            .map { midnight - zone.getOffset(it) }
            .sorted()
        // Neither is on that day where a whole day was skipped, as Samoa did in 2011
        return candidates.firstOrNull { number(it, zone) == number } ?: candidates.last()
    }

    /** The last moment of a day. */
    fun end(number: Long, zone: TimeZone = TimeZone.getDefault()): Long = start(number + 1, zone) - 1
}
