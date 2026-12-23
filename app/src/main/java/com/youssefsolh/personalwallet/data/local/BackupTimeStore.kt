package com.youssefsolh.personalwallet.data.local

import kotlinx.coroutines.flow.Flow

/** Remembers, for each account, when it was last backed up and when a restore replaced its data. */
interface BackupTimeStore {
    fun lastBackupTime(userId: String): Flow<Long?>

    /** Null forgets it, for when the backups have been deleted. */
    suspend fun setLastBackupTime(userId: String, time: Long?)

    /** When a restore replaced data that is still kept, or null. */
    fun restoreTime(userId: String): Flow<Long?>
    suspend fun setRestoreTime(userId: String, time: Long?)

    /** Lets automatic backups run again after [DatabaseRecovery] had stopped them. */
    suspend fun releaseAutoBackup()
}
