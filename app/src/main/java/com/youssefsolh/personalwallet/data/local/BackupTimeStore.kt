package com.youssefsolh.personalwallet.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Remembers, for each owner of data, when it was last backed up and when a restore replaced it. */
interface BackupTimeStore {
    fun lastBackupTime(userId: String): Flow<Long?>

    /** Null forgets it, for when the backups have been deleted. */
    suspend fun setLastBackupTime(userId: String, time: Long?)

    /** When a restore replaced data that is still kept, or null. */
    fun restoreTime(userId: String): Flow<Long?>
    suspend fun setRestoreTime(userId: String, time: Long?)

    /**
     * Those of several restores, by the user. They belong together, so none is written without the others. A restore that
     * has changed the settings of the reminders comes with those from before it, see [remindersBefore].
     */
    suspend fun setRestoreTimes(times: Map<String, Long?>, remindersBefore: Map<String, String?> = emptyMap()) =
        times.forEach { (userId, time) -> setRestoreTime(userId, time) }

    /** How the reminders were set before the restore. Null when it has left them alone. */
    suspend fun remindersBefore(userId: String): String? = null

    /** How many records the last backup did not have as they are stored. Their names are in no settings, because they are private. */
    fun flaws(userId: String): Flow<Int> = flowOf(0)
    suspend fun setFlaws(userId: String, count: Int) = Unit

    /** Lets automatic backups run again after [DatabaseRecovery] had stopped them. */
    suspend fun releaseAutoBackup()
}
