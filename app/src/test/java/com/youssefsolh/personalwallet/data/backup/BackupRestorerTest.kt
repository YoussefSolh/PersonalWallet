package com.youssefsolh.personalwallet.data.backup

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.testutil.FakeStorage
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/** The order of things when a backup is restored, and what is remembered of it. The rest is in [BackupJourneyTest]. */
class BackupRestorerTest {

    private val files: BackupFiles = mockk()
    private val repository: BackupRepository = mockk()
    private val records = BackupRecords(MemorySettings())
    private val photoReturn: PhotoReturn = mockk(relaxUnitFun = true)
    private val planner: ReminderPlanner = mockk(relaxUnitFun = true)
    private val restorer = BackupRestorer(files, repository, records, photoReturn, planner).also { it.now = { NOW } }

    private val backup = BackupData(emptyList(), emptyList(), emptyList(), timestamp = 7)
    private val storage = FakeStorage(place = BackupPlace.DRIVE).apply { put("b7", time = 7) }
    private val kept = BackupSource.Kept(storage, storage.backups.keys.single())
    private val file: Uri = mockk()

    private suspend fun replacement() = records.replacement.first()
    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    @Before
    fun setUp() {
        coEvery { files.open(any<ByteArray>(), any()) } returns Result.success(BackupFiles.Opened(backup, isArchive = false))
        coEvery { repository.restoreBackup(backup) } returns Result.success(Unit)
        coEvery { photoReturn.begin(storage) } returns 4
    }

    @Test
    fun `a wrong password does not mean another download`() = runTest {
        coEvery { files.open(any<ByteArray>(), any()) } returns Result.failure(DomainException(DomainError.WRONG_PASSWORD))
        repeat(3) { assertThat(restorer.open(kept, "wrong".toCharArray()).error()).isEqualTo(DomainError.WRONG_PASSWORD) }
        assertThat(storage.calls).containsExactly("read b7")
    }

    @Test
    fun `what has the name of a backup and is none is damaged`() = runTest {
        coEvery { files.open(any<ByteArray>(), any()) } returns Result.failure(DomainException(DomainError.NOT_A_BACKUP_FILE))
        assertThat(restorer.open(kept).error()).isEqualTo(DomainError.BACKUP_DAMAGED)
        // Of a file that was picked nobody knows what it should have been
        coEvery { files.open(file, any()) } returns Result.failure(DomainException(DomainError.NOT_A_BACKUP_FILE))
        assertThat(restorer.open(BackupSource.File(file)).error()).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    @Test
    fun `the data comes first, and its photos follow from the same place`() = runTest {
        assertThat(restorer.restore(kept, backup).getOrThrow()).isEqualTo(4)
        assertThat(replacement()).isEqualTo(BackupRecords.Replacement(NOW, BackupRecords.Restored(BackupPlace.DRIVE, madeAt = 7)))
    }

    @Test
    fun `when the photos can't follow, the data is back all the same`() = runTest {
        coEvery { photoReturn.begin(storage) } throws SecurityException("No permission")
        assertThat(restorer.restore(kept, backup).getOrThrow()).isEqualTo(0)
        assertThat(replacement()).isNotNull()
    }

    @Test
    fun `a restore that fails changes nothing that is remembered, and stops no photos`() = runTest {
        coEvery { repository.restoreBackup(backup) } returns Result.failure(IllegalStateException("database is locked"))
        assertThat(restorer.restore(kept, backup).isFailure).isTrue()
        assertThat(replacement()).isNull()
        coVerify(exactly = 0) { planner.startOver(any()) }
        coVerify(exactly = 0) { photoReturn.begin(any()) }
        coVerify(exactly = 0) { photoReturn.cancel() }
    }

    @Test
    fun `after a file or an undo no photos of an earlier restore are waited for any more`() = runTest {
        coEvery { files.restore(file, backup, any(), any()) } returns Result.success(Unit)
        assertThat(restorer.restore(BackupSource.File(file), backup).getOrThrow()).isEqualTo(0)
        assertThat(replacement()?.from).isEqualTo(BackupRecords.Restored(BackupPlace.FILE, madeAt = 7))
        coVerify(exactly = 1) { photoReturn.cancel() }

        coEvery { repository.undoRestore() } returns Result.success(Unit)
        restorer.undo().getOrThrow()
        assertThat(replacement()).isEqualTo(BackupRecords.Replacement(NOW, from = null))
        coVerify(exactly = 2) { planner.startOver(NOW) }
        coVerify(exactly = 2) { photoReturn.cancel() }
    }

    private companion object {
        const val NOW = 1_000L
    }

    private fun StoredBackup.isLocked(isLocked: Boolean?) {
        val content = storage.backups.remove(storage.backups.keys.first { it.key == key })!!
        storage.backups[copy(isLocked = isLocked)] = content
    }

    @Test
    fun `other backups there are known to be locked by their names, or else by how they begin`() = runTest {
        every { files.isLocked(any()) } answers { firstArg<ByteArray>().decodeToString() == "b2" }
        assertThat(restorer.hasLockedNeighbors(kept)).isFalse()
        assertThat(restorer.hasLockedNeighbors(BackupSource.File(file))).isFalse()

        // Only the nearest in time are looked at, and none is loaded as a whole
        for (time in 1L..6) storage.put("b$time", time)
        assertThat(restorer.hasLockedNeighbors(kept)).isFalse()
        assertThat(storage.calls.drop(2)).containsExactly("begin b6", "begin b5", "begin b4").inOrder()
        storage.backups.keys.removeAll { it.name in setOf("b6", "b5") }
        assertThat(restorer.hasLockedNeighbors(kept)).isTrue()

        storage.calls.clear()
        storage.backups.keys.first { it.name == "b1" }.isLocked(true)
        assertThat(restorer.hasLockedNeighbors(kept)).isTrue()
        assertThat(storage.calls).containsExactly("list")
    }

    @Test
    fun `a place that gives no answer is no reason to keep a backup back`() = runTest {
        storage.before = { throw DomainException(DomainError.FOLDER_NO_ANSWER) }
        assertThat(restorer.hasLockedNeighbors(kept)).isFalse()
    }

    @Test
    fun `one that can't be looked at is not known to be locked, also for lack of memory`() = runTest {
        every { files.isLocked(any()) } answers { firstArg<ByteArray>().decodeToString() == "b5" }
        for (time in 4L..6) storage.put("b$time", time)
        storage.before = { if (it == "begin b6") throw OutOfMemoryError("too much") }
        assertThat(restorer.hasLockedNeighbors(kept)).isTrue()

        storage.before = { if (it.startsWith("begin")) throw OutOfMemoryError("too much") }
        assertThat(restorer.hasLockedNeighbors(kept)).isFalse()
        storage.before = { throw OutOfMemoryError("too much") }
        assertThat(restorer.hasLockedNeighbors(kept)).isFalse()
    }

    @Test
    fun `the reminders start over also when the restore can't be noted down`() = runTest {
        val full = BackupRestorer(files, repository, mockk { coEvery { noteReplacement(any(), any()) } throws IOException("No space left") }, photoReturn, planner)
        runCatching { full.restore(kept, backup) }
        coVerify(exactly = 1) { planner.startOver(any()) }
        coEvery { repository.undoRestore() } returns Result.success(Unit)
        runCatching { full.undo() }
        coVerify(exactly = 2) { planner.startOver(any()) }
    }
}
