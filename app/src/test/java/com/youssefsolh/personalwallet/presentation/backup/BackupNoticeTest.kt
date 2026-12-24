package com.youssefsolh.personalwallet.presentation.backup

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.ChosenFolder
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.DataUse
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BackupNoticeTest {

    private var now = 1_000 * DAY
    private val health = MutableStateFlow(BackupHealth(warning = BackupWarning.None))
    private val use = MutableStateFlow(DataUse(entries = 10, since = now - 2 * DAY, isEmpty = false))
    private val chosen = MutableStateFlow<ChosenFolder?>(null)
    private val watch: BackupWatch = mockk {
        every { health() } returns health
        every { use() } returns use
    }
    private val folder: BackupFolder = mockk { every { chosen } returns this@BackupNoticeTest.chosen }
    private val settings = MemorySettings()

    /** Also what a new start of the app has. */
    private val source get() = BackupNotice(watch, folder, settings).also { it.now = { now } }
    private suspend fun notice() = source.observe().first()
    private fun title(notice: HomeNotice?) = (notice?.title as? UiText.Resource)?.id

    @Test
    fun `without a backup it says what that means, and leads to the screen about backups`() = runTest {
        with(checkNotNull(notice())) {
            assertThat(importance).isEqualTo(HomeNotice.Importance.DATA_AT_RISK)
            assertThat(title).isEqualTo(UiText.Resource(R.string.notice_backup_none_title))
            assertThat(destination).isEqualTo(BackupRoute)
        }
        health.value = BackupHealth()
        assertThat(notice()).isNull()
    }

    @Test
    fun `a new app and an empty one are left in peace`() = runTest {
        use.value = DataUse(entries = 9, since = now - 6 * DAY, isEmpty = false)
        assertThat(notice()).isNull()
        use.value = DataUse(entries = 0, since = now - 60 * DAY, isEmpty = true)
        assertThat(notice()).isNull()
    }

    @Test
    fun `an old backup is named by its date`() = runTest {
        health.value = BackupHealth(warning = BackupWarning.Old(now - 31 * DAY))
        assertThat(notice()?.title).isEqualTo(UiText.Resource(R.string.notice_backup_old_title, listOf(formatDate(now - 31 * DAY))))
    }

    @Test
    fun `automatic backups that have stopped are told with the place and the reason`() = runTest {
        chosen.value = ChosenFolder(mockk<Uri>(), "Documents", isOnThisPhone = false)
        val since = now - 3 * DAY
        val sentence = UiText.Resource(
            R.string.backup_health_not_working,
            listOf(UiText.Resource(R.string.backup_place_folder, listOf(ownDirection("Documents"))), formatDate(since))
        )
        health.value = BackupHealth(warning = BackupWarning.NotWorking(BackupPlace.FOLDER, since, DomainError.FOLDER_GONE))
        assertThat(notice()?.text)
            .isEqualTo(UiText.Resource(R.string.two_sentences, listOf(sentence, UiText.Resource(R.string.error_folder_gone))))

        // Also when nothing has failed, because the phone never let the app work
        health.value = BackupHealth(warning = BackupWarning.NotWorking(BackupPlace.FOLDER, since, DomainError.BACKUPS_NOT_RUN))
        assertThat(notice()?.text)
            .isEqualTo(UiText.Resource(R.string.two_sentences, listOf(sentence, UiText.Resource(R.string.error_backups_not_run))))
    }

    @Test
    fun `closed it stays away for a week, also after a new start`() = runTest {
        source.onDismissed()
        assertThat(notice()).isNull()
        now += 6 * DAY
        assertThat(notice()).isNull()
        now += DAY
        assertThat(title(notice())).isEqualTo(R.string.notice_backup_none_title)
    }

    @Test
    fun `a different reason does not wait for that week`() = runTest {
        source.onDismissed()
        // A backup was made, and then the folder was deleted
        val folderStopped = BackupWarning.NotWorking(BackupPlace.FOLDER, now, DomainError.FOLDER_GONE)
        health.value = BackupHealth(warning = folderStopped)
        assertThat(title(notice())).isEqualTo(R.string.notice_backup_not_working_title)

        source.onDismissed()
        assertThat(notice()).isNull()
        // The same place with another problem is still the same trouble
        health.value = BackupHealth(warning = folderStopped.copy(problem = DomainError.FOLDER_FULL))
        assertThat(notice()).isNull()
        health.value = BackupHealth(warning = folderStopped.copy(place = BackupPlace.DRIVE))
        assertThat(notice()).isNotNull()
    }

    @Test
    fun `what another notice tells is not told twice`() = runTest {
        // The check that has found it leads here, too
        health.value = BackupHealth(warning = BackupWarning.DamagedFile)
        assertThat(notice()).isNull()
        // The one about the password leads to where it can be entered
        health.value = BackupHealth(
            warning = BackupWarning.NotWorking(BackupPlace.FOLDER, now - 3 * DAY, DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
        )
        assertThat(notice()).isNull()
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
