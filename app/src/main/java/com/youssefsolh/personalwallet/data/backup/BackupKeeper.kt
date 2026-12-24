package com.youssefsolh.personalwallet.data.backup

import android.util.Log
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.PhotoFile
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.util.BackupFingerprint
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.KeptBackups
import com.youssefsolh.personalwallet.domain.util.LocalDays.DAY_MILLIS
import com.youssefsolh.personalwallet.domain.util.UnneededPhotos
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.resultWithinMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the backups in a [BackupStorage] as they should be, whatever place that is: the newest holds everything, there
 * are not more of this phone than [KeptBackups] says, and the photos of all of them are there once.
 *
 * The backup itself comes first and its photos after it, one by one. There can be hundreds of them and a slow
 * connection, and what was written down matters most. When it is interrupted, the next run goes on with those that are missing.
 */
@Singleton
class BackupKeeper @Inject constructor(
    private val records: BackupRecords,
    private val backupTimeStore: BackupTimeStore,
    private val checkRecord: CheckRecord,
    private val lock: BackupLock,
    private val photoFiles: PhotoFiles
) {
    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** Two runs in the same place take turns: one by hand and one by itself can meet. Photos take long, so they have a turn of their own. */
    private val turns = ConcurrentHashMap<String, Mutex>()

    private suspend fun <T> inTurn(name: String, work: suspend () -> T): T = turns.getOrPut(name) { Mutex() }.withLock { work() }

    /** What [save] found or made. [isNew] is false when nothing had changed since the backup that was there. */
    data class Saved(val backup: StoredBackup, val isNew: Boolean)

    /**
     * Makes sure that the newest backup in [storage] holds all that is in [backup]. Its photos are copied by [copyPhotos];
     * until then it is noted how many are to come.
     */
    suspend fun save(storage: BackupStorage, backup: BackupData): Result<Saved> = resultWithinMemory {
        val id = storage.recordId()
        inTurn(id) { save(storage, id, backup) }.also { countPhotosToCome(storage, id, backup) }
    }

    private suspend fun save(storage: BackupStorage, id: String, backup: BackupData): Saved {
        // Before it is locked. If the password is changed in this very moment, the next run finds that this backup is out of date
        val lockMark = lock.mark()
        val content = contentOf(backup, lockMark)
        val newest = records.newest(id)
        val last = newest?.let { look(storage).getOrThrow().find { backup -> backup.name == it.name } }
        // Nobody can say how old one from the future is, because the clock was wrong. So it does not do
        if (last != null && last.isWhole && last.time <= now() + DAY_MILLIS && newest.content == content) {
            records.noteNothingToAdd(id, now())
            return Saved(last, isNew = false)
        }

        val bytes = withContext(Dispatchers.Default) {
            ByteArrayOutputStream().also { out -> lock.seal(out).use { BackupFormat.write(backup, it) } }.toByteArray()
        }
        if (bytes.size > MAX_BYTES) throw DomainException(DomainError.BACKUP_TOO_LARGE, "More than $MAX_BYTES bytes")
        val added = storage.add(bytes, backup.timestamp, isLocked = lockMark != null)
        // The place has said before that it had the whole backup, and that was not so. What it says now has to be seen
        val isProven = last == null || last.isWhole
        // Read from a damaged file, it may not have everything
        if (checkRecord.result.first()?.isFileDamaged == true) records.setDoubtful(id, records.doubtful(id) + added.name)
        records.noteMade(id, BackupRecords.Newest(added.name, content), added.time, isProven)
        backupTimeStore.releaseAutoBackup()
        if (!isProven) throw DomainException(DomainError.BACKUP_NOT_KEPT, "The backup before did not arrive as a whole")
        // The new backup is safe by now, so a failure here is not one of the backup
        resultOf { clearAway(storage, id, added) }.onFailure { Log.w(TAG, "Could not delete old backups", it) }
        return Saved(added, isNew = true)
    }

    /** Tells a backup from one with other content, and from one that opens with another password or without any. */
    private suspend fun contentOf(backup: BackupData, lockMark: String?): String =
        withContext(Dispatchers.Default) { BackupFingerprint.of(backup) } + LOCKED_BY + lockMark.orEmpty()

    /** Whether the newest backup of this phone in the place called [id] opens in the way that new ones do. */
    suspend fun opensLikeNewOnes(id: String): Boolean {
        val newest = records.newest(id) ?: return true
        return newest.content.substringAfter(LOCKED_BY, missingDelimiterValue = "") == lock.mark().orEmpty()
    }

    /**
     * All backups in [storage], the newest first. The app of a cloud service may go on calling a new file empty until it
     * has sent it. For half a day the newest is taken for what it was when it was read back.
     */
    suspend fun list(storage: BackupStorage): Result<List<StoredBackup>> = resultOf {
        val id = storage.recordId()
        val newest = records.newest(id)?.name
        val madeAt = records.times(id).first().madeAt
        storage.backups()
            .map { if (it.name == newest && it.time == madeAt && isRecent(it.time)) it.copy(isWhole = true) else it }
            .sortedByDescending { it.time }
    }

    private fun isRecent(time: Long) = now() - time in 0 until SENT_WITHIN_MILLIS

    /**
     * The same, for a place that this phone makes backups in. What is really there counts, so this also puts right what
     * is remembered: the user may have deleted the newest, or it did not arrive after all.
     */
    suspend fun look(storage: BackupStorage): Result<List<StoredBackup>> = list(storage).onSuccess { backups ->
        val id = storage.recordId()
        val good = backups.filter { it.isOwn && it.isWhole }
        // One with a later time than the last was made while the clock was wrong
        val last = records.newest(id)?.name
        records.correctTime(id, (good.find { it.name == last } ?: good.maxByOrNull { it.time })?.time)
    }

    /** Each phone clears away its own: one with little on it must not push out the other's. */
    private suspend fun clearAway(storage: BackupStorage, id: String, justMade: StoredBackup) {
        val (whole, parts) = storage.backups().filter { it.isOwn }.partition { it.isWhole }
        val doubtful = records.doubtful(id)
        val old = KeptBackups.toClearAway(
            whole,
            BackupRepository.KEEP_BACKUPS,
            now(),
            timeOf = { it.time },
            isDoubtful = { it.name in doubtful },
            isJustMade = { it.name == justMade.name }
        )
        // What is only a part today may still be on its way
        (old + parts.filter { it.time < now() - DAY_MILLIS }).forEach { storage.delete(it) }
        if (doubtful.isNotEmpty()) records.setDoubtful(id, doubtful intersect (whole - old.toSet()).mapTo(mutableSetOf()) { it.name })
    }

    /** The photos of [backup] that this phone has and [storage] does not. */
    private suspend fun photosToCopy(storage: BackupStorage, backup: BackupData, there: List<StoredPhoto>): List<PhotoFile> {
        val id = storage.recordId()
        val sizes = there.associate { it.name to it.size }
        return photoFiles.list(backup.attachments).filter { photo ->
            val size = sizes[photo.name]
            photo.name !in sizes || size != null && size != photo.size && !isRecent(copiedPhotos["$id ${photo.name}"] ?: 0L)
        }
    }

    /** When this process has copied a photo, by its place and name. They may look empty for a while as well, see [list]. */
    private val copiedPhotos = ConcurrentHashMap<String, Long>()

    private suspend fun countPhotosToCome(storage: BackupStorage, id: String, backup: BackupData) {
        // Not worth a failure: the photos are looked at again when they are copied
        val count = if (backup.attachments.isEmpty()) 0 else resultOf { photosToCopy(storage, backup, storage.photos()).size }.getOrDefault(1)
        records.notePhotosToCome(id, count)
    }

    /**
     * Copies the photos of [backup] that are not in [storage] yet, and deletes those there that no backup needs any more.
     * Call it after [save]. Before each photo it asks whether to [goOn]; if not, the next run does the rest.
     */
    suspend fun copyPhotos(storage: BackupStorage, backup: BackupData, goOn: () -> Boolean = { true }): Result<Unit> = resultWithinMemory {
        val id = storage.recordId()
        inTurn("$id photos") {
            val there = storage.photos()
            val missing = photosToCopy(storage, backup, there)
            var toCome = missing.size
            records.notePhotosToCome(id, toCome)
            for (photo in missing) {
                if (!goOn()) return@inTurn
                val content = try {
                    withContext(Dispatchers.IO) { photoFiles.open(photo).use { it.readBytes() } }
                } catch (e: IOException) {
                    // Deleted a moment ago, or the file is damaged. The others can still be copied
                    Log.w(TAG, "A photo could not be read for the backup", e)
                    null
                }
                if (content != null) {
                    there.filter { it.name == photo.name }.forEach { storage.deletePhoto(it) }
                    storage.addPhoto(photo.name, content)
                    copiedPhotos["$id ${photo.name}"] = now()
                }
                records.notePhotosToCome(id, --toCome)
            }
            resultOf { deleteUnneededPhotos(storage, id, backup) }.onFailure { Log.w(TAG, "Could not delete photos", it) }
        }
    }

    private suspend fun deleteUnneededPhotos(storage: BackupStorage, id: String, backup: BackupData) {
        val left = records.leftPhotos(id)
        val there = storage.photos()
        val needed = backup.attachments.mapTo(mutableSetOf()) { it.fileName }
        // The usual case, which needs no look at the backups
        if (left.isEmpty() && there.all { it.name in needed }) return
        val newest = records.newest(id) ?: return
        // Something has changed since that was made, so it may need photos that the data does not need any more
        if (newest.content != contentOf(backup, lock.mark())) return
        val backups = storage.backups()
        val decision = UnneededPhotos.decide(
            there = there.mapTo(mutableSetOf()) { it.name },
            needed = needed,
            backups = backups.mapTo(mutableSetOf()) { it.name },
            newest = newest.name,
            hasOthers = backups.any { !it.isOwn },
            left = left
        )
        records.setLeftPhotos(id, decision.left)
        there.filter { it.name in decision.toDelete }.forEach { storage.deletePhoto(it) }
    }

    private companion object {
        const val TAG = "BackupKeeper"
        const val LOCKED_BY = " "
        const val SENT_WITHIN_MILLIS = DAY_MILLIS / 2

        /** For what is sent and what is read, so that nothing is saved that could not be read again. */
        const val MAX_BYTES = BackupFiles.MAX_BYTES
    }
}
