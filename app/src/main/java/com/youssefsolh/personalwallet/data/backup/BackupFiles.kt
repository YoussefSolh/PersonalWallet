package com.youssefsolh.personalwallet.data.backup

import android.content.Context
import android.net.Uri
import com.youssefsolh.personalwallet.data.photos.orStorageFull
import com.youssefsolh.personalwallet.data.util.readTextUpTo
import com.youssefsolh.personalwallet.data.util.requirePicked
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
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

/**
 * Writes backups to, and reads them from, files the user picks with the system's file picker. With
 * photos such a file is a [BackupArchive], without them it is just the JSON. Either is locked when
 * the user has set a password for backups.
 */
@Singleton
class BackupFiles(
    private val context: Context,
    private val photoFiles: PhotoFiles,
    private val lock: BackupLock,
    private val maxBytes: Int
) {
    @Inject constructor(@ApplicationContext context: Context, photoFiles: PhotoFiles, lock: BackupLock) :
        this(context, photoFiles, lock, MAX_BYTES)

    private val archive = BackupArchive(photoFiles)

    suspend fun write(uri: Uri, backup: BackupData): Result<Unit> = withContext(Dispatchers.IO) {
        resultWithinMemory {
            // Before the file is opened, which empties it: it may be an older backup that is being replaced
            if (sizeOf(backup) > maxBytes) throw tooLarge()
            // Fails here already when the key of the lock is gone
            lock.seal(ByteCounter()).close()
            try {
                // "wt" empties a file that is being replaced; without it the old end would stay
                val stream = context.contentResolver.openOutputStream(uri.requirePicked(), "wt") ?: throw IOException("No output stream")
                stream.buffered().use { file ->
                    lock.seal(file).use { if (backup.attachments.isEmpty()) BackupFormat.write(backup, it) else archive.write(backup, it) }
                }
            } catch (e: IOException) {
                throw e.orStorageFull()
            }
        }
    }

    /** What is in a file. Only an archive ([isArchive]) can hold the photos that [backup] speaks of. */
    data class Opened(val backup: BackupData, val isArchive: Boolean, val isLocked: Boolean = false)

    /** Fails with PASSWORD_NEEDED or WRONG_PASSWORD when the backup is locked and [password] does not open it. */
    suspend fun open(uri: Uri, password: CharArray? = null): Result<Opened> = withContext(Dispatchers.IO) {
        resultWithinMemory { stream(uri).use { open(it, password) } }
    }

    /** The same for a backup that is in a folder or in Google Drive, from what is in its file. */
    suspend fun open(content: ByteArray, password: CharArray? = null): Result<Opened> = withContext(Dispatchers.IO) {
        resultWithinMemory { open(content.inputStream().buffered(), password) }
    }

    /** Whether the file of a backup starts like a locked one. */
    fun isLocked(content: ByteArray): Boolean = lock.isLocked(content.inputStream().buffered())

    /** Like [open], for who only needs the data. */
    suspend fun read(uri: Uri, password: CharArray? = null): Result<BackupData> = open(uri, password).map { it.backup }

    private suspend fun open(file: BufferedInputStream, password: CharArray?): Opened {
        val isLocked = lock.isLocked(file)
        val content = unlocked(file, password)
        val isArchive = BackupArchive.isArchive(content)
        return Opened(if (isArchive) archive.readBackup(content, maxBytes) else BackupFormat.decodeFile(readText(content)), isArchive, isLocked)
    }

    private suspend fun unlocked(file: BufferedInputStream, password: CharArray?): BufferedInputStream =
        if (lock.isLocked(file)) lock.open(file, password).buffered() else file

    /**
     * Restores a [backup] that was read from this file, with its photos. [restore] puts the data in
     * place. The photos come first, so if the phone is too full for them, nothing has been replaced yet.
     * One that is missing in the file or damaged does not stop the restore.
     */
    suspend fun restore(
        uri: Uri,
        backup: BackupData,
        password: CharArray? = null,
        restore: suspend (BackupData) -> Result<Unit>
    ): Result<Unit> {
        if (backup.attachments.isEmpty()) return restore(backup)
        return withContext(Dispatchers.IO) {
            resultWithinMemory {
                photoFiles.takeIn(backup.attachments) { intake ->
                    stream(uri).use { file ->
                        unlocked(file, password).let { if (BackupArchive.isArchive(it)) archive.readPhotos(it, intake) }
                    }
                    restore(backup.copy(attachments = intake.photos)).getOrThrow()
                }
            }
        }
    }

    private fun stream(uri: Uri): BufferedInputStream =
        (context.contentResolver.openInputStream(uri.requirePicked()) ?: throw IOException("No input stream")).buffered()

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

    private fun sizeOf(backup: BackupData): Long = ByteCounter().also { BackupFormat.write(backup, it) }.bytes

    /** Keeps nothing of what is written. */
    private class ByteCounter : OutputStream() {
        var bytes = 0L
        override fun write(byte: Int) { bytes++ }
        override fun write(piece: ByteArray, offset: Int, length: Int) { bytes += length }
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
