package com.youssefsolh.personalwallet.data.crash

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Notices when the app ends right after it was opened, time after time. Each opening leaves a
 * mark in a file, which goes away once the app has been open for a while or the user has left it.
 * Whatever ends the app before that, a crash of any kind or a freeze, leaves the mark behind.
 */
class StartWatch(private val file: File) {

    constructor(context: Context) : this(File(CrashNotes.folder(context), "starts"))

    /** The last two times the app was opened, it did not last. */
    val isStuck: Boolean get() = file.length() >= STARTS

    fun onOpened() {
        // Without a mark a loop is noticed later. That is better than not starting, on a full phone for example
        runCatching {
            file.parentFile?.mkdirs()
            FileOutputStream(file, true).use { it.write(1) }
        }.onFailure { Log.w("StartWatch", "Marking the start failed", it) }
    }

    fun onSettled() {
        file.delete()
    }

    companion object {
        /** An app that has been open for this long has started. */
        const val SETTLED_AFTER_MS = 10_000L
        private const val STARTS = 2
    }
}
