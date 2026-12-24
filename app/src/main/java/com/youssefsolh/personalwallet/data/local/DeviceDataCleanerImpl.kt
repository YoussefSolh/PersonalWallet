package com.youssefsolh.personalwallet.data.local

import android.content.Context
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceDataCleanerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferences: UserPreferences,
    private val csvExporter: CsvExporter,
    private val reminderNotifier: ReminderNotifier,
    private val pictureInbox: PictureInbox,
    private val attachmentRepository: AttachmentRepository
) : DeviceDataCleaner {
    override suspend fun forget(userId: String) = withContext(Dispatchers.IO) {
        reminderNotifier.removeAll()
        csvExporter.deleteAll()
        DatabaseRecovery.deleteQuarantined(context)
        // After the databases that were set aside, because those could still need their photos
        pictureInbox.clear()
        attachmentRepository.clearAway(System.currentTimeMillis())
        DatabaseKeyStore.deleteUnreadableCopies(context)
        userPreferences.forget(userId)
    }
}
