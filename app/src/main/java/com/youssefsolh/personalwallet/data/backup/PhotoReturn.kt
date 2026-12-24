package com.youssefsolh.personalwallet.data.backup

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.remote.drive.DriveStorage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import com.youssefsolh.personalwallet.domain.util.resultWithinMemory
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brings the photos of a restored backup back from the place it was in.
 *
 * They come after everything else, one by one. There can be hundreds, and nobody should have to wait for them to see
 * their numbers again. When it is interrupted, it goes on with those that are missing.
 */
@Singleton
class PhotoReturn @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: DataStore<Preferences>,
    private val attachmentDao: AttachmentDao,
    private val owner: DataOwner,
    private val photoFiles: PhotoFiles,
    private val driveStorage: DriveStorage,
    private val folder: BackupFolder,
    private val preferences: UserPreferences,
    private val traffic: BackupTraffic
) {
    data class State(
        /** How many photos have not come back yet. */
        val toCome: Int = 0,
        /** Why they don't come right now, when the user can do something about it. */
        val problem: DomainError? = null,
        /** They are in Google Drive, and mobile data is not to be used for it. */
        val isOnlyOverWifi: Boolean = false
    )

    val state: Flow<State> = flow {
        emitAll(
            combine(settings.data, preferences.autoBackup(owner.id())) { stored, drive ->
                State(
                    toCome = stored[TO_COME] ?: 0,
                    problem = DomainError.entries.firstOrNull { it.name == stored[PROBLEM] },
                    isOnlyOverWifi = stored[SOURCE] == DRIVE && drive.wifiOnly
                )
            }
        )
    }.distinctUntilChanged()

    private val turn = Mutex()

    /** To be called after a restore from [storage]. Returns how many photos are to come. */
    suspend fun begin(storage: BackupStorage): Int {
        val source = if (storage is FolderStorage) storage.uri.toString() else DRIVE
        val count = missing().size
        if (count == 0 || settings.data.first()[SOURCE] != source) cancel()
        if (count == 0) return 0
        if (storage is FolderStorage) folder.borrow(storage.uri)
        settings.edit {
            it[SOURCE] = source
            it[TO_COME] = count
        }
        start()
        return count
    }

    /** For the first time, or again after something went wrong. */
    suspend fun start() {
        val source = settings.data.first()[SOURCE] ?: return
        settings.edit { it.remove(PROBLEM) }
        val network = when {
            source != DRIVE -> NetworkType.NOT_REQUIRED
            preferences.autoBackup(owner.id()).first().wifiOnly -> NetworkType.UNMETERED
            else -> NetworkType.CONNECTED
        }
        val request = OneTimeWorkRequestBuilder<PhotoReturnWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /** The photos that have not come back stay away. */
    suspend fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        finish()
    }

    private suspend fun finish() {
        settings.edit { stored -> listOf(SOURCE, TO_COME, PROBLEM).forEach { stored.remove(it) } }
        folder.giveBack()
    }

    private suspend fun missing(): List<Attachment> {
        val all = attachmentDao.getAll(owner.id()).first().map { it.toDomain() }
        val here = photoFiles.list(all).mapTo(mutableSetOf()) { it.name }
        return all.filter { it.fileName !in here }
    }

    /** Returns whether it should be tried again a little later. */
    suspend fun run(isLastTry: Boolean): Boolean = traffic.move { turn.withLock { bringAll(isLastTry) } }

    private suspend fun bringAll(isLastTry: Boolean): Boolean {
        val source = settings.data.first()[SOURCE] ?: return false
        val problem = resultWithinMemory { bringBack(if (source == DRIVE) driveStorage else folder.storageOf(Uri.parse(source))) }.exceptionOrNull()
        if (traffic.isStopping) return true
        if (problem == null) {
            finish()
            return false
        }
        Log.w(TAG, "The photos can't come back", problem)
        val reason = (problem as? DomainException)?.error
        if (!isLastTry && reason in PASSING) return true
        settings.edit { it[PROBLEM] = (reason ?: DomainError.FOLDER_NO_ANSWER).name }
        return false
    }

    private suspend fun bringBack(storage: BackupStorage) {
        val missing = missing()
        val there = storage.photos().associateBy { it.name }
        photoFiles.takeIn(missing) { intake ->
            var toCome = intake.wanted.count { it in there }
            noteToCome(toCome)
            for (name in intake.wanted) {
                if (traffic.isStopping) break
                val photo = there[name] ?: continue
                val content = storage.readPhoto(photo)
                if (!intake.add(name, content.inputStream())) Log.w(TAG, "A photo in the backup is damaged")
                noteToCome(--toCome)
            }
            intake.photos.zip(missing).filter { (photo, before) -> photo.fileName != before.fileName }
                .forEach { (photo, _) -> attachmentDao.setFileName(photo.id, photo.fileName) }
        }
    }

    private suspend fun noteToCome(count: Int) {
        settings.edit { it[TO_COME] = count }
    }

    private companion object {
        const val TAG = "PhotoReturn"
        const val WORK = "photo_return"
        const val DRIVE = "drive"

        /** What may be over in a few minutes. */
        val PASSING = setOf(null, DomainError.NO_INTERNET, DomainError.DRIVE_NO_ANSWER, DomainError.FOLDER_NO_ANSWER)

        /** Google Drive, or the address of a folder. */
        val SOURCE = stringPreferencesKey("photo_return_source")
        val TO_COME = intPreferencesKey("photo_return_to_come")
        val PROBLEM = stringPreferencesKey("photo_return_problem")
    }
}

class PhotoReturnWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun photoReturn(): PhotoReturn
    }

    override suspend fun doWork(): Result {
        val app = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        return if (app.photoReturn().run(isLastTry = runAttemptCount >= MAX_ATTEMPTS)) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 6
    }
}
