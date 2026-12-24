package com.youssefsolh.personalwallet.domain.util

/** Which of the backups that this phone has made in one place go when a new one has arrived. */
object KeptBackups {

    /**
     * All but the newest [keep]. The one that was just made always stays. One from the future was made while the clock
     * was wrong: it counts as older than the others, or it would stay for good and push out every new one.
     */
    fun <T> toClearAway(own: List<T>, keep: Int, now: Long, timeOf: (T) -> Long, isJustMade: (T) -> Boolean): List<T> =
        own.sortedWith(
            compareByDescending<T> { isJustMade(it) }
                .thenByDescending { timeOf(it) <= now }
                .thenByDescending { timeOf(it) }
        ).drop(keep)
}
