package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.domain.util.PasswordProblem
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockActions
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockContent
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockRow
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockUiState
import com.youssefsolh.personalwallet.presentation.lockedcopy.PasswordQuestion
import com.youssefsolh.personalwallet.presentation.lockedcopy.UnlockDialog
import org.junit.Test

/** The password for backups: setting, trying and changing it, and opening a backup with it. */
class LockedCopyPicturesTest : ScreenPictures() {

    @get:org.junit.Rule
    val watchdog = object : org.junit.rules.TestWatcher() {
        @Volatile var done = false
        override fun starting(description: org.junit.runner.Description) {
            done = false
            kotlin.concurrent.thread(isDaemon = true) {
                Thread.sleep(60_000)
                if (!done) {
                    val text = description.displayName + "\n" + Thread.getAllStackTraces().entries.joinToString("\n\n") { (t, s) -> t.name + " " + t.state + "\n  " + s.joinToString("\n  ") }
                    java.io.File("build/outputs/roborazzi").mkdirs()
                    java.io.File("build/outputs/roborazzi/threads_actual.png").writeText(text)
                    Runtime.getRuntime().halt(3)
                }
            }
        }
        override fun finished(description: org.junit.runner.Description) { done = true }
    }

    private val off = BackupLockUiState(lock = BackupLockState.OFF)
    private val on = BackupLockUiState(lock = BackupLockState.ON)
    private val lost = BackupLockUiState(lock = BackupLockState.NEEDS_PASSWORD)

    @Composable
    private fun Page(state: BackupLockUiState) = BackupLockContent(state = state, actions = BackupLockActions(), onNavigateBack = {})

    @Test
    fun set() = capture("backup_password_set") { Page(off) }

    @Test
    fun setArabic() = captureArabic("backup_password_set") { Page(off) }

    @Test
    fun setLargeText() = captureLargeText("backup_password_set") { Page(off) }

    @Test
    fun tooCommon() = capture("backup_password_too_common") { Page(off.copy(problem = PasswordProblem.TOO_COMMON)) }

    @Test
    fun different() = capture("backup_password_different") { Page(off.copy(problem = PasswordProblem.NOT_THE_SAME)) }

    @Test
    fun saving() = capture("backup_password_saving") { Page(off.copy(isBusy = true)) }

    @Test
    fun isOn() = capture("backup_password_on") { Page(on) }

    @Test
    fun isOnArabic() = captureArabic("backup_password_on") { Page(on) }

    @Test
    fun isOnLargeText() = captureLargeText("backup_password_on") { Page(on) }

    @Test
    fun right() = capture("backup_password_right") { Page(on.copy(wasRight = true)) }

    @Test
    fun wrong() = capture("backup_password_wrong") { Page(on.copy(wasRight = false)) }

    @Test
    fun change() = capture("backup_password_change") { Page(on.copy(isChoosing = true)) }

    @Test
    fun keyLost() = capture("backup_password_lost") { Page(lost) }

    @Test
    fun keyLostArabic() = captureArabic("backup_password_lost") { Page(lost) }

    @Test
    fun keyLostLargeText() = captureLargeText("backup_password_lost") { Page(lost) }

    @Composable
    private fun Unlock(question: PasswordQuestion) = UnlockDialog(question, onAnswer = { _, _ -> }, onDismiss = {})

    @Test
    fun unlock() = capture("backup_unlock") { Unlock(PasswordQuestion(canLockNew = true)) }

    @Test
    fun unlockArabic() = captureArabic("backup_unlock") { Unlock(PasswordQuestion(canLockNew = true)) }

    @Test
    fun unlockLargeText() = captureLargeText("backup_unlock") { Unlock(PasswordQuestion(canLockNew = true)) }

    @Test
    fun unlockWrong() = capture("backup_unlock_wrong") { Unlock(PasswordQuestion(wasWrong = true)) }

    @Test
    fun unlockWrongArabic() = captureArabic("backup_unlock_wrong") { Unlock(PasswordQuestion(wasWrong = true)) }

    @Test
    fun unlockWrongLargeText() = captureLargeText("backup_unlock_wrong") { Unlock(PasswordQuestion(wasWrong = true, canLockNew = true)) }

    @Test
    fun unlockChecking() = capture("backup_unlock_checking") { Unlock(PasswordQuestion(isChecking = true, canLockNew = true)) }

    /** The row on the backup screen in its three forms. */
    @Composable
    private fun Rows() = Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackupLockState.entries.forEach { BackupLockRow(it, onOpen = {}) }
    }

    @Test
    fun rows() = capture("backup_lock_rows") { Rows() }

    @Test
    fun rowsArabic() = captureArabic("backup_lock_rows") { Rows() }

    @Test
    fun rowsLargeText() = captureLargeText("backup_lock_rows") { Rows() }
}
