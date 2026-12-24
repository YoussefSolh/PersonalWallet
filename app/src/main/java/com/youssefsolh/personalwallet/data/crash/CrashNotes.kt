package com.youssefsolh.personalwallet.data.crash

import android.content.Context
import android.os.Build
import com.youssefsolh.personalwallet.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Short notes about crashes. They tell the version of the app and of Android, the phone, the time,
 * and where in the code it happened, and nothing about the user's data. They stay on the phone,
 * for 30 days at most: only the user can send them.
 *
 * Each note is a text file named after its time. It ends in .new until the user has been told
 * about it, then in .txt. Everything here reads or writes files, so it does not belong on the
 * main thread, except for [write].
 */
class CrashNotes(
    private val folder: File,
    /** The first lines of each note. Put together beforehand, because a crash is a bad time for it. */
    private val about: String,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val changes = MutableStateFlow(0)

    /** Whether there is a note the user has not been told about. */
    val hasNew: Flow<Boolean> = changes.map { files().any { it.extension == NEW } }.distinctUntilChanged().flowOn(Dispatchers.IO)

    val isEmpty: Boolean get() = files().isEmpty()

    /** For the moment of a crash: at once, on the thread that failed. */
    fun write(error: Throwable) = write("crash", NEW, now()) { CrashTrace(it).write(error) }

    /**
     * For a failure the app has caught, but that keeps it from working. The page that explains
     * it to the user offers the note as well, so there is no notice about it later.
     */
    fun record(error: Throwable) = write("could not start", SEEN, now()) { CrashTrace(it).write(error) }

    /** For what the system tells about the end of the app, see [LastExits]. */
    internal fun write(what: String, time: Long, places: String) = write(what, NEW, time) { it.write(places.toByteArray()) }

    private fun write(what: String, state: String, time: Long, trace: (OutputStream) -> Unit) {
        folder.mkdirs()
        // Closed even when the trace fails for lack of memory, so what is written by then stays
        File(folder, "$time.$state").outputStream().buffered().use { out ->
            out.write("${about}What: $what\n\n".toByteArray())
            out.flush()
            trace(out)
        }
        deleteOld()
        changes.update { it + 1 }
    }

    /**
     * All notes in one text, the newest first. This is what the user reads and what is sent,
     * letter for letter. The same crash again only adds its time.
     */
    fun report(): String {
        deleteOld()
        return files().groupBy { it.readText().trim() }
            .map { (text, files) -> "Time: ${files.joinToString { formatTime(timeOf(it)) }} UTC\n$text" }
            .joinToString("\n\n")
    }

    fun markSeen() {
        files().filter { it.extension == NEW }.forEach { it.renameTo(File(folder, "${timeOf(it)}.$SEEN")) }
        changes.update { it + 1 }
    }

    fun deleteAll() {
        files().forEach { it.delete() }
        changes.update { it + 1 }
    }

    /** Called at every start of the app as well, because the privacy policy says when the notes are gone. */
    fun deleteOld() {
        val oldest = now() - KEEP_MILLIS
        files().filterIndexed { index, file -> index >= MAX_NOTES || timeOf(file) < oldest }.forEach { it.delete() }
    }

    /** The newest first. */
    private fun files(): List<File> = folder.listFiles().orEmpty()
        .filter { it.extension == NEW || it.extension == SEEN }
        .sortedByDescending { timeOf(it) }

    private fun timeOf(file: File): Long = file.nameWithoutExtension.toLongOrNull() ?: 0

    private fun formatTime(millis: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(millis))

    companion object {
        internal const val MAX_NOTES = 5
        internal val KEEP_MILLIS = TimeUnit.DAYS.toMillis(30)
        private const val NEW = "new"
        private const val SEEN = "txt"

        internal fun folder(context: Context) = File(context.noBackupFilesDir, "crash")

        /** Needs nothing but the context, so that it also works when the app can't start. */
        fun of(context: Context) = CrashNotes(
            folder = folder(context),
            about = "App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                "Phone: ${Build.MANUFACTURER} ${Build.MODEL}\n"
        )
    }
}
