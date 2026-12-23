package com.youssefsolh.personalwallet.data.local

import kotlinx.coroutines.flow.Flow

/** Persists the time of each account's last successful Drive backup. */
interface LastBackupTimeStore {
    fun lastBackupTime(userId: String): Flow<Long?>
    
    /** Null forgets it, for when the backups have been deleted. */
    suspend fun setLastBackupTime(userId: String, time: Long?)
}
