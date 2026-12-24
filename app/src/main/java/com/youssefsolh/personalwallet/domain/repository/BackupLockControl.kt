package com.youssefsolh.personalwallet.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * The password that new backups are locked with. The app does not keep it, only a key that opens with it: it can lock
 * backups by itself, and tell whether a password is the right one, but it can't tell anybody what the password was.
 */
interface BackupLockControl {
    val state: Flow<BackupLockState>

    /**
     * When the user should be asked next whether they still know the password, or null while there is none. Who has
     * forgotten it should find out while there is still time to choose another.
     */
    val askAgainAt: Flow<Long?>

    /** Locks new backups with this password from now on. Those there are keep the one they were made with, or none. */
    suspend fun turnOn(password: CharArray)

    /** New backups can be read by anyone who has them. */
    suspend fun turnOff()

    /** Whether this is the password. When the phone had lost the key for new backups, it has it again afterwards. */
    suspend fun confirm(password: CharArray): Boolean

    /** The user does not want to be asked for the password now. */
    suspend fun askLater()
}

enum class BackupLockState {
    OFF,
    ON,

    /** The phone has lost the key. No backup is made until the user has entered the password again, or chosen another. */
    NEEDS_PASSWORD
}
