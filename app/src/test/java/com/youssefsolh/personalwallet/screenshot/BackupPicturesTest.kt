package com.youssefsolh.personalwallet.screenshot

import android.net.Uri
import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.ChosenFolder
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.DataUse
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.presentation.backup.BackupNotice
import com.youssefsolh.personalwallet.presentation.backup.RestoreUiState
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockRow
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.start.RestoreActions
import com.youssefsolh.personalwallet.presentation.start.RestoreContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupContent
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupUiState
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.annotation.Config

/** Backups in all their states: the screen about them, restoring one, and what Home says about them. */
class BackupPicturesTest : ScreenPictures() {

    @Composable
    private fun Backup(state: BackupUiState) = BackupContent(
        state = state,
        now = SampleData.NOW,
        actions = BackupActions(),
        onNavigateBack = {},
        lockRow = { BackupLockRow(if (state.isLocked) BackupLockState.ON else BackupLockState.OFF, onOpen = {}) }
    )

    // Tall enough to show every card

    @Test
    @Config(qualifiers = "+h1700dp")
    fun backup() = capture("backup") { Backup(BackupSampleData.allWell) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun backupArabic() = captureArabic("backup") { Backup(BackupSampleData.allWell) }

    @Test
    @Config(qualifiers = "+h3600dp")
    fun backupLargeText() = captureLargeText("backup") { Backup(BackupSampleData.allWell) }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun nothingYet() = capture("backup_none") { Backup(BackupSampleData.nothing) }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun nothingYetArabic() = captureArabic("backup_none") { Backup(BackupSampleData.nothing) }

    @Test
    @Config(qualifiers = "+h2800dp")
    fun nothingYetLargeText() = captureLargeText("backup_none") { Backup(BackupSampleData.nothing) }

    @Test
    fun flaws() = capture("backup_flaws") { Backup(BackupSampleData.withFlaws) }

    @Test
    fun flawsArabic() = captureArabic("backup_flaws") { Backup(BackupSampleData.withFlaws) }

    @Test
    fun onlyOnThisPhone() = capture("backup_only_here") { Backup(BackupSampleData.onlyOnThisPhone) }

    @Test
    fun old() = capture("backup_old") { Backup(BackupSampleData.old) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun folderGone() = capture("backup_folder_gone") { Backup(BackupSampleData.folderGone) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun folderGoneArabic() = captureArabic("backup_folder_gone") { Backup(BackupSampleData.folderGone) }

    @Test
    @Config(qualifiers = "+h2200dp")
    fun folderGoneLargeText() = captureLargeText("backup_folder_gone") { Backup(BackupSampleData.folderGone) }

    @Test
    @Config(qualifiers = "+h1900dp")
    fun photosOnTheirWay() = capture("backup_photos") { Backup(BackupSampleData.photosOnTheirWay) }

    @Test
    @Config(qualifiers = "+h1900dp")
    fun photosOnTheirWayArabic() = captureArabic("backup_photos") { Backup(BackupSampleData.photosOnTheirWay) }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun onHold() = capture("backup_on_hold") { Backup(BackupSampleData.onHold) }

    @Test
    fun fileDamaged() = capture("backup_file_damaged") { Backup(BackupSampleData.fileDamaged) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun notConnectedAnyMore() = capture("backup_not_connected") { Backup(BackupSampleData.notConnectedAnyMore) }

    @Test
    @Config(qualifiers = "+h2100dp")
    fun otherWithFlaws() = capture("backup_other_flaws") { Backup(BackupSampleData.otherWithFlaws) }

    @Test
    @Config(qualifiers = "+h1900dp")
    fun otherWithFlawsArabic() = captureArabic("backup_other_flaws") { Backup(BackupSampleData.otherWithFlaws) }

    // Restoring

    @Composable
    private fun Restore(state: RestoreUiState, hasData: Boolean = false) =
        RestoreContent(state = state, hasData = hasData, actions = RestoreActions(), onNavigateBack = {})

    /** On a new phone, before anything is chosen. */
    @Test
    fun restore() = capture("restore") { Restore(BackupSampleData.restore) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun restoreFound() = capture("restore_connected") { Restore(BackupSampleData.restoreFound, hasData = true) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun restoreFoundArabic() = captureArabic("restore_connected") { Restore(BackupSampleData.restoreFound, hasData = true) }

    @Test
    @Config(qualifiers = "+h2400dp")
    fun restoreFoundLargeText() = captureLargeText("restore_connected") { Restore(BackupSampleData.restoreFound, hasData = true) }

    @Test
    fun restoreNothingFound() = capture("restore_nothing_found") { Restore(BackupSampleData.restoreNothingFound) }

    @Test
    fun restoreFailed() = capture("restore_failed") { Restore(BackupSampleData.restoreFailed) }

    @Test
    fun restoreQuestion() = capture("restore_question") { Restore(BackupSampleData.restoreQuestion, hasData = true) }

    @Test
    fun restoreQuestionArabic() = captureArabic("restore_question") { Restore(BackupSampleData.restoreQuestion, hasData = true) }

    @Test
    fun restoreQuestionLargeText() = captureLargeText("restore_question") { Restore(BackupSampleData.restoreQuestion, hasData = true) }

    @Test
    fun restoreOpen() = capture("restore_open_backup") { Restore(BackupSampleData.restoreOpen) }

    @Test
    fun restoreOpenArabic() = captureArabic("restore_open_backup") { Restore(BackupSampleData.restoreOpen) }

    @Test
    fun restoreOpenLargeText() = captureLargeText("restore_open_backup") { Restore(BackupSampleData.restoreOpen) }

    @Test
    fun restored() = capture("restore_finished") { Restore(BackupSampleData.restored) }

    @Test
    fun restoredArabic() = captureArabic("restore_finished") { Restore(BackupSampleData.restored) }

    @Test
    fun restoredLargeText() = captureLargeText("restore_finished") { Restore(BackupSampleData.restored) }

    @Test
    fun restoredWithoutPhotos() = capture("restore_without_photos") { Restore(BackupSampleData.restoredWithoutPhotos) }

    @Test
    fun restoredQuieter() = capture("restore_reminders_off") { Restore(BackupSampleData.restoredQuieter) }

    @Test
    fun restoredQuieterArabic() = captureArabic("restore_reminders_off") { Restore(BackupSampleData.restoredQuieter) }

    @Test
    fun restoredQuieterLargeText() = captureLargeText("restore_reminders_off") { Restore(BackupSampleData.restoredQuieter) }

    @Test
    fun restoredBlocked() = capture("restore_reminders_blocked") { Restore(BackupSampleData.restoredBlocked) }

    @Test
    fun restoredBlockedArabic() = captureArabic("restore_reminders_blocked") { Restore(BackupSampleData.restoredBlocked) }

    @Test
    fun restoredBlockedLargeText() = captureLargeText("restore_reminders_blocked") { Restore(BackupSampleData.restoredBlocked) }

    // Home

    @Composable
    private fun Home(warning: BackupWarning) = TabScreen(TopLevelTab.HOME) {
        HomeContent(state = HomeSamples.home.copy(notice = noticeAbout(warning)), actions = HomeActions(), transactionActions = TransactionActions())
    }

    private fun noticeAbout(warning: BackupWarning) = runBlocking {
        val watch: BackupWatch = mockk {
            every { health() } returns flowOf(BackupHealth(warning = warning))
            every { use() } returns flowOf(DataUse(entries = 50, since = 0, isEmpty = false))
        }
        val folder: BackupFolder = mockk { every { chosen } returns flowOf(ChosenFolder(Uri.EMPTY, "Documents", isOnThisPhone = false)) }
        BackupNotice(watch, folder, MemorySettings()).also { it.now = { SampleData.NOW } }.observe().first()
    }

    private val notWorking = BackupWarning.NotWorking(BackupPlace.FOLDER, SampleData.NOW - 6 * 86_400_000L, DomainError.FOLDER_GONE)

    @Test
    fun noticeNone() = capture("home_backup_none") { Home(BackupWarning.None) }

    @Test
    fun noticeOld() = capture("home_backup_old") { Home(BackupWarning.Old(SampleData.NOW - 43 * 86_400_000L)) }

    @Test
    fun noticeNotWorking() = capture("home_backup_not_working") { Home(notWorking) }

    @Test
    fun noticeNotWorkingArabic() = captureArabic("home_backup_not_working") { Home(notWorking) }

    @Test
    fun noticeNotWorkingLargeText() = captureLargeText("home_backup_not_working") { Home(notWorking) }
}
