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
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.drive.DriveStorage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import com.youssefsolh.personalwallet.domain.util.resultWithinMemory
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
enum class AutoBackupInterval(val days: Int) {
    OFF(0),
    DAILY(1),
    WEEKLY(7),

    /** Four weeks: before a month has passed and Home speaks of an old backup, see BackupHealthRule. */
    MONTHLY(28)
}

data class AutoBackupSettings(
    val interval: AutoBackupInterval = AutoBackupInterval.OFF,
    val wifiOnly: Boolean = true,
    /** The last automatic backup did not work, for example because Drive needs permission again. */
    val lastFailed: Boolean = false,
    /** Why, if the app knows. */
    val problem: DomainError? = null,
    /** When the user chose this interval. Null for a choice from before that was noted. */
    val since: Long? = null
)

/**
 * A place that automatic backups go to. Each has a schedule, settings and a last backup of its
 * own. To add one, provide it into the set of all with `@Binds @IntoSet` (see BackupModule); the
 * worker finds it there by its [name].
 */
interface AutoBackupTarget {
    /** Android remembers the schedule by this name, so it must never change. */
    val name: String

    /** What its settings are stored under in [UserPreferences], and its times in [BackupRecords]. */
    suspend fun settingsId(): String

    /** What the phone needs for it, besides some battery. */
    fun network(settings: AutoBackupSettings): NetworkType

    /** Fails with a [DomainException] when the place can't be used right now. */
    suspend fun storage(): BackupStorage
}

/** Google Drive, as long as one is connected. */
class DriveBackupTarget @Inject constructor(
    private val owner: DataOwner,
    private val storage: DriveStorage
) : AutoBackupTarget {
    override val name = NAME
    override suspend fun settingsId(): String = owner.id()
    override fun network(settings: AutoBackupSettings) = if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
    override suspend fun storage(): BackupStorage = storage

    companion object {
        const val NAME = "auto_backup"
    }
}

/** The folder the user has chosen. One in a cloud needs a network, but only the app of that service knows. */
class FolderBackupTarget @Inject constructor(private val folder: BackupFolder) : AutoBackupTarget {
    override val name = NAME
    override suspend fun settingsId(): String = FolderStorage.RECORD_ID
    override fun network(settings: AutoBackupSettings) = NetworkType.NOT_REQUIRED
    override suspend fun storage(): BackupStorage = folder.storage()

    companion object {
        const val NAME = "auto_backup_folder"
    }
}

/** Tells the system when to run [AutoBackupWorker]. The system remembers it across restarts. */
@Singleton
class AutoBackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val targets: Set<@JvmSuppressWildcards AutoBackupTarget>,
    private val preferences: UserPreferences,
    private val records: BackupRecords
) {
    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /**
     * For all targets, with the settings they have, when the app is opened. Some phones hardly ever let an app work
     * while nobody looks at it. What was missed for that reason is made up for now.
     */
    suspend fun scheduleAll() = targets.forEach { target ->
        val id = target.settingsId()
        val stored = preferences.autoBackup(id).first()
        // From here on it is counted how long there has been no backup. A time in the future is from a wrong clock
        val isUncounted = stored.interval != AutoBackupInterval.OFF && (stored.since == null || stored.since > now())
        val settings = if (isUncounted) stored.copy(since = now()).also { preferences.setAutoBackup(id, it) } else stored
        schedule(target, settings)
        if (AutoBackupRule.isMissed(settings, records.lastTime(id), now())) {
            // Not in the first seconds, when the app has enough to do
            runSoon(catchUpWork(target), target, settings, ExistingWorkPolicy.KEEP, delayMinutes = 1)
        }
    }

    /** Changes the settings of the target called [name] and its schedule with them. */
    suspend fun change(name: String, change: (AutoBackupSettings) -> AutoBackupSettings) {
        val target = targets.first { it.name == name }
        val before = preferences.autoBackup(target.settingsId()).first()
        val changed = change(before)
        val settings = if (changed.interval == before.interval) changed else changed.copy(since = now())
        preferences.setAutoBackup(target.settingsId(), settings)
        schedule(target, settings)
    }

    /** Makes up soon for a backup that did not work, now that it should. */
    suspend fun catchUp(name: String) {
        val target = targets.first { it.name == name }
        val settings = preferences.autoBackup(target.settingsId()).first()
        if (!settings.lastFailed || settings.interval == AutoBackupInterval.OFF) return
        change(name) { it.copy(lastFailed = false, problem = null) }
        runSoon(catchUpWork(target), target, settings, ExistingWorkPolicy.REPLACE)
    }

    /** After a backup by hand: copies its photos, as soon as there is a network that may be used for it. */
    suspend fun copyPhotosSoon(name: String) {
        val target = targets.first { it.name == name }
        // One that is going on may have begun before the newest photo was there
        runSoon(photosWork(target), target, preferences.autoBackup(target.settingsId()).first(), ExistingWorkPolicy.APPEND_OR_REPLACE, photosOnly = true)
    }

    private fun runSoon(
        work: String,
        target: AutoBackupTarget,
        settings: AutoBackupSettings,
        policy: ExistingWorkPolicy,
        photosOnly: Boolean = false,
        delayMinutes: Long = 0
    ) {
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(workDataOf(AutoBackupWorker.TARGET to target.name, AutoBackupWorker.PHOTOS_ONLY to photosOnly))
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setConstraints(constraints(target, settings))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(work, policy, request)
    }

    private fun photosWork(target: AutoBackupTarget) = "${target.name}.photos"
    private fun catchUpWork(target: AutoBackupTarget) = "${target.name}.catch_up"

    /** No more automatic backups anywhere. */
    fun cancelAll() = targets.forEach {
        schedule(it, AutoBackupSettings())
        listOf(photosWork(it), catchUpWork(it)).forEach { work -> WorkManager.getInstance(context).cancelUniqueWork(work) }
    }

    private fun schedule(target: AutoBackupTarget, settings: AutoBackupSettings) {
        val workManager = WorkManager.getInstance(context)
        if (settings.interval == AutoBackupInterval.OFF) {
            workManager.cancelUniqueWork(target.name)
            return
        }
        // Every day, whatever the interval: AutoBackupRule knows whether it is time. A backup that did not work, because
        // the memory card was out for example, is made up for on the next day and not in the next month
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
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
    /** The system wakes the app once a day, but not always at the same time. */
    private val EARLY = TimeUnit.HOURS.toMillis(6)
    private val LATE = TimeUnit.HOURS.toMillis(12)

    /**
     * [lastTime] is when the last backup was made, also one by hand, or when there was nothing to add to it. Without
     * [opensLikeNewOnes] it opens with a password that the user has changed since. They may have forgotten that one, so
     * the next backup does not wait for its day.
     */
    fun isDue(settings: AutoBackupSettings, isHeld: Boolean, lastTime: Long?, now: Long, opensLikeNewOnes: Boolean = true): Boolean {
        if (settings.interval == AutoBackupInterval.OFF || isHeld) return false
        return !opensLikeNewOnes || lastTime == null || now - lastTime >= settings.interval.millis - EARLY || lastTime > now
    }

    /** Whether the system has had its chance and has not let one run, or it did not work. */
    fun isMissed(settings: AutoBackupSettings, lastTime: Long?, now: Long): Boolean {
        if (settings.interval == AutoBackupInterval.OFF) return false
        val last = listOfNotNull(lastTime, settings.since).filter { it <= now }.maxOrNull() ?: return false
        return now - last > settings.interval.millis + LATE
    }

    private val AutoBackupInterval.millis: Long get() = TimeUnit.DAYS.toMillis(days.toLong())
}

/** Makes one automatic backup. Apart from the worker, which only runs on a phone. */
class AutoBackupRun @Inject constructor(
    private val owner: DataOwner,
    private val userData: UserDataRepository,
    private val backupRepository: BackupRepository,
    private val preferences: UserPreferences,
    private val records: BackupRecords,
    private val keeper: BackupKeeper,
    private val traffic: BackupTraffic
) {
    enum class Outcome { NOT_DUE, DONE, TRY_AGAIN, FAILED }

    /** With [photosOnly] it does what a backup by hand has left to do. */
    suspend operator fun invoke(target: AutoBackupTarget, now: Long, isLastTry: Boolean, photosOnly: Boolean = false): Outcome =
        traffic.move { run(target, now, isLastTry, photosOnly) }

    private suspend fun run(target: AutoBackupTarget, now: Long, isLastTry: Boolean, photosOnly: Boolean): Outcome {
        val settingsId = target.settingsId()
        val isHeld = preferences.isAutoBackupHeld()
        val settings = preferences.autoBackup(settingsId).first()
        val isDue = !photosOnly &&
            AutoBackupRule.isDue(settings, isHeld, records.lastTime(settingsId), now, opensLikeNewOnes = keeper.opensLikeNewOnes(settingsId))
        // The run before may have been stopped in the middle of the photos
        val goesOn = !isHeld && records.times(settingsId).first().photosToCome > 0
        if (!isDue && !goesOn && !photosOnly) return Outcome.NOT_DUE

        // From here on the database is needed. When it can't be opened that is a failure like any other: nothing is
        // written, so nothing pushes out a good backup
        val problem = resultWithinMemory {
            if (userData.countWallets(owner.id()) == 0) {
                // Only the newest few backups are kept. An empty app must not push out the good ones
                records.noteNothingToAdd(settingsId, now)
                return Outcome.NOT_DUE
            }
            val backup = backupRepository.createBackup().getOrThrow()
            val storage = target.storage()
            if (isDue) keeper.save(storage, backup).getOrThrow()
            keeper.copyPhotos(storage, backup, goOn = { !traffic.isStopping }).getOrThrow()
            if (traffic.isStopping) return Outcome.TRY_AGAIN
        }.exceptionOrNull()
        if (problem == null) {
            preferences.setAutoBackupFailed(settingsId, false)
            return Outcome.DONE
        }
        Log.w(TAG, "Automatic backup failed", problem)
        val reason = (problem as? DomainException)?.error
        if (!isLastTry && reason !in FOR_THE_USER) return Outcome.TRY_AGAIN
        // Shown on the backup screen. The next scheduled run tries again anyway
        preferences.setAutoBackupFailed(settingsId, true, reason)
        return Outcome.FAILED
    }

    private companion object {
        const val TAG = "AutoBackup"

        /** Trying again in a minute does not help. The user should rather hear of it. */
        val FOR_THE_USER = setOf(
            DomainError.DRIVE_NOT_CONNECTED, DomainError.DRIVE_PERMISSION_NEEDED, DomainError.DRIVE_FULL,
            DomainError.FOLDER_GONE, DomainError.FOLDER_NOT_ALLOWED, DomainError.FOLDER_FULL, DomainError.FOLDER_NOT_USABLE,
            DomainError.BACKUP_NOT_KEPT, DomainError.BACKUP_TOO_LARGE, DomainError.BACKUP_LOCK_NEEDS_PASSWORD
        )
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
        val outcome = app.autoBackupRun()(
            target,
            System.currentTimeMillis(),
            isLastTry = runAttemptCount >= MAX_ATTEMPTS,
            photosOnly = inputData.getBoolean(PHOTOS_ONLY, false)
        )
        return when (outcome) {
            AutoBackupRun.Outcome.NOT_DUE, AutoBackupRun.Outcome.DONE -> Result.success()
            AutoBackupRun.Outcome.TRY_AGAIN -> Result.retry()
            AutoBackupRun.Outcome.FAILED -> Result.failure()
        }
    }

    companion object {
        const val TARGET = "target"
        const val PHOTOS_ONLY = "photos_only"
        private const val MAX_ATTEMPTS = 3
    }
}
