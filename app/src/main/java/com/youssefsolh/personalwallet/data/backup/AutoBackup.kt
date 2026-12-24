package com.youssefsolh.personalwallet.data.backup

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** How often the app makes a backup by itself. */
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

/**
 * A place that automatic backups go to. Each has a schedule, settings and a last backup of its
 * own. To add one, provide it into the set of all with `@Binds @IntoSet` (see BackupModule); the
 * worker finds it there by its [name].
 */
interface AutoBackupTarget {
    /** Android remembers the schedule by this name, so it must never change. */
    val name: String

    /** What its settings and times are stored under in [UserPreferences]. */
    suspend fun settingsId(): String

    /** What the phone needs for it, besides some battery. */
    fun network(settings: AutoBackupSettings): NetworkType

    /** Saves the backup there and notes the time. */
    suspend fun save(backup: BackupData): Result<Unit>
}

/** Google Drive, as long as one is connected. */
class DriveBackupTarget @Inject constructor(
    private val owner: DataOwner,
    private val backupRepository: BackupRepository
) : AutoBackupTarget {
    override val name = NAME

    override suspend fun settingsId(): String = owner.id()

    override fun network(settings: AutoBackupSettings) = if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

    override suspend fun save(backup: BackupData): Result<Unit> = backupRepository.uploadBackupToDrive(backup).map { }

    companion object {
        const val NAME = "auto_backup"
    }
}

/** Tells the system when to run [AutoBackupWorker]. The system remembers it across restarts. */
@Singleton
class AutoBackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val targets: Set<@JvmSuppressWildcards AutoBackupTarget>,
    private val preferences: UserPreferences
) {
    /** For all targets, with the settings they have. */
    suspend fun scheduleAll() = targets.forEach { schedule(it, preferences.autoBackup(it.settingsId()).first()) }

    /** Changes the settings of the target called [name] and its schedule with them. */
    suspend fun change(name: String, change: (AutoBackupSettings) -> AutoBackupSettings) {
        val target = targets.first { it.name == name }
        val settings = change(preferences.autoBackup(target.settingsId()).first())
        preferences.setAutoBackup(target.settingsId(), settings)
        schedule(target, settings)
    }

    /** Makes up soon for a backup that did not work, now that it should. */
    suspend fun catchUp(name: String) {
        val target = targets.first { it.name == name }
        val settings = preferences.autoBackup(target.settingsId()).first()
        if (!settings.lastFailed || settings.interval == AutoBackupInterval.OFF) return
        change(name) { it.copy(lastFailed = false) }
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(workDataOf(AutoBackupWorker.TARGET to name))
            .setConstraints(constraints(target, settings))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("$name.catch_up", ExistingWorkPolicy.REPLACE, request)
    }

    /** No more automatic backups anywhere. */
    fun cancelAll() = targets.forEach { schedule(it, AutoBackupSettings()) }

    private fun schedule(target: AutoBackupTarget, settings: AutoBackupSettings) {
        val workManager = WorkManager.getInstance(context)
        if (settings.interval == AutoBackupInterval.OFF) {
            workManager.cancelUniqueWork(target.name)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(settings.interval.days, TimeUnit.DAYS)
            .setInputData(workDataOf(AutoBackupWorker.TARGET to target.name))
            .setConstraints(constraints(target, settings))
            .build()
        // Changing a setting keeps the schedule that is already running
        workManager.enqueueUniquePeriodicWork(target.name, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun constraints(target: AutoBackupTarget, settings: AutoBackupSettings) = Constraints.Builder()
        .setRequiredNetworkType(target.network(settings))
        .setRequiresBatteryNotLow(true)
        .build()
}

/** Whether an automatic backup should run now. */
object AutoBackupRule {
    fun isDue(
        settings: AutoBackupSettings,
        isHeld: Boolean,
        walletCount: Int,
        lastBackup: Long?,
        now: Long
    ): Boolean {
        if (settings.interval == AutoBackupInterval.OFF || isHeld) return false
        // Only the newest few backups are kept. An empty app must not push out the good ones
        if (walletCount == 0) return false
        // The system may run the work a little early; a backup made by hand counts as well
        val interval = TimeUnit.DAYS.toMillis(settings.interval.days)
        return lastBackup == null || now - lastBackup >= interval - interval / 4 || lastBackup > now
    }
}

/** Makes one automatic backup. Apart from the worker, which only runs on a phone. */
class AutoBackupRun @Inject constructor(
    private val owner: DataOwner,
    private val userData: UserDataRepository,
    private val backupRepository: BackupRepository,
    private val preferences: UserPreferences
) {
    enum class Outcome { NOT_DUE, DONE, TRY_AGAIN, FAILED }

    suspend operator fun invoke(target: AutoBackupTarget, now: Long, isLastTry: Boolean): Outcome {
        val settingsId = target.settingsId()
        val due = AutoBackupRule.isDue(
            settings = preferences.autoBackup(settingsId).first(),
            isHeld = preferences.isAutoBackupHeld(),
            walletCount = userData.countWallets(owner.id()),
            lastBackup = preferences.lastBackupTime(settingsId).first(),
            now = now
        )
        if (!due) return Outcome.NOT_DUE

        val problem = backupRepository.createBackup()
            .fold(onSuccess = { target.save(it) }, onFailure = { Result.failure(it) })
            .exceptionOrNull()
        if (problem == null) {
            preferences.setAutoBackupFailed(settingsId, false)
            return Outcome.DONE
        }
        Log.w(TAG, "Automatic backup failed", problem)
        if (!isLastTry && !needsTheUser(problem)) return Outcome.TRY_AGAIN
        // Shown on the backup screen. The next scheduled run tries again anyway
        preferences.setAutoBackupFailed(settingsId, true)
        return Outcome.FAILED
    }

    /** Trying again in a minute does not help. The user should rather hear of it. */
    private fun needsTheUser(problem: Throwable): Boolean = when ((problem as? DomainException)?.error) {
        DomainError.DRIVE_NOT_CONNECTED, DomainError.DRIVE_PERMISSION_NEEDED, DomainError.DRIVE_FULL -> true
        else -> false
    }

    private companion object {
        const val TAG = "AutoBackup"
    }
}

class AutoBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun targets(): Set<@JvmSuppressWildcards AutoBackupTarget>
        fun autoBackupRun(): AutoBackupRun
    }

    override suspend fun doWork(): Result {
        val app = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        // Schedules from before there were several targets name none: that was Google Drive
        val name = inputData.getString(TARGET) ?: DriveBackupTarget.NAME
        val target = app.targets().firstOrNull { it.name == name } ?: return Result.success()
        val outcome = app.autoBackupRun()(target, System.currentTimeMillis(), isLastTry = runAttemptCount >= MAX_ATTEMPTS)
        return when (outcome) {
            AutoBackupRun.Outcome.NOT_DUE, AutoBackupRun.Outcome.DONE -> Result.success()
            AutoBackupRun.Outcome.TRY_AGAIN -> Result.retry()
            AutoBackupRun.Outcome.FAILED -> Result.failure()
        }
    }

    companion object {
        const val TARGET = "target"
        private const val MAX_ATTEMPTS = 3
    }
}
