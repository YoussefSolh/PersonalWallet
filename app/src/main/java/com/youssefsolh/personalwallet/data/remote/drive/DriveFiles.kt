package com.youssefsolh.personalwallet.data.remote.drive

import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo

/**
 * The hidden folder that belongs to this app in someone's Google Drive.
 *
 * Every request takes the token it is made with, see [DriveConnection]. One that does not work
 * out ends in a [com.youssefsolh.personalwallet.domain.error.DomainException] that says why, or
 * in a [TokenRejectedException].
 */
interface DriveFiles {
    /** The backups in the folder, newest first. */
    suspend fun list(token: String): List<DriveBackupInfo>

    /** Puts a new file into the folder and returns its id. */
    suspend fun upload(token: String, name: String, content: ByteArray): String

    suspend fun download(token: String, fileId: String): ByteArray

    /** Deletes a file for good. One that is not there any more counts as deleted. */
    suspend fun delete(token: String, fileId: String)

    /** The address of the Google account that the token is for. */
    suspend fun accountAddress(token: String): String
}

/** Google does not take this token, or not any more. A new one may do. */
class TokenRejectedException : Exception("Google did not accept the token")
