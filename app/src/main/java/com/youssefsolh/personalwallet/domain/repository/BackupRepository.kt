package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.OtherAccount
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

    /** Deletes data that restores replaced once it is too old to be brought back. */
    suspend fun deleteExpiredReplacedData(now: Long)
    suspend fun getLastBackupTimestamp(): Long?
    fun observeLastBackupTimestamp(): Flow<Long?>
    suspend fun listDriveBackups(): Result<List<DriveBackupInfo>>
    suspend fun deleteDriveBackup(fileId: String): Result<Unit>

    /** Deletes every backup in the app's Drive folder, also those that other phones made. */
    suspend fun deleteAllDriveBackups(): Result<Unit>

    /** Accounts that an earlier version left data of on this phone, usually none. */
    suspend fun otherAccounts(): List<OtherAccount>

    /** Like [createBackup], with the data of the other account whose owner is [otherOwner]. */
    suspend fun createBackupOf(otherOwner: String): Result<BackupData>

    /** Deletes the data of another account from this phone for good. */
    suspend fun deleteDataOf(otherOwner: String): Result<Unit>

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
