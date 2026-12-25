package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Attachment
import kotlinx.coroutines.flow.Flow
import java.io.Closeable
import java.io.InputStream

/**
 * The photos of transactions and of debts with people, receipts for example.
 *
 * A photo can be added before its record is saved, under the id the record will have. It belongs
 * to the record as soon as that exists. When the form is left without saving, [discardUnsaved]
 * throws the photo away.
 */
interface AttachmentRepository {

    /** The photos of a record, in the order they were added. */
    fun observePhotos(recordId: String): Flow<List<Attachment>>

    /** The ids of all transactions and debts that have a photo, for lists that mark them. */
    fun observeRecordsWithPhotos(): Flow<Set<String>>

    /** Makes the picture small, encrypts it and stores it. Closes [picture]. A record has [MAX_PER_RECORD] photos at most. */
    suspend fun add(recordId: String, picture: PictureSource): Result<Attachment>

    /** The picture as a JPEG file, decrypted in memory. */
    suspend fun read(photo: Attachment): Result<ByteArray>

    /** Takes the photo off its record. Its file stays until [finishDeleting], so that [undoDelete] can bring it back. */
    suspend fun delete(photo: Attachment): Result<Unit>

    suspend fun undoDelete(photo: Attachment): Result<Unit>

    /** For photos given to [delete], when that can no longer be undone. */
    suspend fun finishDeleting(photos: List<Attachment>)

    /** Throws the photos away if there is no record with this id. */
    suspend fun discardUnsaved(recordId: String)

    /** The same for several, such as transactions that were just deleted for good. */
    suspend fun discardUnsaved(recordIds: Collection<String>) = recordIds.forEach { discardUnsaved(it) }

    /** How many photos of the user have no file on this phone, for example after a restore from a backup without them. */
    suspend fun countMissing(): Int

    /**
     * Removes what is left over: photos of records that are gone for good, those of forms that
     * were never saved, and files that no photo refers to. [now] is the current time.
     */
    suspend fun clearAway(now: Long)

    companion object {
        const val MAX_PER_RECORD = 5

        /** Android can close the app while a form is open, and bring both back later. So long the photos in it wait. */
        const val KEEP_UNSAVED_DAYS = 7
    }
}

/** A picture to add. It is read more than once, so [open] starts from the beginning each time. */
interface PictureSource : Closeable {
    fun open(): InputStream
    override fun close() = Unit
}
