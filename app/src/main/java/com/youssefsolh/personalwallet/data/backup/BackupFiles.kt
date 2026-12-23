package com.youssefsolh.personalwallet.data.backup

import android.content.Context
import android.net.Uri
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Writes backups to, and reads them from, files the user picks with the system's file picker. */
@Singleton
class BackupFiles @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun write(uri: Uri, backup: BackupData): Result<Unit> = withContext(Dispatchers.IO) {
        resultOf {
            // "wt" empties a file that is being replaced; without it the old end would stay
            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output stream")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(BackupFormat.encode(backup)) }
        }
    }

    suspend fun read(uri: Uri): Result<BackupData> = withContext(Dispatchers.IO) {
        resultOf {
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("No input stream")
            BackupFormat.decodeFile(stream.use { readLimited(it) })
        }
    }

    /** Any file can be picked, a film too. Stops before one fills the memory. */
    private fun readLimited(stream: InputStream): String {
        val bytes = stream.buffered().let { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                if (output.size() > MAX_BYTES) {
                    throw DomainException(DomainError.NOT_A_BACKUP_FILE, "File is too large to be a backup")
                }
            }
            output.toByteArray()
        }
        return bytes.toString(Charsets.UTF_8)
    }

    companion object {
        const val MIME_TYPE = "application/json"
        private const val MAX_BYTES = 50 * 1024 * 1024
    }
}
