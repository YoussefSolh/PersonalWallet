package com.youssefsolh.personalwallet.data.backup

import androidx.work.NetworkType
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.backup.AutoBackupRun.Outcome
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import com.youssefsolh.personalwallet.testutil.FakeStorage
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** One automatic backup, to a place that works or does not. */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoBackupRunTest {

    /** Stands for any place, not only Google Drive. */
    private class FakeTarget(override val name: String = "somewhere") : AutoBackupTarget {
        val place = FakeStorage(id = "settings of $name")
        var problem: Throwable? = null

        override suspend fun settingsId() = "settings of $name"
        override fun network(settings: AutoBackupSettings) = NetworkType.NOT_REQUIRED
        override suspend fun storage(): BackupStorage = problem?.let { throw it } ?: place
    }

    private val target = FakeTarget()
    private val owner: DataOwner = mockk()
    private val userData: UserDataRepository = mockk()
    private val backups: BackupRepository = mockk()
    private val preferences: UserPreferences = mockk()
    private val records = BackupRecords(MemorySettings())

    /** Which backups and photos were kept, and in which order. */
    private val kept = mutableListOf<String>()
    private val keeper: BackupKeeper = mockk()
    private val traffic = BackupTraffic()
    private val run = AutoBackupRun(owner, userData, backups, preferences, records, keeper, traffic)

    private val settings = MutableStateFlow(mapOf(target.settingsName() to AutoBackupSettings(AutoBackupInterval.DAILY)))
    private val backup = BackupData(emptyList(), emptyList(), emptyList(), timestamp = 7L)
    private val now = TimeUnit.DAYS.toMillis(1_000)

    private fun FakeTarget.settingsName() = "settings of $name"
    private val hasFailed get() = settings.value.getValue(target.settingsName()).lastFailed

    @Before
    fun setup() {
        coEvery { owner.id() } returns "guest_1"
        coEvery { userData.countWallets("guest_1") } returns 1
        coEvery { backups.createBackup() } returns Result.success(backup)
        coEvery { keeper.save(any(), backup) } coAnswers {
            val id = firstArg<BackupStorage>().recordId()
            kept += "backup in $id"
            records.noteTime(id, now)
            Result.success(mockk())
        }
        coEvery { keeper.copyPhotos(any(), backup, any()) } coAnswers {
            val id = firstArg<BackupStorage>().recordId()
            kept += "photos in $id"
            records.notePhotosToCome(id, 0)
            Result.success(Unit)
        }
        coEvery { keeper.opensLikeNewOnes(any()) } returns true
        every { preferences.isAutoBackupHeld() } returns false
        every { preferences.autoBackup(any()) } answers {
            val id = firstArg<String>()
            settings.map { it[id] ?: AutoBackupSettings() }
        }
        coEvery { preferences.setAutoBackupFailed(any(), any(), any()) } answers {
            val id = firstArg<String>()
            settings.value += id to (settings.value[id] ?: AutoBackupSettings()).copy(lastFailed = secondArg(), problem = thirdArg())
        }
    }

    @Test
    fun `a backup that is due goes to its target, its photos follow, and an earlier failure is over`() = runTest {
        settings.value = mapOf(
            target.settingsName() to AutoBackupSettings(AutoBackupInterval.DAILY, lastFailed = true, problem = DomainError.DRIVE_FULL)
        )

        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.DONE)
        assertThat(kept).containsExactly("backup in settings of somewhere", "photos in settings of somewhere").inOrder()
        assertThat(settings.value.getValue(target.settingsName())).isEqualTo(AutoBackupSettings(AutoBackupInterval.DAILY))
    }

    @Test
    fun `each target has settings and times of its own`() = runTest {
        val other = FakeTarget("elsewhere")
        assertThat(run(other, now, isLastTry = false)).isEqualTo(Outcome.NOT_DUE)

        records.noteTime(target.settingsName(), now - 1)
        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.NOT_DUE)
        assertThat(kept).isEmpty()
        // A run that has nothing to do does not even open the database
        coVerify(exactly = 0) { backups.createBackup() }
        coVerify(exactly = 0) { userData.countWallets(any()) }
    }

    @Test
    fun `without internet it is tried again, and only the last try is a failure`() = runTest {
        target.problem = DomainException(DomainError.NO_INTERNET, cause = UnknownHostException())

        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.TRY_AGAIN)
        assertThat(hasFailed).isFalse()

        assertThat(run(target, now, isLastTry = true)).isEqualTo(Outcome.FAILED)
        assertThat(hasFailed).isTrue()
    }

    @Test
    fun `what only the user can repair is shown at once, with the reason`() = runTest {
        val problems = listOf(
            DomainError.DRIVE_NOT_CONNECTED, DomainError.DRIVE_PERMISSION_NEEDED, DomainError.DRIVE_FULL,
            DomainError.FOLDER_GONE, DomainError.FOLDER_NOT_ALLOWED, DomainError.FOLDER_FULL, DomainError.FOLDER_NOT_USABLE,
            DomainError.BACKUP_NOT_KEPT, DomainError.BACKUP_LOCK_NEEDS_PASSWORD
        )
        for (problem in problems) {
            settings.value = mapOf(target.settingsName() to AutoBackupSettings(AutoBackupInterval.DAILY))
            target.problem = DomainException(problem)

            assertWithMessage("$problem").that(run(target, now, isLastTry = false)).isEqualTo(Outcome.FAILED)
            assertThat(settings.value.getValue(target.settingsName()).problem).isEqualTo(problem)
            assertThat(hasFailed).isTrue()
        }
    }

    @Test
    fun `data that can not be read is a failure too, and nothing is written`() = runTest {
        coEvery { backups.createBackup() } returns Result.failure(IllegalStateException("database is locked"))

        assertThat(run(target, now, isLastTry = true)).isEqualTo(Outcome.FAILED)
        assertThat(kept).isEmpty()
        assertThat(hasFailed).isTrue()
    }

    @Test
    fun `an app whose database can not be opened touches no backup`() = runTest {
        coEvery { userData.countWallets(any()) } throws IllegalStateException("The key does not fit the database")

        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.TRY_AGAIN)
        assertThat(run(target, now, isLastTry = true)).isEqualTo(Outcome.FAILED)
        assertThat(kept).isEmpty()
        assertThat(target.place.calls).isEmpty()
    }

    @Test
    fun `an empty app never replaces good backups, and that is no failure`() = runTest {
        coEvery { userData.countWallets("guest_1") } returns 0

        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.NOT_DUE)
        assertThat(kept).isEmpty()
        assertThat(hasFailed).isFalse()
        assertThat(records.times(target.settingsName()).first().checkedAt).isEqualTo(now)
    }

    @Test
    fun `after data was lost, backups wait for the user, and photos too`() = runTest {
        every { preferences.isAutoBackupHeld() } returns true
        records.notePhotosToCome(target.settingsName(), 3)
        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.NOT_DUE)
        assertThat(kept).isEmpty()
    }

    @Test
    fun `photos that were interrupted go on, although the backup itself is done for today`() = runTest {
        records.noteTime(target.settingsName(), now - 1)
        records.notePhotosToCome(target.settingsName(), 3)
        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.DONE)
        assertThat(kept).containsExactly("photos in settings of somewhere")
        assertThat(run(target, now, isLastTry = false)).isEqualTo(Outcome.NOT_DUE)
    }

    @Test
    fun `photos make way for somebody who waits for all backups to end, and go on later`() = runTest {
        coEvery { keeper.copyPhotos(any(), backup, any()) } coAnswers {
            val goOn = thirdArg<() -> Boolean>()
            while (goOn()) delay(1_000)
            Result.success(Unit)
        }
        val night = async { run(target, now, isLastTry = true) }
        runCurrent()
        assertThat(night.isCompleted).isFalse()

        assertThat(traffic.stop { "nothing moves" }).isEqualTo("nothing moves")
        assertThat(night.await()).isEqualTo(Outcome.TRY_AGAIN)
        assertThat(hasFailed).isFalse()
    }

    @Test
    fun `after a backup by hand only its photos are copied, also when nothing is automatic`() = runTest {
        settings.value = emptyMap()
        assertThat(run(target, now, isLastTry = false, photosOnly = true)).isEqualTo(Outcome.DONE)
        assertThat(kept).containsExactly("photos in settings of somewhere")
    }
}
