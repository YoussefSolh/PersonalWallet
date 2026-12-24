package com.youssefsolh.personalwallet.domain.util

/** Which of the backups that this phone has made in one place go when a new one has arrived. */
object KeptBackups {

    /**
     * All but the newest [keep]. The one that was just made always stays. One from the future was made while the clock
     * was wrong: it counts as older than the others, or it would stay for good and push out every new one.
     *
     * A doubtful one was made while the app knew that its data file was damaged, and may not have everything. It never
     * takes the place of a good one, so there can be [keep] of those besides. It goes when enough good ones have come
     * after it.
     */
    fun <T> toClearAway(
        own: List<T>,
        keep: Int,
        now: Long,
        timeOf: (T) -> Long,
        isDoubtful: (T) -> Boolean = { false },
        isJustMade: (T) -> Boolean
    ): List<T> {
        val newestFirst = compareByDescending<T> { isJustMade(it) }
            .thenByDescending { timeOf(it) <= now }
            .thenByDescending { timeOf(it) }
        val (doubtful, good) = own.partition(isDoubtful)
        val goodOnes = good.sortedWith(newestFirst)
        val oldestKept = goodOnes.getOrNull(keep - 1)
        val (outdated, others) = doubtful.partition { oldestKept != null && newestFirst.compare(oldestKept, it) < 0 }
        return goodOnes.drop(keep) + outdated + others.sortedWith(newestFirst).drop(keep)
    }
}
