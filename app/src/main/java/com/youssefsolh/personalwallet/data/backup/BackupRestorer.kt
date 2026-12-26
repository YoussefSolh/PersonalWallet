package com.youssefsolh.personalwallet.data.backup

import android.net.Uri
import android.util.Log
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.util.LOCKED_BACKUP_MARK
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.resultWithinMemory
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** A backup that can be restored. */
sealed interface BackupSource {
    /** A file the user has picked. Its photos are in it, or they are missing. */
    data class File(val uri: Uri) : BackupSource

    /** One in a place for backups, with its photos next to it. */
    class Kept(val storage: BackupStorage, val backup: StoredBackup) : BackupSource {
        /** So that a wrong password does not mean another download. */
        internal var content: ByteArray? = null
    }
}

/** Reads backups, whatever place they are in, and puts them in the place of the data on this phone. */
@Singleton
class BackupRestorer @Inject constructor(
    private val files: BackupFiles,
    private val repository: BackupRepository,
    private val records: BackupRecords,
    private val photoReturn: PhotoReturn,
    private val reminderPlanner: ReminderPlanner
) {
    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** Fails with PASSWORD_NEEDED or WRONG_PASSWORD when the backup is locked and [password] does not open it. */
    suspend fun open(source: BackupSource, password: CharArray? = null): Result<BackupFiles.Opened> = when (source) {
        is BackupSource.File -> files.open(source.uri, password)
        is BackupSource.Kept -> resultOf { source.content ?: source.storage.read(source.backup).also { source.content = it } }
            .fold(onSuccess = { openKept(it, password) }, onFailure = { Result.failure(it) })
    }

    /** Whether other backups in the place of this one are locked with a password. Of a single file nobody knows its place. */
    suspend fun hasLockedNeighbors(source: BackupSource): Boolean {
        if (source !is BackupSource.Kept) return false
        // What can't be looked at, for lack of a connection or of memory, is not known to be locked. The restore goes on
        return resultWithinMemory {
            val others = source.storage.backups().filter { it.key != source.backup.key && it.isWhole }
                .sortedBy { abs(it.time - source.backup.time) }
            others.any { it.isLocked == true } ||
                // Each of these is a request. The next ones in time are the most telling
                others.filter { it.isLocked == null }.take(MOST_TO_READ).any { beginsLocked(source.storage, it) }
        }.onFailure { Log.w(TAG, "The other backups there can't be looked at", it) }.getOrDefault(false)
    }

    private suspend fun beginsLocked(storage: BackupStorage, backup: StoredBackup): Boolean =
        resultWithinMemory { files.isLocked(storage.readBeginning(backup, LOCKED_BACKUP_MARK.length)) }
            .onFailure { Log.w(TAG, "Another backup there can't be looked at", it) }
            .getOrDefault(false)

    private suspend fun openKept(content: ByteArray, password: CharArray?): Result<BackupFiles.Opened> {
        val result = files.open(content, password)
        val problem = result.exceptionOrNull() as? DomainException
        // By its name it is a backup, so nobody has picked another file by mistake
        if (problem?.error != DomainError.NOT_A_BACKUP_FILE) return result
        return Result.failure(DomainException(DomainError.BACKUP_DAMAGED, "The backup can't be read", problem))
    }

    /**
     * Replaces the data on this phone with [backup], which comes from [source]. Returns how many photos are still on
     * their way; [PhotoReturn] brings them.
     */
    suspend fun restore(source: BackupSource, backup: BackupData, password: CharArray? = null): Result<Int> = when (source) {
        is BackupSource.File -> files.restore(source.uri, backup, password, repository::restoreBackup).map {
            photoReturn.cancel()
            note(BackupPlace.FILE, backup)
            0
        }
        is BackupSource.Kept -> repository.restoreBackup(backup).map {
            note(source.storage.place, backup)
            // The data is back. Photos that don't follow are shown as missing
            resultOf { photoReturn.begin(source.storage) }.onFailure { Log.w(TAG, "The photos don't come back", it) }.getOrDefault(0)
        }
    }

    private suspend fun note(place: BackupPlace, backup: BackupData) {
        noteAndStartOver(BackupRecords.Restored(place, backup.timestamp))
    }

    /** The reminders speak of the data that is there now, also when this could not be noted down. */
    private suspend fun noteAndStartOver(from: BackupRecords.Restored?) = try {
        records.noteReplacement(now(), from)
    } finally {
        reminderPlanner.startOver(now())
    }

    /** Puts back what the last restore replaced. */
    suspend fun undo(): Result<Unit> = repository.undoRestore().map {
        photoReturn.cancel()
        noteAndStartOver(from = null)
    }

    private companion object {
        const val TAG = "BackupRestorer"
        const val MOST_TO_READ = 3
    }
}
