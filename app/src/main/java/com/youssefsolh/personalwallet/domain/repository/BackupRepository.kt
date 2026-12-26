package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupFlaw
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import kotlinx.coroutines.flow.Flow

interface BackupRepository {
    /**
     * Everything that is shown on this phone. It never fails because of a single record: what a backup has no room for is brought to the
     * nearest value or left out, see [BackupData.flaws].
     */
    suspend fun createBackup(): Result<BackupData>

    /** What is not in the last backup as it is stored. Usually nothing. */
    fun observeFlaws(): Flow<List<BackupFlaw>>

    suspend fun restoreBackup(backupData: BackupData): Result<Unit>

    /**
     * When the last restore replaced data that can still be brought back, or null.
     * The replaced data is kept for [KEEP_REPLACED_DATA_DAYS] days.
     */
    fun observeUndoableRestore(): Flow<Long?>

    /** Whether [undoRestore] also sets the reminders as they were. A backup from before 0.7.0 has left them alone. */
    suspend fun undoSetsReminders(): Boolean

    /** Puts back what the last restore replaced. Everything added since that restore is lost. */
    suspend fun undoRestore(): Result<Unit>

    /** Deletes data that restores replaced once it is too old to be brought back. */
    suspend fun deleteExpiredReplacedData(now: Long)

    /** Deletes every backup in the app's Drive folder, also those that other phones made, and the photos there. */
    suspend fun deleteAllDriveBackups(): Result<Unit>

    /** Accounts that an earlier version left data of on this phone, usually none. */
    suspend fun otherAccounts(): List<OtherAccount>

    /** Like [createBackup], with the data of the other account whose owner is [otherOwner]. */
    suspend fun createBackupOf(otherOwner: String): Result<BackupData>

    /** Deletes the data of another account from this phone for good. */
    suspend fun deleteDataOf(otherOwner: String): Result<Unit>

    companion object {
        /** How many backups of its own a phone keeps in a folder and in Google Drive. */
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
