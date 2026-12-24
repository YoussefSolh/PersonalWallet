package com.youssefsolh.personalwallet.domain.util

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lets work wait that nobody sees until the app shows something. At the start it would only keep the database and the
 * processor from what the user is waiting for.
 */
@Singleton
class FirstContent internal constructor(private val longestWait: Long, private val pause: Long) {

    @Inject constructor() : this(longestWait = 5_000L, pause = 500L)

    private val isThere = CompletableDeferred<Unit>()

    /** Home has everything that it shows. */
    fun onReady() {
        isThere.complete(Unit)
    }

    /**
     * Returns a moment after there was something to show for the first time, so that it can be drawn, and a moment
     * after the call from then on. Not every start leads to Home: the app may be locked, or not set up yet. So
     * nobody waits for ever.
     */
    suspend fun await() {
        withTimeoutOrNull(longestWait) { isThere.await() }
        delay(pause)
    }
}
