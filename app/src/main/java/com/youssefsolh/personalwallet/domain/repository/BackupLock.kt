package com.youssefsolh.personalwallet.domain.repository

import kotlinx.coroutines.flow.Flow
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * The lock for backups. Whoever writes a backup, to a file, a folder or Google Drive, does it through [seal], and
 * whoever reads one asks [isLocked] and goes through [open].
 */
interface BackupLock {
    /** Whether new copies are locked with a password. */
    val isOn: Flow<Boolean>

    /**
     * Tells how backups are locked now from how they were at another time: a text that is another one after each change of
     * the password, and null while there is none.
     */
    suspend fun mark(): String?

    /** Encrypts what is written, or returns [out] as it is while there is no password. Closing it closes [out]. */
    suspend fun seal(out: OutputStream): OutputStream

    /** Whether the stream starts like a locked copy. Leaves it where it was. */
    fun isLocked(stream: BufferedInputStream): Boolean

    /** Decrypts a locked copy. Fails with PASSWORD_NEEDED or WRONG_PASSWORD (DomainError). */
    suspend fun open(stream: InputStream, password: CharArray?): InputStream
}
