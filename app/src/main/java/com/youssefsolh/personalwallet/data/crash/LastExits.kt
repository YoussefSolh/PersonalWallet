package com.youssefsolh.personalwallet.data.crash

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.File
import java.io.InputStream

/**
 * From Android 11 on the system remembers why the app ended. Where the app could not write a note
 * itself, because it was frozen, crashed in native code or was closed for lack of memory, there
 * is one after the next start.
 */
class LastExits(private val context: Context, private val notes: CrashNotes) {

    /** Until when the exits have been looked at. */
    private val checked = File(CrashNotes.folder(context), "exits")

    /** Reads what the system knows, so not for the main thread. Doing it twice changes nothing. */
    fun look() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        // What an earlier version did is over: the update may have mended it
        val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val since = maxOf(updated, runCatching { checked.readText().toLong() }.getOrDefault(0))
        val exits = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, CrashNotes.MAX_NOTES)
            .filter { it.timestamp >= since }
        exits.forEach { exit -> describe(exit)?.let { what -> notes.write(what, exit.timestamp, placesOf(exit)) } }
        exits.maxOfOrNull { it.timestamp }?.let { newest ->
            checked.parentFile?.mkdirs()
            checked.writeText(newest.toString())
        }
    }

    /** Null for everything that is not a problem, or that has a note already. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun describe(exit: ApplicationExitInfo): String? = when (exit.reason) {
        ApplicationExitInfo.REASON_ANR -> "freeze"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash in native code, signal ${exit.status}"
        // Android closes apps in the background to make room all the time. That is no problem
        ApplicationExitInfo.REASON_LOW_MEMORY ->
            if (exit.importance <= RunningAppProcessInfo.IMPORTANCE_VISIBLE) "lack of memory" else null
        else -> null
    }

    /**
     * The system's report on a freeze lists what every thread was doing. Its report on a native
     * crash holds parts of the memory, which can be the user's data, so that one is never opened.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun placesOf(exit: ApplicationExitInfo): String =
        if (exit.reason == ApplicationExitInfo.REASON_ANR) {
            runCatching { exit.traceInputStream?.use(::placesOfMainThread) }.getOrNull().orEmpty()
        } else {
            ""
        }
}

private const val MAX_PLACES = 60
private const val MAX_LINES = 20_000
private val PLACE = Regex("""\s+at [\w.$<>/-]+\((Native method|[\w.$-]+:-?\d+)\)""")

/** Only the places in the code where the main thread was, line by line, and nothing else from the report. */
internal fun placesOfMainThread(report: InputStream): String = report.bufferedReader().lineSequence()
    .take(MAX_LINES)
    .dropWhile { !it.startsWith("\"main\"") }
    .takeWhile { it.isNotBlank() }
    .filter { PLACE.matches(it) }
    .take(MAX_PLACES)
    .joinToString("") { "  ${it.trim()}\n" }
