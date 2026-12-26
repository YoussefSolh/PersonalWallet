package com.youssefsolh.personalwallet.data.importing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.youssefsolh.personalwallet.data.util.requirePicked
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportLimits
import com.youssefsolh.personalwallet.domain.importing.OwnTables
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** A file the user has picked, with everything in it. */
class PickedFile(val name: String, val bytes: ByteArray)

/** Reads files that the user picks with the system's file picker. */
@Singleton
class ImportFiles @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun read(uri: Uri): Result<PickedFile> = withContext(Dispatchers.IO) {
        resultOf {
            val (name, size) = describe(uri.requirePicked())
            val bytes = open(uri).use { input -> if (input.isArchive()) transactionsIn(input) else input.readAll(size) }
                // Another archive. Whoever reads the table can tell what it is by its beginning
                ?: open(uri).use { input -> input.readAll(size) }
            PickedFile(name, bytes)
        }
    }

    private fun open(uri: Uri): BufferedInputStream =
        (context.contentResolver.openInputStream(uri) ?: throw IOException("No input stream")).buffered()

    private fun BufferedInputStream.isArchive(): Boolean {
        mark(ARCHIVE_MARK.size)
        return ARCHIVE_MARK.all { read() == it }.also { reset() }
    }

    /**
     * The transactions in a file from "Export everything", or null when it is something else. They come
     * first in it, so the photos behind them are not even read.
     */
    private suspend fun transactionsIn(input: InputStream): ByteArray? = try {
        val archive = ZipInputStream(input)
        val first = archive.nextEntry
        if (first?.name?.endsWith(".csv") == true) archive.readAll(first.size).takeIf(OwnTables::isTransactions) else null
    } catch (e: ZipException) {
        null
    } catch (e: IllegalArgumentException) {
        // The names in it are in some old alphabet
        null
    }

    /** [size] is what is known about it, for a good start. */
    private suspend fun InputStream.readAll(size: Long): ByteArray {
        if (size > ImportLimits.MAX_BYTES) throw ImportException(ImportFailure.TOO_LARGE)
        // Not every provider knows the size, and what it says may be wrong
        val output = ByteArrayOutputStream(size.coerceIn(BUFFER.toLong(), ImportLimits.MAX_BYTES.toLong()).toInt())
        val buffer = ByteArray(BUFFER)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            if (output.size() > ImportLimits.MAX_BYTES) throw ImportException(ImportFailure.TOO_LARGE)
        }
        return output.toByteArray()
    }

    /** The name of the file and its size, as far as they are known. */
    private fun describe(uri: Uri): Pair<String, Long> {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val found = runCatching {
            context.contentResolver.query(uri, columns, null, null, null)?.use { row ->
                if (!row.moveToFirst()) return@use null
                val name = row.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { row.getString(it) }
                val size = row.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !row.isNull(it) }?.let { row.getLong(it) }
                name to size
            }
        }.getOrNull()
        val name = found?.first ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')
        return name.cutTo(LONGEST_NAME) to (found?.second ?: 0L)
    }

    private companion object {
        const val BUFFER = 64 * 1024

        /** No file on a phone has a longer name, but another app can say anything. */
        const val LONGEST_NAME = 255

        /** What every ZIP file starts with. */
        val ARCHIVE_MARK = listOf(0x50, 0x4B, 0x03, 0x04)
    }
}
