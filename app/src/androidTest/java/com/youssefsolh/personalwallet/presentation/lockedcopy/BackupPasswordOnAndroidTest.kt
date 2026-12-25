package com.youssefsolh.personalwallet.presentation.lockedcopy

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import com.youssefsolh.personalwallet.waitFor
import com.youssefsolh.personalwallet.waitForKeyboard
import com.youssefsolh.personalwallet.waitUntilGone
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/** The page about the password and the question for it, with the windows, the keyboard and the encryption of a real Android. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackupPasswordOnAndroidTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Inject
    lateinit var lock: BackupLock

    @Inject
    lateinit var control: BackupLockControl

    @Before
    fun setUp() = hiltRule.inject()

    @After
    fun turnOff() = runBlocking { control.turnOff() }

    private val fields get() = rule.onAllNodes(hasSetTextAction())
    private val isLocked get() = runBlocking { lock.isOn.first() }
    private val isSecure get() = rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    private fun text(@StringRes id: Int) = hasText(rule.activity.getString(id))
    private fun waitFor(matcher: SemanticsMatcher) = rule.waitFor(matcher, TIMEOUT_MS)
    private fun type(field: Int, text: String) {
        fields[field].performTextInput(text)
        waitForKeyboard(rule.activity)
    }

    private fun tap(@StringRes id: Int) = rule.onNode(text(id) and hasClickAction()).performScrollTo().performClick()

    @Test
    fun aPasswordIsSetAndTriedAndTheLockTurnedOffAgain() {
        val viewModel = BackupLockViewModel(control)
        rule.setContent { PersonalWalletTheme { BackupLockScreen(onNavigateBack = {}, viewModel = viewModel) } }
        waitFor(hasSetTextAction())
        assertThat(isSecure).isTrue()
        type(field = 0, PASSWORD)
        type(field = 1, PASSWORD)
        tap(R.string.backup_password_turn_on)
        // On a small screen this message covers a button for a moment
        waitFor(text(R.string.backup_password_turned_on))
        rule.waitUntilGone(text(R.string.backup_password_turned_on), TIMEOUT_MS)
        rule.onNode(text(R.string.backup_password_on_title)).assertExists()
        assertThat(isLocked).isTrue()

        type(field = 0, "another password")
        tap(R.string.backup_password_try_action)
        waitFor(text(R.string.backup_password_wrong))
        fields[0].performTextReplacement(PASSWORD)
        tap(R.string.backup_password_try_action)
        waitFor(text(R.string.backup_password_right))

        tap(R.string.backup_password_turn_off)
        waitFor(isDialog())
        rule.onNode(text(R.string.backup_password_turn_off) and hasAnyAncestor(isDialog())).performClick()
        waitFor(text(R.string.backup_password_turn_on))
        assertThat(isLocked).isFalse()
    }

    @Test
    fun thePasswordOfALockedBackupIsAskedForWithTheKeyboardReady() {
        var isAsking by mutableStateOf(true)
        val answers = mutableListOf<Pair<String, Boolean>>()
        rule.setContent {
            PersonalWalletTheme {
                if (isAsking) {
                    UnlockDialog(
                        question = PasswordQuestion(canLockNew = true),
                        onAnswer = { password, lockNew ->
                            answers += String(password) to lockNew
                            isAsking = false
                        },
                        onDismiss = {}
                    )
                }
            }
        }
        waitFor(hasSetTextAction() and isFocused())
        assertThat(isSecure).isTrue()
        type(field = 0, PASSWORD)
        rule.onNode(text(R.string.backup_unlock_action) and hasClickAction()).performClick()
        rule.waitUntilGone(isDialog(), TIMEOUT_MS)
        assertThat(answers).containsExactly(PASSWORD to true)
        rule.waitUntil(TIMEOUT_MS) { !isSecure }
    }

    private companion object {
        const val PASSWORD = "my dog eats blue socks"

        /** Making a key takes seconds on a slow emulator. */
        const val TIMEOUT_MS = 60_000L
    }
}
