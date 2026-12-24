package com.youssefsolh.personalwallet.data.backup

import android.content.Context
import android.net.Uri
import com.youssefsolh.personalwallet.data.util.readTextUpTo
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.resultWithinMemory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Writes backups to, and reads them from, files the user picks with the system's file picker. */
@Singleton
class BackupFiles(private val context: Context, private val maxBytes: Int) {

    @Inject constructor(@ApplicationContext context: Context) : this(context, MAX_BYTES)

    suspend fun write(uri: Uri, backup: BackupData): Result<Unit> = withContext(Dispatchers.IO) {
        resultWithinMemory {
            // Before the file is opened, which empties it: it may be an older backup that is being replaced
            if (sizeOf(backup) > maxBytes) throw tooLarge()
            // "wt" empties a file that is being replaced; without it the old end would stay
            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output stream")
            stream.buffered().use { BackupFormat.write(backup, it) }
        }
    }

    suspend fun read(uri: Uri): Result<BackupData> = withContext(Dispatchers.IO) {
        resultWithinMemory {
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("No input stream")
            BackupFormat.decodeFile(stream.buffered().use { readText(it) })
        }
    }

    /** Any file can be picked, a film too. That is noticed at its beginning, not after reading all there is room for. */
    private fun readText(stream: BufferedInputStream): String {
        if (!startsLikeBackup(stream)) {
            throw DomainException(DomainError.NOT_A_BACKUP_FILE, "The file does not start like a backup")
        }
        return stream.readTextUpTo(maxBytes) ?: throw tooLarge()
    }

    private fun startsLikeBackup(stream: BufferedInputStream): Boolean {
        val beginning = ByteArray(BEGINNING_BYTES)
        var length = 0
        stream.mark(BEGINNING_BYTES)
        while (length < BEGINNING_BYTES) {
            val more = stream.read(beginning, length, BEGINNING_BYTES - length)
            if (more < 0) break
            length += more
        }
        stream.reset()
        val text = String(beginning, 0, length, Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
        return text.isEmpty() || text.startsWith("{")
    }

    private fun sizeOf(backup: BackupData): Long {
        val counter = object : OutputStream() {
            var bytes = 0L
            override fun write(byte: Int) { bytes++ }
            override fun write(piece: ByteArray, offset: Int, length: Int) { bytes += length }
        }
        BackupFormat.write(backup, counter)
        return counter.bytes
    }

    private fun tooLarge() = DomainException(DomainError.BACKUP_TOO_LARGE, "More than $maxBytes bytes")

    companion object {
        const val MIME_TYPE = "application/json"

        /** About 60,000 transactions. The same limit for writing, so that no file is written that would not be read. */
        internal const val MAX_BYTES = 30 * 1024 * 1024
    }
}

/** Where a backup has its first bracket, unless it starts with a very long empty stretch. */
private const val BEGINNING_BYTES = 64
