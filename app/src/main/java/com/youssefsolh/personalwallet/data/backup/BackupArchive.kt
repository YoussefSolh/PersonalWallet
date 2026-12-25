package com.youssefsolh.personalwallet.data.backup

import android.util.Log
import com.youssefsolh.personalwallet.data.backup.lock.DamagedCopyException
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.util.readTextUpTo
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.repository.PhotoIntake
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The file of a backup with photos: a ZIP archive with the backup itself, the same JSON as in a
 * backup without photos, and next to it the photo files, encrypted as they are on the phone. The
 * JSON comes first, so that it can be looked at without going through hundreds of photos.
 *
 * An archive can also come from somebody else, or be damaged. So nothing in it is believed: a photo
 * counts when its content fits the key and the checksum in the JSON. The names in the archive are
 * only compared, never used, so they cannot lead anywhere. And what grows out of proportion when it
 * is unpacked ends the reading.
 */
class BackupArchive(private val photoFiles: PhotoFiles) {

    /** Closes [out], like the functions that read close their stream. */
    suspend fun write(backup: BackupData, out: OutputStream) = ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry(BACKUP).apply { time = backup.timestamp })
        BackupFormat.write(backup, zip)
        zip.closeEntry()

        for (photo in photoFiles.list(backup.attachments)) {
            currentCoroutineContext().ensureActive()
            // Read as a whole first: one that fails now is missing in the archive, and does no other harm
            val content = try {
                photoFiles.open(photo).use { it.readBytes() }
            } catch (e: IOException) {
                Log.w(TAG, "A photo could not be read for the backup", e)
                continue
            }
            zip.putNextEntry(uncompressed(PHOTOS + photo.name, content).apply { time = backup.timestamp })
            zip.write(content)
            zip.closeEntry()
        }
    }

    /** Encrypted files don't get any smaller. And as they are, a damaged one does not affect those after it. */
    private fun uncompressed(name: String, content: ByteArray) = ZipEntry(name).apply {
        method = ZipEntry.STORED
        size = content.size.toLong()
        compressedSize = size
        crc = CRC32().apply { update(content) }.value
    }

    /** The backup, without its photos. Its JSON may have [maxBytes] when it is unpacked. */
    suspend fun readBackup(stream: InputStream, maxBytes: Int): BackupData {
        forEachFile(stream) { name, content ->
            if (name == BACKUP) {
                val text = content.readTextUpTo(maxBytes)
                    ?: throw DomainException(DomainError.BACKUP_TOO_LARGE, "More than $maxBytes bytes")
                return BackupFormat.decodeFile(text)
            }
        }
        throw DomainException(DomainError.NOT_A_BACKUP_FILE, "There is no backup in this ZIP archive")
    }

    /** Hands the photos that [intake] wants over to it. One that is missing or damaged is left out. */
    suspend fun readPhotos(stream: InputStream, intake: PhotoIntake) {
        val wanted = intake.wanted.toMutableSet()
        if (wanted.isEmpty()) return
        forEachFile(stream) { name, content ->
            if (wanted.remove(name) && !intake.add(name, content)) Log.w(TAG, "A photo in the backup is damaged")
            if (wanted.isEmpty()) return
        }
        Log.w(TAG, "${wanted.size} photos are missing in the backup")
    }

    /**
     * Goes through the files in the archive, up to its end or to where it is damaged. [read] gets the
     * last part of each name, because somebody may have unpacked the archive and packed it again in a
     * folder. It can read the content or leave it.
     */
    private suspend inline fun forEachFile(stream: InputStream, read: (name: String, content: InputStream) -> Unit) {
        val source = Source(stream)
        ZipInputStream(source).use { zip ->
            val limits = Limits(zip)
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = source.unlessDamaged { zip.nextEntry } ?: return
                val name = entry.name.substringAfterLast('/')
                source.unlessDamaged { read(name, zip) }
                // The way to the next file leads through what is left of this one
                source.unlessDamaged { limits.skipRest(entry, isPhoto = PhotoStore.isName(name)) } ?: return
            }
        }
    }

    /** Remembers when the stream itself fails. A failure without that is the fault of what is in it. */
    private class Source(stream: InputStream) : FilterInputStream(stream) {
        private var failure: IOException? = null

        override fun read(): Int = noting { super.read() }
        override fun read(target: ByteArray, offset: Int, length: Int): Int = noting { super.read(target, offset, length) }

        private inline fun noting(read: () -> Int): Int = try {
            read()
        } catch (e: IOException) {
            // A locked backup with a damaged end still gives back what is in front of it
            if (e !is DamagedCopyException) failure = e
            throw e
        }

        /** Null when the archive is damaged at this place. */
        inline fun <T : Any> unlessDamaged(read: () -> T?): T? = try {
            read()
        } catch (e: IOException) {
            failure?.let { throw it }
            Log.w(TAG, "The archive is damaged", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "A name in the archive is not a text", e)
            null
        }
    }

    private class Limits(private val zip: ZipInputStream) {
        private val piece = ByteArray(64 * 1024)
        private var entries = 0
        private var otherBytes = 0L

        /**
         * Photos are encrypted, and such data can't be compressed. Of anything else there is only the
         * JSON, and small files that some systems add when they pack an archive.
         */
        fun skipRest(entry: ZipEntry, isPhoto: Boolean) {
            if (++entries > MAX_ENTRIES) throw ZipException("Too many entries")
            var skipped = 0L
            while (true) {
                val length = zip.read(piece)
                if (length < 0) break
                skipped += length
                if (!isPhoto) otherBytes += length
                if (otherBytes > MAX_OTHER_BYTES || isPhoto && skipped > PhotoStore.MAX_FILE_BYTES) {
                    throw ZipException("An entry is too large")
                }
            }
            // These sizes are only certain once the entry has been read to its end. The whole entry counts,
            // whether the photo in it was taken or not
            if (isPhoto && entry.size > piece.size && entry.size / 2 > entry.compressedSize) throw ZipException("Not a photo file")
        }
    }

    companion object {
        const val MIME_TYPE = "application/zip"
        private const val TAG = "BackupArchive"
        private const val BACKUP = "backup.json"
        private const val PHOTOS = "photos/"
        private const val MAX_ENTRIES = 200_000
        private const val MAX_OTHER_BYTES = 100L * 1024 * 1024

        /** Whether the stream starts like a ZIP archive. Leaves it where it was. */
        fun isArchive(stream: BufferedInputStream): Boolean {
            stream.mark(2)
            val starts = stream.read() == 'P'.code && stream.read() == 'K'.code
            stream.reset()
            return starts
        }
    }
}
