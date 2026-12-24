package com.youssefsolh.personalwallet.data.exporting

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.FileProvider
import com.youssefsolh.personalwallet.data.photos.orStorageFull
import com.youssefsolh.personalwallet.data.util.requirePicked
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where exported files, and the pictures of statements, wait until the user has sent or saved them.
 *
 * That is in the app's private cache, so no other app can read one unless the user shares it. The
 * FileProvider hands it out then, and goes on doing so for a day.
 */
@Singleton
class ExportFolder @Inject constructor(@ApplicationContext private val context: Context) {

    private val folder = File(context.cacheDir, FOLDER)

    /** What is being written now. Anything else that looks unfinished was left by an app that Android has closed. */
    private val underway: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Writes a file, all of it or nothing: when [write] fails or is cancelled, nothing is left behind. */
    suspend fun create(name: String, write: suspend (OutputStream) -> Unit): File {
        // Each file has a folder of its own. None takes the place of another that some app is still reading
        val id = UUID.randomUUID().toString()
        val unfinished = File(folder, UNFINISHED + id)
        val finished = File(folder, id)
        underway += unfinished.name
        try {
            return withContext(Dispatchers.IO) {
                if (!unfinished.mkdirs()) throw IOException("Could not create a folder for the file")
                File(unfinished, name).outputStream().buffered().use { write(it) }
                if (!unfinished.renameTo(finished)) throw IOException("The finished file could not be put in its place")
                File(finished, name)
            }
        } catch (e: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) {
                unfinished.deleteRecursively()
                // It can be cancelled in the very moment in which it is finished
                finished.deleteRecursively()
            }
            throw if (e is IOException) e.orStorageFull() else e
        } finally {
            underway -= unfinished.name
        }
    }

    /** The address under which another app can read the file. */
    fun addressOf(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Writes a copy to the place that the user has chosen. When that fails, no half file is left there. */
    suspend fun copyTo(place: Uri, file: File): Result<Unit> = withContext(Dispatchers.IO) {
        resultOf {
            try {
                file.inputStream().use { source ->
                    // "wt" empties a file that is being replaced; without it the old end would stay
                    val target = context.contentResolver.openOutputStream(place.requirePicked(), "wt") ?: throw IOException("No output stream")
                    target.use {
                        val piece = ByteArray(PIECE_BYTES)
                        while (true) {
                            ensureActive()
                            val length = source.read(piece)
                            if (length < 0) break
                            it.write(piece, 0, length)
                        }
                    }
                }
            } catch (e: Throwable) {
                takeBack(place)
                throw if (e is IOException) e.orStorageFull() else e
            }
        }
    }

    /** For a place that was made for a file which is not coming. An empty document there would look like a copy. */
    suspend fun discard(place: Uri) = withContext(Dispatchers.IO) { takeBack(place) }

    private fun takeBack(place: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, place) }
            .onFailure { Log.w("ExportFolder", "Deleting the unfinished file failed", it) }
    }

    /** The file that [create] made, if it is still there. [path] is what [pathOf] said about it. */
    fun find(path: String): File? = File(folder, path).takeIf { it.isFile && it.canonicalPath.startsWith(folder.canonicalPath + File.separator) }

    fun pathOf(file: File): String = file.relativeTo(folder).path

    /** For a file that nobody needs any more. */
    suspend fun delete(file: File) = withContext(Dispatchers.IO) {
        if (file.parentFile?.parentFile == folder) file.parentFile?.deleteRecursively()
        Unit
    }

    /** Deletes what is older than a day, because anyone it was shared with has it by then, and what was never finished. */
    suspend fun deleteOld() = withContext(Dispatchers.IO) {
        val oldest = System.currentTimeMillis() - KEEP_MILLIS
        folder.listFiles().orEmpty()
            .filter { if (it.name.startsWith(UNFINISHED)) it.name !in underway else it.lastModified() < oldest }
            .forEach { it.deleteRecursively() }
        // Earlier versions exported to shared storage, where files could outlive the app's data
        context.getExternalFilesDir(null)?.let { File(it, FOLDER).deleteRecursively() }
        Unit
    }

    fun deleteAll() {
        folder.deleteRecursively()
    }

    private companion object {
        /** The FileProvider knows this name too, see file_paths.xml. */
        const val FOLDER = "exports"
        const val UNFINISHED = "unfinished-"
        const val KEEP_MILLIS = 24L * 60 * 60 * 1000
        const val PIECE_BYTES = 64 * 1024
    }
}
