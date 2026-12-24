package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.LocalDays

/**
 * When the app last did what it does every day.
 *
 * Usually that is today or yesterday. When it is months ago, either nobody has used the phone, or its
 * clock is wrong, after an empty battery for example. Nobody but the user can tell which. So nothing
 * that recurs is added by itself then, and nothing is cleared away on that day.
 */
data class DailyWorkTimes(
    val last: Long? = null,
    /** When it was last found out that so much time lay in between. */
    val gapSeenAt: Long? = null
) {
    fun isLongAgo(now: Long): Boolean = last != null && now - last > LONGEST_DAYS * LocalDays.DAY_MILLIS

    /** The day after, by the clock of that day, or at once when the clock was put right. */
    fun mayClearAway(now: Long): Boolean = gapSeenAt == null || now < gapSeenAt || now - gapSeenAt >= LocalDays.DAY_MILLIS

    /** Remembers the first moment of a gap, however often it is looked at. */
    fun withGapSeen(now: Long): DailyWorkTimes {
        val isKnown = gapSeenAt != null && gapSeenAt <= now && (last == null || gapSeenAt > last)
        return if (isKnown) this else copy(gapSeenAt = now)
    }

    companion object {
        /** About three months. */
        const val LONGEST_DAYS = 92
    }
}
