package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.BackupData
import kotlinx.coroutines.flow.Flow

interface BackupRepository {
    suspend fun createBackup(): Result<BackupData>

    /** Uploads to Drive and then keeps only the newest [KEEP_BACKUPS] backups. */
    suspend fun uploadBackupToDrive(backupData: BackupData): Result<String>
    suspend fun downloadBackupFromDrive(fileId: String): Result<BackupData>
    suspend fun restoreBackup(backupData: BackupData): Result<Unit>

    /**
     * When the last restore replaced data that can still be brought back, or null.
     * The replaced data is kept for [KEEP_REPLACED_DATA_DAYS] days.
     */
    fun observeUndoableRestore(): Flow<Long?>

    /** Puts back what the last restore replaced. Everything added since that restore is lost. */
    suspend fun undoRestore(): Result<Unit>

    /** Deletes the data replaced by the last restore, so it can no longer be put back. */
    suspend fun discardReplacedData()

    /** Deletes data that restores replaced, of any account, once it is too old to be brought back. */
    suspend fun deleteExpiredReplacedData(now: Long)
    suspend fun getLastBackupTimestamp(): Long?
    fun observeLastBackupTimestamp(): Flow<Long?>
    suspend fun listDriveBackups(): Result<List<DriveBackupInfo>>
    suspend fun deleteDriveBackup(fileId: String): Result<Unit>

    /** Deletes every backup in the app's Drive folder (used by account deletion). */
    suspend fun deleteAllDriveBackups(): Result<Unit>

    companion object {
        const val KEEP_BACKUPS = 5
        const val KEEP_REPLACED_DATA_DAYS = 7
    }
}

data class DriveBackupInfo(
    val id: String,
    val name: String,
    val timestamp: Long,
    val size: Long
)
