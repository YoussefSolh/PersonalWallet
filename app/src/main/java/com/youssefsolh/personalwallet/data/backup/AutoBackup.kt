package com.youssefsolh.personalwallet.data.backup

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.youssefsolh.personalwallet.data.local.DatabaseRecovery
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.usecase.BackupDataUseCase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** How often the app backs up to Google Drive by itself. */
enum class AutoBackupInterval(val days: Long) {
    OFF(0),
    DAILY(1),
    WEEKLY(7)
}

data class AutoBackupSettings(
    val interval: AutoBackupInterval = AutoBackupInterval.OFF,
    val wifiOnly: Boolean = true,
    /** The last automatic backup did not work, for example because Drive needs permission again. */
    val lastFailed: Boolean = false
)

/** Tells the system when to run [AutoBackupWorker]. The system remembers it across restarts. */
@Singleton
class AutoBackupScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    fun apply(settings: AutoBackupSettings) {
        val workManager = WorkManager.getInstance(context)
        if (settings.interval == AutoBackupInterval.OFF) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(settings.interval.days, TimeUnit.DAYS)
            .setConstraints(constraints)
            .build()
        // Changing a setting keeps the schedule that is already running
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private companion object {
        const val WORK_NAME = "auto_backup"
    }
}

/** Whether an automatic backup should run now. Kept apart from the worker so it can be tested. */
object AutoBackupRule {
    fun isDue(
        settings: AutoBackupSettings,
        isHeld: Boolean,
        isGoogleUser: Boolean,
        walletCount: Int,
        lastBackup: Long?,
        now: Long
    ): Boolean {
        if (settings.interval == AutoBackupInterval.OFF || !isGoogleUser || isHeld) return false
        // Only the newest few backups are kept. An empty app must not push out the good ones
        if (walletCount == 0) return false
        // The system may run the work a little early; a backup made by hand counts as well
        val interval = TimeUnit.DAYS.toMillis(settings.interval.days)
        return lastBackup == null || now - lastBackup >= interval - interval / 4 || lastBackup > now
    }
}

class AutoBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun authRepository(): AuthRepository
        fun backupRepository(): BackupRepository
        fun userDataRepository(): UserDataRepository
        fun backupDataUseCase(): BackupDataUseCase
        fun userPreferences(): UserPreferences
    }

    override suspend fun doWork(): Result {
        val app = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        val preferences = app.userPreferences()
        val user = app.authRepository().restoreSession()
        val due = AutoBackupRule.isDue(
            settings = user?.let { preferences.autoBackup(it.id).first() } ?: AutoBackupSettings(),
            isHeld = DatabaseRecovery.isAutoBackupHeld(applicationContext),
            isGoogleUser = user != null && !user.isGuest,
            walletCount = user?.let { app.userDataRepository().countWallets(listOf(it.id)) } ?: 0,
            lastBackup = app.backupRepository().getLastBackupTimestamp(),
            now = System.currentTimeMillis()
        )
        if (!due || user == null) return Result.success()

        return app.backupDataUseCase()().fold(
            onSuccess = {
                preferences.setAutoBackupFailed(user.id, false)
                Result.success()
            },
            onFailure = { e ->
                Log.w(TAG, "Automatic backup failed", e)
                if (runAttemptCount < MAX_ATTEMPTS) {
                    Result.retry()
                } else {
                    // Shown on the backup screen. The next scheduled run tries again anyway
                    preferences.setAutoBackupFailed(user.id, true)
                    Result.failure()
                }
            }
        )
    }

    private companion object {
        const val TAG = "AutoBackupWorker"
        const val MAX_ATTEMPTS = 3
    }
}
