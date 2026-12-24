package com.youssefsolh.personalwallet.data.photos

import android.content.Context
import android.database.sqlite.SQLiteFullException
import android.util.Log
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The encrypted photo files. They lie in the part of the app's storage that Android leaves out
 * of its own backups.
 *
 * A file is written once and never changed. Its name is random and was never used before.
 */
@Singleton
class PhotoStore(private val folder: File, private val create: (File) -> FileOutputStream) {

    @Inject constructor(@ApplicationContext context: Context) :
        this(File(context.noBackupFilesDir, "photos"), { FileOutputStream(it) })

    /** Bytes that can still be stored. */
    val freeSpace: Long get() = folder.apply { mkdirs() }.usableSpace

    fun newName(): String = UUID.randomUUID().toString().replace("-", "") + EXTENSION

    /**
     * All or nothing: a file under its name is always complete. What goes wrong is never an
     * [IOException], so that whoever stores something from a stream can tell which of the two failed.
     */
    fun write(name: String, content: ByteArray) {
        require(isName(name)) { "Not the name of a photo file" }
        folder.mkdirs()
        val unfinished = File(folder, name + UNFINISHED)
        try {
            create(unfinished).use {
                it.write(content)
                it.fd.sync()
            }
            if (!unfinished.renameTo(File(folder, name))) throw IOException("The photo file could not be renamed")
        } catch (e: IOException) {
            unfinished.delete()
            throw e.orStorageFull() as? DomainException ?: IllegalStateException("The photo could not be stored", e)
        }
    }

    /** Whether the file is there and has the size it should have. What is in it is only checked by [readPicture]. */
    fun has(photo: Attachment): Boolean = find(photo.fileName)?.length() == photo.size + PhotoCipher.EXTRA_BYTES

    fun isTaken(name: String): Boolean = find(name) != null

    /** Throws an [IOException] when there is no such file. */
    fun open(name: String): InputStream = FileInputStream(find(name) ?: throw IOException("No such photo file"))

    /** The picture, or null when its file is missing or damaged, or when the key does not fit. */
    fun readPicture(photo: Attachment): ByteArray? = try {
        find(photo.fileName)?.let { pictureIn(it.readBytes(), photo) }
    } catch (e: IOException) {
        Log.w(TAG, "A photo file could not be read", e)
        null
    }

    fun delete(name: String) {
        find(name)?.delete()
    }

    /** Files that are needed although no photo in the database refers to them: new ones, and those of a deletion that can be undone. */
    private val held = mutableMapOf<String, Int>()

    fun hold(name: String) {
        synchronized(held) { held[name] = (held[name] ?: 0) + 1 }
    }

    fun release(name: String) {
        synchronized(held) {
            val others = (held.remove(name) ?: 0) - 1
            if (others > 0) held[name] = others
        }
    }

    private fun heldNow(): Set<String> = synchronized(held) { held.keys.toSet() }

    /** Deletes all files but the ones that are held or that [needed] names. Also what an interrupted [write] left. */
    suspend fun deleteUnneeded(needed: suspend () -> Collection<String>) {
        // The order counts. A new file is held before it exists, and until the database refers to it.
        // One that is deleted is held before the database forgets it, so that is asked once more at the end
        val files = folder.list().orEmpty()
        val heldBefore = heldNow()
        val neededNow = needed().toSet()
        val heldAtAll = heldBefore + heldNow()
        files.filterNot { it in neededNow || it.removeSuffix(UNFINISHED) in heldAtAll }.forEach { File(folder, it).delete() }
    }

    /** Names also come from backups, which anyone can make. No name leads out of the folder. */
    private fun find(name: String): File? = if (isName(name)) File(folder, name).takeIf { it.isFile } else null

    companion object {
        private const val TAG = "PhotoStore"
        private const val EXTENSION = ".photo"
        private const val UNFINISHED = ".new"
        private val NAME = Regex("[0-9a-f]{32}\\.photo")

        /** Far more than a reduced picture needs. */
        const val MAX_FILE_BYTES = 8 * 1024 * 1024

        fun isName(name: String): Boolean = NAME.matches(name)

        /** The picture in [file], or null when it is not the one that [photo] was made from. */
        fun pictureIn(file: ByteArray, photo: Attachment): ByteArray? = try {
            PhotoCipher.decrypt(file, photo.fileKey).takeIf { checksum(it) == photo.checksum }
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "A photo file is damaged or has another key: ${e.javaClass.simpleName}")
            null
        }

        fun checksum(picture: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(picture).joinToString("") { "%02x".format(it) }
    }
}

/** What the user can do something about, a full phone, under its own name. */
internal fun Exception.orStorageFull(): Exception =
    if (isStorageFull()) DomainException(DomainError.STORAGE_FULL, "No space left", this) else this

/** Java only says so in the text of the exception. */
internal fun Exception.isStorageFull(): Boolean = generateSequence<Throwable>(this) { it.cause }.any { cause ->
    cause is SQLiteFullException || STORAGE_FULL.any { it in cause.message.orEmpty() }
}

private val STORAGE_FULL = listOf("ENOSPC", "No space left", "EDQUOT", "quota exceeded")
