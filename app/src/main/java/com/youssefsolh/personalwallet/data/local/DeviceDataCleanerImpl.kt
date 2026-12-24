package com.youssefsolh.personalwallet.data.local

import android.content.Context
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.util.CsvExporter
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
    private val csvExporter: CsvExporter,
    private val reminderNotifier: ReminderNotifier
) : DeviceDataCleaner {
    override suspend fun forget(userId: String) = withContext(Dispatchers.IO) {
        reminderNotifier.removeAll()
        csvExporter.deleteAll()
        crashNotes.deleteAll()
        DatabaseRecovery.deleteQuarantined(context)
        DatabaseKeyStore.deleteUnreadableCopies(context)
        userPreferences.forget(userId)
    }
}
