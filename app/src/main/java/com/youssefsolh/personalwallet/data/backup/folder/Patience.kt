package com.youssefsolh.personalwallet.data.backup.folder

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/**
 * Waits for another app, but not for ever.
 *
 * Android has no way to call off a call to an app that does not answer. So the work gets a thread of its own, and is
 * given up when it has not moved for [limitMillis]. If the other app answers after all, the work ends at its next step.
 * It must not change anything any more then, because another run may have begun meanwhile.
 */
class Patience(private val limitMillis: Long = LIMIT_MILLIS) {

    /** [work] calls the function it gets after each step. Its scope is active as long as somebody waits for it. */
    suspend fun <T> wait(work: suspend CoroutineScope.(moved: () -> Unit) -> T): T {
        val steps = AtomicInteger()
        val job = threads.async {
            work {
                ensureActive()
                steps.incrementAndGet()
            }
        }
        try {
            // On a clock that runs in tests, too
            withContext(Dispatchers.Default) {
                while (!job.isCompleted) {
                    val before = steps.get()
                    withTimeoutOrNull(limitMillis) { job.join() }
                    if (!job.isCompleted && steps.get() == before) throw DomainException(DomainError.FOLDER_NO_ANSWER, "Nothing moves")
                }
            }
            return job.await()
        } finally {
            job.cancel()
        }
    }

    private companion object {
        /** Large pieces over a slow connection take a while, and a memory card may have to wake up. */
        const val LIMIT_MILLIS = 60_000L

        val threads = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
