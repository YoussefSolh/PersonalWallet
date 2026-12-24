package com.youssefsolh.personalwallet.domain.repository

/** A deletion of all data that has begun, and that the app was closed in. */
data class UnfinishedDeletion(
    /** The backups in Google Drive were to go too, and are gone. The permission for it is given back as well. */
    val givesBackPermission: Boolean
)

/** Remembers on the disk that all data is being deleted, for the case that the app is closed in the middle of it. */
interface DeletionNote {
    /** Null when no deletion has begun, or when the last one came to its end. */
    suspend fun read(): UnfinishedDeletion?

    suspend fun write(deletion: UnfinishedDeletion)

    suspend fun remove()
}
