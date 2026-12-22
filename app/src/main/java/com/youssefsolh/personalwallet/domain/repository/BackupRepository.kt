package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.BackupData
import kotlinx.coroutines.flow.Flow

interface BackupRepository {
    suspend fun createBackup(): Result<BackupData>

    /** Uploads to Drive and then keeps only the newest [KEEP_BACKUPS] backups. */
    suspend fun uploadBackupToDrive(backupData: BackupData): Result<String>
    suspend fun downloadBackupFromDrive(fileId: String): Result<BackupData>
    suspend fun restoreBackup(backupData: BackupData): Result<Unit>
    suspend fun getLastBackupTimestamp(): Long?
    fun observeLastBackupTimestamp(): Flow<Long?>
    suspend fun listDriveBackups(): Result<List<DriveBackupInfo>>
    suspend fun deleteDriveBackup(fileId: String): Result<Unit>

    /** Deletes every backup in the app's Drive folder (used by account deletion). */
    suspend fun deleteAllDriveBackups(): Result<Unit>

    companion object {
        const val KEEP_BACKUPS = 5
    }
}

data class DriveBackupInfo(
    val id: String,
    val name: String,
    val timestamp: Long,
    val size: Long
)
