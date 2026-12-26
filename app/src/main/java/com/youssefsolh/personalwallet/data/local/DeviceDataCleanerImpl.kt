package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.util.Log
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.data.reminders.ReminderSettingsStore
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceDataCleanerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val crashNotes: CrashNotes,
    private val userPreferences: UserPreferences,
    private val owner: DataOwner,
    private val autoBackupScheduler: AutoBackupScheduler,
    private val photoReturn: PhotoReturn,
    private val backupFolder: BackupFolder,
    private val csvExporter: CsvExporter,
    private val reminderNotifier: ReminderNotifier,
    private val reminderPlanner: ReminderPlanner,
    private val reminderSettings: ReminderSettingsStore,
    private val pictureInbox: PictureInbox,
    private val attachmentRepository: AttachmentRepository,
    private val backupLock: BackupLockControl,
    private val maintenance: RoomDataMaintenance
) : DeviceDataCleaner {
    override suspend fun forgetEverything(areRecordsGone: Boolean) = withContext(Dispatchers.IO) {
        val steps = listOf<suspend () -> Unit>(
            { autoBackupScheduler.cancelAll() },
            { photoReturn.cancel() },
            // The backups in it stay. The user has put them there, and only the user can see everything in that folder
            { backupFolder.forget() },
            { reminderPlanner.forgetLater() },
            { reminderNotifier.removeAll() },
            { csvExporter.deleteAll() },
            { crashNotes.deleteAll() },
            { DatabaseRecovery.deleteQuarantined(context) },
            // After the databases that were set aside, because those could still need their photos
            { pictureInbox.clear() },
            { attachmentRepository.clearAway(System.currentTimeMillis()) },
            { DatabaseRecovery.releaseAutoBackup(context) },
            { DatabaseKeyStore.deleteUnreadableCopies(context) },
            { backupLock.turnOff() },
            { userPreferences.forgetEverything() },
            { reminderSettings.forgetNoteKey() },
            { if (areRecordsGone) owner.startOver() }
        )
        val failures = steps.mapNotNull { step -> resultOf { step() }.exceptionOrNull() }
        failures.forEach { Log.w(TAG, "Something could not be deleted", it) }
        // Everything is deleted by now, so a failure here is not one of the deletion
        resultOf { maintenance.forgetSizes() }.onFailure { Log.w(TAG, "The database could not be made small again", it) }
        failures.firstOrNull()?.let { throw it }
        Unit
    }

    private companion object {
        const val TAG = "DeviceDataCleaner"
    }
}
