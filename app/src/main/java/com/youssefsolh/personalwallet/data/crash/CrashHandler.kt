package com.youssefsolh.personalwallet.data.crash

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Writes a note when the app crashes, and then lets happen what would have happened without it:
 * [next] is Android's own handler, which closes the app.
 */
class CrashHandler(
    private val next: Thread.UncaughtExceptionHandler?,
    private val writeNote: (Throwable) -> Unit
) : Thread.UncaughtExceptionHandler {

    private val hasWritten = AtomicBoolean()

    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            // One note is enough when several threads fail at once, or when writing it fails as well
            if (hasWritten.compareAndSet(false, true)) writeNote(error)
        } catch (_: Throwable) {
            // The app is closing anyway, and the first error is the one that counts
        } finally {
            next?.uncaughtException(thread, error)
        }
    }

    companion object {
        fun install(context: Context) {
            val notes = CrashNotes.of(context)
            Thread.setDefaultUncaughtExceptionHandler(CrashHandler(Thread.getDefaultUncaughtExceptionHandler(), notes::write))
        }
    }
}
