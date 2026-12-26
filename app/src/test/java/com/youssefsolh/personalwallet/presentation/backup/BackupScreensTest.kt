package com.youssefsolh.personalwallet.presentation.backup

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.presentation.start.RestoreActions
import com.youssefsolh.personalwallet.presentation.start.RestoreContent
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupContent
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupJob
import com.youssefsolh.personalwallet.screenshot.BackupSampleData
import com.youssefsolh.personalwallet.screenshot.SampleData
import com.youssefsolh.personalwallet.testutil.FixedTime
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What can be done on the screens about backups, and what is asked first. */
@RunWith(RobolectricTestRunner::class)
class BackupScreensTest {

    @get:Rule(order = 0)
    val time = FixedTime(locale = Locale.US)

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val done = mutableListOf<String>()

    private var backup by mutableStateOf(BackupSampleData.allWell)

    private fun showBackup() = rule.setContent {
        BackupContent(
            state = backup,
            now = SampleData.NOW,
            actions = BackupActions(
                onChooseFolder = { done += "choose folder" },
                onBackUpToFolder = { done += "to folder" },
                onFolderIntervalSelected = { done += "folder $it" },
                onStopFolder = { done += "stop folder" },
                onConnectDrive = { done += "connect Drive" },
                onBackUpToDrive = { done += "to Drive" },
                onDriveIntervalSelected = { done += "Drive $it" },
                onDisconnectDrive = { done += "disconnect Drive" },
                onSaveToFile = { done += "to file" },
                onOpenLock = { done += "password" },
                onRestore = { done += "restore" },
                onReturnPhotos = { done += "photos again" }
            ),
            onNavigateBack = {}
        )
    }

    private var restore by mutableStateOf(BackupSampleData.restoreFound)
    private var hasData by mutableStateOf(true)

    private fun showRestore() = rule.setContent {
        RestoreContent(
            state = restore,
            hasData = hasData,
            actions = RestoreActions(
                onRestoreFromFolder = { done += "folder ${it.name}" },
                onRestoreFromDrive = { done += "Drive ${it.name}" },
                onDeleteFromDrive = { done += "delete ${it.name}" },
                onReplaceAnswered = { done += "replace $it" },
                onGoOnAnswered = { done += "go on $it" },
                onAllowNotifications = { done += "allow" },
                onOpenPhoneSettings = { done += "settings" },
                onFinish = { done += "finish" }
            ),
            onNavigateBack = { done += "back" }
        )
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    /** A name of the user's own as it stands in a sentence. */
    private fun quoted(name: String) = "“${ownDirection(name)}”"

    /** The first card is the one that says how the user is doing. */
    private fun tapFirst(text: String) = rule.onAllNodesWithText(text).onFirst().performClick()
    private fun inDialog(text: String) = rule.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    // Whether the data is safe

    @Test
    fun `the first card offers what helps right now`() {
        backup = BackupSampleData.nothing
        showBackup()
        rule.onNodeWithText("There is no backup yet.").assertIsDisplayed()
        tapFirst("Choose a folder")

        backup = BackupSampleData.old
        tapFirst("Choose a folder")

        backup = BackupSampleData.folderGone
        tapFirst("Choose the folder again")

        // Trying again is all there is to do
        backup = BackupSampleData.allWell.copy(health = notWorking(DomainError.BACKUPS_NOT_RUN))
        tapFirst("Back up now")

        // And here it would not help
        backup = BackupSampleData.allWell.copy(health = notWorking(DomainError.BACKUP_LOCK_NEEDS_PASSWORD))
        tapFirst("Enter password")

        backup = BackupSampleData.notConnectedAnyMore
        tapFirst("Connect Google Drive")

        // After data was lost it should come back first
        backup = BackupSampleData.onHold
        tapFirst("Choose a backup")

        assertThat(done).containsExactly(
            "choose folder", "choose folder", "choose folder", "to folder", "password", "connect Drive", "restore"
        ).inOrder()
    }

    @Test
    fun `what the file of another account lacks is said before its data is deleted`() {
        val lost = "What is missing from the file is gone once you delete this data."
        backup = BackupSampleData.notConnectedAnyMore
        showBackup()
        rule.onAllNodesWithText(lost, substring = true).assertCountEquals(0)

        backup = BackupSampleData.otherWithFlaws
        rule.onNodeWithText("Transactions – Rent: not in the backup").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(lost, substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Delete this data").performScrollTo().performClick()
        rule.onNode(hasText(lost, substring = true) and hasAnyAncestor(isDialog())).assertIsDisplayed()
    }

    private fun notWorking(problem: DomainError) =
        BackupHealth(warning = BackupWarning.NotWorking(BackupPlace.FOLDER, SampleData.NOW, problem))

    @Test
    fun `what the first card says is not said a second time where the folder is`() {
        val reason = "The folder can't be found. It may have been deleted, moved or renamed, or the memory card is out."
        backup = BackupSampleData.folderGone
        showBackup()
        rule.onAllNodesWithText(reason).assertCountEquals(1)
        rule.onAllNodesWithText("Choose the folder again").assertCountEquals(1)

        // Found out just now, so the first card does not speak of it yet
        backup = backup.copy(health = BackupSampleData.allWell.health)
        rule.onNodeWithText(reason).performScrollTo()
        tap("Choose the folder again")
        assertThat(done).containsExactly("choose folder")
    }

    @Test
    fun `the sentence about the last backup is a heading, and is read out again when it changes`() {
        showBackup()
        rule.onNodeWithText("Last backup: today, in the folder ${quoted("Documents")}.")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        rule.onNodeWithText("What you have entered since then will be in the next one.").assertIsDisplayed()

        // Without automatic backups nobody makes the next one
        backup = backup.copy(folder = backup.folder.copy(settings = AutoBackupSettings()), driveAccount = null)
        rule.onNodeWithText("What you have entered since then is not in it.").assertIsDisplayed()
    }

    @Test
    fun `while a backup is made nothing else can be begun`() {
        backup = BackupSampleData.allWell.copy(job = BackupJob.BACKING_UP)
        showBackup()
        rule.onAllNodesWithText("Back up now").onFirst().assertIsNotEnabled()
        rule.onNodeWithText("Choose a backup").assertIsNotEnabled()
        backup = BackupSampleData.allWell
        rule.onNodeWithText("Choose a backup").assertIsEnabled()
    }

    // The folder and Google Drive

    @Test
    fun `each place has its own interval`() {
        backup = BackupSampleData.allWell.copy(driveAccount = null)
        showBackup()
        tap("Every month")
        assertThat(done).containsExactly("folder ${AutoBackupInterval.MONTHLY}")
    }

    @Test
    fun `to stop using the folder is asked first, and says that the backups stay`() {
        showBackup()
        tap("Stop using this folder")
        rule.onNodeWithText("The app will make no more backups in ${quoted("Documents")}. The ones there stay.").assertIsDisplayed()
        assertThat(done).isEmpty()
        inDialog("Cancel").performClick()
        assertThat(done).isEmpty()

        tap("Stop using this folder")
        inDialog("Stop using this folder").performClick()
        assertThat(done).containsExactly("stop folder")
    }

    @Test
    fun `a folder on the phone itself comes with a warning`() {
        val hint = "This folder is on this device. If the device gets lost, so do the backups, unless another app copies the folder to another place."
        showBackup()
        rule.onAllNodesWithText(hint).assertCountEquals(0)
        // With another backup in Google Drive it is only a hint at the folder
        backup = backup.copy(chosenFolder = backup.chosenFolder?.copy(isOnThisPhone = true))
        rule.onNodeWithText(hint).performScrollTo().assertIsDisplayed()

        // Without one it is said at the top, and only there
        backup = backup.copy(driveAccount = null)
        rule.onNodeWithText("Last backup: today, in the folder ${quoted("Documents")}.").performScrollTo()
        rule.onNodeWithText(hint).assertIsDisplayed()
    }

    @Test
    fun `the picker is asked to show the phone's own storage, which it hides on old versions of Android`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        for (question in listOf(ChooseFolder().createIntent(context, null), ChooseBackupFile().createIntent(context, arrayOf("*/*")))) {
            val asked = question.extras!!.keySet().filter { "SHOW_ADVANCED" in it && question.getBooleanExtra(it, false) }
            assertThat(asked).containsExactly("android.content.extra.SHOW_ADVANCED", "android.provider.extra.SHOW_ADVANCED")
        }
    }

    @Test
    fun `photos that don't come back can be asked for again`() {
        backup = BackupSampleData.photosOnTheirWay
        showBackup()
        tap("Try again")
        assertThat(done).containsExactly("photos again")
    }

    // Restoring

    @Test
    fun `every backup in the list says which one its buttons are for`() {
        showRestore()
        rule.onAllNodesWithText("From another device", substring = true).assertCountEquals(3)
        rule.onAllNodesWithContentDescription("Restore backup from Mar 15, 2026", substring = true).onFirst().performClick()
        assertThat(done).containsExactly("folder b3")
    }

    @Test
    fun `backups in Google Drive can be deleted after a question, but not on a new phone`() {
        showRestore()
        rule.onNodeWithContentDescription("Delete backup from Mar 6, 2026", substring = true).performScrollTo().performClick()
        inDialog("Delete").performClick()
        assertThat(done).containsExactly("delete b2")

        hasData = false
        rule.onAllNodesWithText("Disconnect").assertCountEquals(1)
        rule.onNodeWithContentDescription("Delete backup from Mar 6, 2026", substring = true).assertDoesNotExist()
    }

    @Test
    fun `nobody leaves in the middle of a restore`() {
        restore = BackupSampleData.restoring
        showRestore()
        rule.onNodeWithContentDescription("Back").performClick()
        assertThat(done).isEmpty()
        restore = BackupSampleData.restoreFound
        rule.onNodeWithContentDescription("Back").performClick()
        assertThat(done).containsExactly("back")
    }

    @Test
    fun `before anything is replaced the user sees what is in the backup, and what is not`() {
        restore = BackupSampleData.restoreQuestion
        showRestore()
        rule.onNodeWithText("Photos that are not in this file: 86.", substring = true).assertIsDisplayed()
        inDialog("Cancel").performClick()
        inDialog("Restore").performClick()
        assertThat(done).containsExactly("replace false", "replace true").inOrder()
    }

    @Test
    fun `on a new phone the app asks whether to go on in the same place`() {
        restore = BackupSampleData.restored
        hasData = false
        showRestore()
        rule.onNodeWithText("Should the app keep making backups in the folder ${quoted("Backups")}, every day when something has changed?").assertIsDisplayed()
        inDialog("Not now").performClick()
        inDialog("Every day").performClick()
        assertThat(done).containsExactly("go on false", "go on true").inOrder()
    }

    @Test
    fun `otherwise there is only something to read`() {
        restore = BackupSampleData.restoredWithoutPhotos
        showRestore()
        inDialog("OK").performClick()
        assertThat(done).containsExactly("finish")
    }

    // Reminders

    @Test
    fun `a finished restore has a way to notifications, which leads to the settings after a no`() {
        restore = BackupSampleData.restoredBlocked
        showRestore()
        inDialog("Allow notifications").performScrollTo().performClick()
        restore = restore.copy(finished = restore.finished?.copy(wasRefused = true))
        inDialog("Open phone settings").performScrollTo().performClick()
        assertThat(done).containsExactly("allow", "settings").inOrder()
    }

    @Test
    fun `the questions before a restore and before undoing it speak of the reminders when these change`() {
        restore = BackupSampleData.restoreQuestion
        showRestore()
        fun lines(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size
        assertThat(lines("It also sets your reminders")).isEqualTo(0)
        restore = restore.copy(opened = restore.opened?.copy(setsReminders = true))
        rule.waitForIdle()
        assertThat(lines("It also sets your reminders")).isEqualTo(1)
    }

    @Test
    fun `undoing says that the reminders go back only when they do`() {
        backup = BackupSampleData.allWell.copy(undoableRestore = SampleData.NOW, undoSetsReminders = false)
        showBackup()
        tap("Undo restore")
        fun lines() = rule.onAllNodesWithText("Your reminders are set as they were then", substring = true).fetchSemanticsNodes().size
        assertThat(lines()).isEqualTo(0)
        backup = backup.copy(undoSetsReminders = true)
        rule.waitForIdle()
        assertThat(lines()).isEqualTo(1)
    }

    @Test
    fun `a backup that should be locked is asked about, and on a new phone nothing is said about data that goes`() {
        restore = BackupSampleData.restoreOpen
        hasData = false
        showRestore()
        fun lines(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size
        assertThat(lines("This backup is not locked")).isEqualTo(1)
        assertThat(lines("It replaces your wallets")).isEqualTo(0)
        inDialog("Restore").performClick()
        assertThat(done).containsExactly("replace true")
    }
}
