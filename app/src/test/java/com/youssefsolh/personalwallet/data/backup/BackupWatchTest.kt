package com.youssefsolh.personalwallet.data.backup

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupRecord
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.DataUse
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.CheckResult
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** What is known about the backups in all three places, put together. */
class BackupWatchTest {

    private val now = 1_000 * DAY
    private val records = BackupRecords(MemorySettings())
    private val automatic = MutableStateFlow(emptyMap<String, AutoBackupSettings>())
    private var isHeld = false
    private val preferences: UserPreferences = mockk {
        every { autoBackup(any()) } answers { automatic.map { it[firstArg()] ?: AutoBackupSettings() } }
        every { isAutoBackupHeld() } answers { isHeld }
    }
    private val owner: DataOwner = mockk { coEvery { id() } returns ALEX }

    /** When something was entered last. */
    private var lastChange = now - DAY
    private val use = MutableStateFlow(DataUse(entries = 1, since = 1, isEmpty = false))
    private val userData: UserDataRepository = mockk {
        every { observeUse(ALEX) } returns use
        coEvery { wasChangedAfter(ALEX, any()) } answers { lastChange > secondArg<Long>() }
    }
    private val check = MutableStateFlow<CheckResult?>(null)
    private val checkRecord: CheckRecord = mockk { every { result } returns check }
    private val watch = BackupWatch(records, preferences, owner, userData, checkRecord).also { it.now = { now } }

    private suspend fun health() = watch.health().first()

    @Test
    fun `each place is known by its own times and settings`() = runTest {
        records.noteTime(BackupRecords.FILE, 3)
        records.noteTime(FolderStorage.RECORD_ID, 4)
        records.notePhotosToCome(FolderStorage.RECORD_ID, 7)
        automatic.value = mapOf(
            FolderStorage.RECORD_ID to AutoBackupSettings(AutoBackupInterval.WEEKLY, lastFailed = true, problem = DomainError.FOLDER_FULL, since = 2),
            ALEX to AutoBackupSettings(AutoBackupInterval.DAILY, wifiOnly = true, since = 1)
        )
        assertThat(watch.places().first()).containsExactly(
            BackupRecord(BackupPlace.FILE, madeAt = 3),
            BackupRecord(
                BackupPlace.FOLDER, madeAt = 4, everyDays = 7, automaticSince = 2, hasFailed = true, problem = DomainError.FOLDER_FULL,
                photosToCome = 7
            ),
            BackupRecord(BackupPlace.DRIVE, everyDays = 1, automaticSince = 1, needsWifi = true)
        ).inOrder()
    }

    @Test
    fun `after data was lost that is the reason, until the user has done something about it`() = runTest {
        automatic.value = mapOf(ALEX to AutoBackupSettings(AutoBackupInterval.DAILY, since = now - 5 * DAY))
        isHeld = true
        assertThat(health().warning).isEqualTo(BackupWarning.NotWorking(BackupPlace.DRIVE, now - 5 * DAY, DomainError.BACKUPS_ON_HOLD))
        records.noteTime(ALEX, now - 4 * DAY)
        assertThat(health().warning).isEqualTo(BackupWarning.NotWorking(BackupPlace.DRIVE, now - 4 * DAY, DomainError.BACKUPS_ON_HOLD))
    }

    @Test
    fun `it follows what is entered`() = runTest {
        records.noteTime(BackupRecords.FILE, now)
        // The names of files show no more than the second
        lastChange = now + 900
        assertThat(health().isChangedSince).isFalse()
        lastChange = now + 1_100
        use.value = use.value.copy(entries = 2)
        assertThat(health().isChangedSince).isTrue()
    }

    @Test
    fun `a restored backup is known, and a damaged data file comes before everything else`() = runTest {
        lastChange = now - 9 * DAY
        records.noteReplacement(now, BackupRecords.Restored(BackupPlace.DRIVE, madeAt = now - 8 * DAY))
        assertThat(health().newest).isEqualTo(BackupRecord(BackupPlace.DRIVE, madeAt = now - 8 * DAY))
        assertThat(health().warning).isNull()

        check.value = CheckResult(now, isFileDamaged = true)
        assertThat(health().warning).isEqualTo(BackupWarning.DamagedFile)
    }

    private companion object {
        const val DAY = 86_400_000L
        const val ALEX = "alex"
    }
}
