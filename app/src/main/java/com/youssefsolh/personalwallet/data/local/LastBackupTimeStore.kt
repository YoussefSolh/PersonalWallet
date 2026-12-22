package com.youssefsolh.personalwallet.data.local

import kotlinx.coroutines.flow.Flow

/** Persists the time of the last successful Drive backup. */
interface LastBackupTimeStore {
    fun lastBackupTime(): Flow<Long?>
    suspend fun setLastBackupTime(time: Long)
}
