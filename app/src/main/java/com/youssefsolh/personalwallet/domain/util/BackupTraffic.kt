package com.youssefsolh.personalwallet.domain.util

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps two things apart: data on its way into a backup or out of one, and the deletion of all data. A backup that has
 * read the data a moment earlier would otherwise arrive when all the others are deleted already.
 *
 * What is on its way is waited for and not broken off. Nobody can say whether a file still arrives that was sent, but
 * whose arrival was not confirmed.
 */
@Singleton
class BackupTraffic @Inject constructor() {
    private val lanes = Semaphore(LANES)
    private val stops = Mutex()

    /** Somebody waits for everything to arrive. Long work should then end where it can go on later. */
    @Volatile
    var isStopping = false
        private set

    /**
     * For [work] that moves data, from reading it until it has arrived. Any number of these can go on at once. Never call
     * it inside itself: it could wait for its own end.
     */
    suspend fun <T> move(work: suspend () -> T): T = lanes.withPermit { work() }

    /** Waits until all that is on its way has arrived. Nothing else sets out before [work] is done. */
    suspend fun <T> stop(work: suspend () -> T): T = stops.withLock {
        var taken = 0
        isStopping = true
        try {
            repeat(LANES) {
                lanes.acquire()
                taken++
            }
            work()
        } finally {
            isStopping = false
            repeat(taken) { lanes.release() }
        }
    }

    private companion object {
        /** More than are ever needed: at most a few backups are made at the same time. */
        const val LANES = 32
    }
}
