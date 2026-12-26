package com.youssefsolh.personalwallet.data.backup

import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupPlace

/**
 * A place outside the app where backups are kept, and the files of photos next to them: a folder the user has
 * chosen, or the app's own folder in a Google Drive. What is the same for all places is in [BackupKeeper].
 *
 * What goes wrong is a [DomainException] with the reason.
 */
interface BackupStorage {
    val place: BackupPlace

    /** What the app remembers about the place is stored under this, see [BackupRecords]. */
    suspend fun recordId(): String

    /** Every backup there, those of other phones too. */
    suspend fun backups(): List<StoredBackup>

    /**
     * Adds a backup and returns when it is there as a whole. If that fails, what is left of it is never taken for a
     * backup. [time] is when its data was read from the database.
     */
    suspend fun add(content: ByteArray, time: Long, isLocked: Boolean): StoredBackup

    suspend fun read(backup: StoredBackup): ByteArray

    /** Only the first [count] bytes, without loading the rest. */
    suspend fun readBeginning(backup: StoredBackup, count: Int): ByteArray

    /** One that is not there any more counts as deleted. */
    suspend fun delete(backup: StoredBackup)

    /** The photo files there. They never change, so one of the right name and size needs no other look. */
    suspend fun photos(): List<StoredPhoto>

    /** For a name that is not among the [photos], which have to be asked for first. */
    suspend fun addPhoto(name: String, content: ByteArray)

    suspend fun readPhoto(photo: StoredPhoto): ByteArray

    suspend fun deletePhoto(photo: StoredPhoto)
}

/** A backup in a [BackupStorage]. */
data class StoredBackup(
    /** By this its place finds it again. */
    val key: String,
    val name: String,
    val time: Long,
    val size: Long,
    /** This phone has made it, and may clear it away once there are enough newer ones. */
    val isOwn: Boolean,
    /** False when only a part of it has arrived. */
    val isWhole: Boolean = true,
    /** Whether it is locked with a password. Null where the name does not tell. */
    val isLocked: Boolean? = null
)

/** The file of a photo in a [BackupStorage]. */
data class StoredPhoto(val key: String, val name: String, val size: Long?)
