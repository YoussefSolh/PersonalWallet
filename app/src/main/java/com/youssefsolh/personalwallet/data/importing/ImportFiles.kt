package com.youssefsolh.personalwallet.data.importing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.youssefsolh.personalwallet.data.util.requirePicked
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportLimits
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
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
            if (size > ImportLimits.MAX_BYTES) throw ImportException(ImportFailure.TOO_LARGE)
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("No input stream")
            val bytes = stream.use { input ->
                // Not every provider knows the size, and what it says may be wrong
                val output = ByteArrayOutputStream(size.coerceIn(BUFFER.toLong(), ImportLimits.MAX_BYTES.toLong()).toInt())
                val buffer = ByteArray(BUFFER)
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    if (output.size() > ImportLimits.MAX_BYTES) throw ImportException(ImportFailure.TOO_LARGE)
                }
                output.toByteArray()
            }
            PickedFile(name, bytes)
        }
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
        return (found?.first ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')) to (found?.second ?: 0L)
    }

    private companion object {
        const val BUFFER = 64 * 1024
    }
}
