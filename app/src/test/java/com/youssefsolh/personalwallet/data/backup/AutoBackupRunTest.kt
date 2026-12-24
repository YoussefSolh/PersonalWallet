package com.youssefsolh.personalwallet.data.backup

import androidx.work.NetworkType
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupRun.Outcome
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.net.UnknownHostException

/** One automatic backup, to a place that works or does not. */
class AutoBackupRunTest {

    /** Stands for any place, not only Google Drive. */
    private class FakeTarget(override val name: String = "somewhere") : AutoBackupTarget {
        val saved = mutableListOf<BackupData>()
        var problem: Throwable? = null

        override suspend fun settingsId() = "settings of $name"
        override fun network(settings: AutoBackupSettings) = NetworkType.NOT_REQUIRED
        override suspend fun save(backup: BackupData): Result<Unit> =
            problem?.let { Result.failure(it) } ?: Result.success(Unit).also { saved += backup }
    }

    private val target = FakeTarget()
    private val owner: DataOwner = mockk()
    private val userData: UserDataRepository = mockk()
    private val backups: BackupRepository = mockk()
    private val preferences: UserPreferences = mockk()
    private val run = AutoBackupRun(owner, userData, backups, preferences)

    private val settings = MutableStateFlow(mapOf(target.settingsName() to AutoBackupSettings(AutoBackupInterval.DAILY)))
    private val backup = BackupData(emptyList(), emptyList(), emptyList(), timestamp = 7L)

    private fun FakeTarget.settingsName() = "settings of $name"
    private val hasFailed get() = settings.value.getValue(target.settingsName()).lastFailed

    @Before
    fun setup() {
        coEvery { owner.id() } returns "guest_1"
        coEvery { userData.countWallets("guest_1") } returns 1
        coEvery { backups.createBackup() } returns Result.success(backup)
        every { preferences.isAutoBackupHeld() } returns false
        every { preferences.lastBackupTime(any()) } returns flowOf(null)
        every { preferences.autoBackup(any()) } answers {
            val id = firstArg<String>()
            settings.map { it[id] ?: AutoBackupSettings() }
        }
        coEvery { preferences.setAutoBackupFailed(any(), any()) } answers {
            val id = firstArg<String>()
            settings.value += id to (settings.value[id] ?: AutoBackupSettings()).copy(lastFailed = secondArg())
        }
    }

    @Test
    fun `a backup that is due goes to its target, and an earlier failure is over`() = runTest {
        settings.value = mapOf(target.settingsName() to AutoBackupSettings(AutoBackupInterval.DAILY, lastFailed = true))

        assertThat(run(target, now = 1_000L, isLastTry = false)).isEqualTo(Outcome.DONE)
        assertThat(target.saved).containsExactly(backup)
        assertThat(hasFailed).isFalse()
    }

    @Test
    fun `each target has settings and times of its own`() = runTest {
        val other = FakeTarget("elsewhere")
        assertThat(run(other, now = 1_000L, isLastTry = false)).isEqualTo(Outcome.NOT_DUE)
        assertThat(other.saved).isEmpty()

        every { preferences.lastBackupTime(target.settingsName()) } returns flowOf(999L)
        assertThat(run(target, now = 1_000L, isLastTry = false)).isEqualTo(Outcome.NOT_DUE)
        coVerify(exactly = 0) { backups.createBackup() }
    }

    @Test
    fun `without internet it is tried again, and only the last try is a failure`() = runTest {
        target.problem = DomainException(DomainError.NO_INTERNET, cause = UnknownHostException())

        assertThat(run(target, now = 1_000L, isLastTry = false)).isEqualTo(Outcome.TRY_AGAIN)
        assertThat(hasFailed).isFalse()

        assertThat(run(target, now = 1_000L, isLastTry = true)).isEqualTo(Outcome.FAILED)
        assertThat(hasFailed).isTrue()
    }

    @Test
    fun `what only the user can repair is shown at once`() = runTest {
        val problems = listOf(DomainError.DRIVE_NOT_CONNECTED, DomainError.DRIVE_PERMISSION_NEEDED, DomainError.DRIVE_FULL)
        for (problem in problems) {
            settings.value = mapOf(target.settingsName() to AutoBackupSettings(AutoBackupInterval.DAILY))
            target.problem = DomainException(problem)

            assertThat(run(target, now = 1_000L, isLastTry = false)).isEqualTo(Outcome.FAILED)
            assertThat(hasFailed).isTrue()
        }
    }

    @Test
    fun `data that can not be read is a failure too`() = runTest {
        coEvery { backups.createBackup() } returns Result.failure(IllegalStateException("database is locked"))

        assertThat(run(target, now = 1_000L, isLastTry = true)).isEqualTo(Outcome.FAILED)
        assertThat(target.saved).isEmpty()
        assertThat(hasFailed).isTrue()
    }
}
