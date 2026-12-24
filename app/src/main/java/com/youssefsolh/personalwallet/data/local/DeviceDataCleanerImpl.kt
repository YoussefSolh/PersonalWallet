package com.youssefsolh.personalwallet.data.local

import android.content.Context
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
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
    private val pictureInbox: PictureInbox,
    private val attachmentRepository: AttachmentRepository,
    private val backupLock: BackupLockControl
) : DeviceDataCleaner {
    override suspend fun forgetEverything() = withContext(Dispatchers.IO) {
        autoBackupScheduler.cancelAll()
        photoReturn.cancel()
        // The backups in it stay. The user has put them there, and only the user can see everything in that folder
        backupFolder.forget()
        reminderNotifier.removeAll()
        csvExporter.deleteAll()
        crashNotes.deleteAll()
        DatabaseRecovery.deleteQuarantined(context)
        // After the databases that were set aside, because those could still need their photos
        pictureInbox.clear()
        attachmentRepository.clearAway(System.currentTimeMillis())
        DatabaseRecovery.releaseAutoBackup(context)
        DatabaseKeyStore.deleteUnreadableCopies(context)
        backupLock.turnOff()
        userPreferences.forgetEverything()
        owner.startOver()
    }
}
