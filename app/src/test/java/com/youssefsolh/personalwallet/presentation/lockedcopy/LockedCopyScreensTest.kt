package com.youssefsolh.personalwallet.presentation.lockedcopy

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.domain.util.PasswordProblem
import com.youssefsolh.personalwallet.screenshot.EXACT
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The fields for a password, with a keyboard in front of them. */
@RunWith(RobolectricTestRunner::class)
class LockedCopyScreensTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var activity: ComponentActivity
    private val password = "my dog eats blue socks"
    private val isSecure get() = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    private var question by mutableStateOf<PasswordQuestion?>(PasswordQuestion(canLockNew = true))
    private val answers = mutableListOf<Pair<String, Boolean>>()

    private fun showDialog() = rule.setContent {
        activity = LocalActivity.current as ComponentActivity
        question?.let { UnlockDialog(it, onAnswer = { typed, lockNew -> answers += String(typed) to lockNew }, onDismiss = { question = null }) }
    }

    private var state by mutableStateOf(BackupLockUiState(lock = BackupLockState.OFF))
    private val chosen = mutableListOf<Pair<String, String>>()
    private val checked = mutableListOf<String>()
    private var typing = 0

    private val actions = BackupLockActions(
        onChoose = { typed, again -> chosen += String(typed) to String(again) },
        onCheck = { checked += String(it) },
        onTyping = { typing++ }
    )

    private fun showScreen() = rule.setContent { BackupLockContent(state, actions, onNavigateBack = {}) }

    private val fields get() = rule.onAllNodes(hasSetTextAction())

    /** What is drawn in the field. */
    private val SemanticsNodeInteraction.shown: String
        get() {
            val layouts = mutableListOf<TextLayoutResult>()
            fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            return layouts.single().layoutInput.text.text
        }

    /** What a screen reader gets as the content of the field. */
    private val SemanticsNodeInteraction.readOut: String
        get() = fetchSemanticsNode().let { node ->
            val view = (node.root as ViewRootForTest).view
            view.accessibilityNodeProvider.createAccessibilityNodeInfo(node.id)!!.also { assertThat(it.isPassword).isTrue() }.text.toString()
        }

    @Test
    fun `the dialog hands over what was typed, and whether to lock new backups with it`() {
        showDialog()
        rule.onNodeWithText("Open").assertIsNotEnabled()
        fields[0].performTextInput(password)
        rule.onNodeWithText("Also lock new backups on this device with this password").assertIsOn()
        rule.onNodeWithText("Open").performClick()
        rule.onNodeWithText("Also lock new backups on this device with this password").performClick().assertIsOff()
        fields[0].performImeAction()
        assertThat(answers).containsExactly(password to true, password to false).inOrder()
    }

    @Test
    fun `where new backups are locked already the dialog does not offer it`() {
        question = PasswordQuestion()
        showDialog()
        rule.onAllNodesWithText("Also lock new backups on this device with this password").fetchSemanticsNodes().let { assertThat(it).isEmpty() }
        fields[0].performTextInput(password)
        rule.onNodeWithText("Open").performClick()
        assertThat(answers).containsExactly(password to false)
    }

    @Test
    fun `a wrong password can be corrected, without typing it again`() {
        showDialog()
        fields[0].performTextInput("my dog eats blue sock")
        rule.onNodeWithText("Open").performClick()

        question = PasswordQuestion(isChecking = true)
        rule.onNodeWithText("Open").assertIsNotEnabled()
        rule.onNodeWithText("Checking the password…").assertExists()

        question = PasswordQuestion(wasWrong = true)
        val error = rule.onNodeWithText("This password doesn't open the backup.", substring = true)
        error.assertExists()
        fields[0].performTextInput("s")
        error.assertDoesNotExist()
        rule.onNodeWithText("Open").performClick()
        assertThat(answers.last().first).isEqualTo(password)

        // The same answer, wrong again: the error comes back
        question = PasswordQuestion(isChecking = true, wasWrong = true)
        error.assertDoesNotExist()
        question = PasswordQuestion(wasWrong = true)
        error.assertExists()
    }

    @Test
    fun `a password is hidden until the user wants to see it`() {
        showScreen()
        fields[0].performTextInput(password)
        fields[1].performTextInput(password)
        assertThat(fields[0].shown).doesNotContain("dog")
        assertThat(fields[0].readOut).doesNotContain("dog")
        rule.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        assertThat(fields[0].shown).isEqualTo(password)
        assertThat(fields[1].shown).isEqualTo(password)
        rule.onNodeWithContentDescription("Hide password").performClick()
        assertThat(fields[0].shown).doesNotContain("dog")
    }

    @Test
    fun `both passwords are handed over, and typing is told`() {
        showScreen()
        fields[0].performTextInput(password)
        fields[1].performTextInput("something else")
        rule.runOnIdle { assertThat(typing).isGreaterThan(0) }
        rule.onNodeWithText("Turn on the lock").performScrollTo().performClick()
        assertThat(chosen).containsExactly(password to "something else")
    }

    @Test
    fun `each problem is shown where it belongs`() {
        showScreen()
        for ((problem, text) in mapOf(
            PasswordProblem.TOO_SHORT to "Too short", PasswordProblem.TOO_COMMON to "one of the first passwords",
            PasswordProblem.NOT_THE_SAME to "not the same"
        )) {
            state = state.copy(problem = problem)
            rule.onNodeWithText(text, substring = true).assertExists()
        }
        state = state.copy(problem = null)
        fields[0].performTextReplacement("31415926")
        rule.onNodeWithText("Words are safer", substring = true).assertExists()
        fields[0].performTextReplacement(password)
        rule.onNodeWithText("At least 8 characters", substring = true).assertExists()
    }

    @Test
    fun `after a right answer the field is empty, and that is not taken for typing`() {
        state = BackupLockUiState(lock = BackupLockState.ON)
        showScreen()
        rule.onNodeWithText("Check password").assertIsNotEnabled()
        fields[0].performTextInput(password)
        rule.onNodeWithText("Check password").performScrollTo().assertIsEnabled().performClick()
        assertThat(checked).containsExactly(password)

        rule.waitForIdle()
        val typedBefore = typing
        state = state.copy(wasRight = true)
        rule.waitForIdle()
        assertThat(typing).isEqualTo(typedBefore)
        rule.onNodeWithText("That's the right password.").assertExists()
        rule.onNodeWithText("Check password").assertIsNotEnabled()
    }

    @Test
    fun `nothing that was typed is given to Android to keep`() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent { BackupLockContent(state, actions, onNavigateBack = {}) }
        fields[0].performTextInput(password)
        fields[1].performTextInput(password)
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        assertThat(fields[0].shown).isEmpty()
        assertThat(fields[1].shown).isEmpty()
    }

    @Test
    fun `the password manager can tell a new password from one that is there`() {
        showScreen()
        assertThat(contentTypes()).containsExactly(ContentType.NewPassword, ContentType.NewPassword)
        state = BackupLockUiState(lock = BackupLockState.ON)
        assertThat(contentTypes()).containsExactly(ContentType.Password)
    }

    private fun contentTypes() = fields.fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentType] }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun `while a password is saved or checked something turns`() {
        rule.mainClock.autoAdvance = false
        state = BackupLockUiState(lock = BackupLockState.OFF, isBusy = true)
        question = null
        rule.setContent {
            PersonalWalletTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface { BackupLockContent(state, actions, onNavigateBack = {}) }
                question?.let { UnlockDialog(it, onAnswer = { _, _ -> }, onDismiss = {}) }
            }
        }
        for ((name, change) in listOf<Pair<String, () -> Unit>>(
            "backup_password_saving_light" to { },
            "backup_password_checking_light" to { state = BackupLockUiState(lock = BackupLockState.ON, isBusy = true) },
            "backup_unlock_checking_light" to { question = PasswordQuestion(isChecking = true, canLockNew = true) }
        )) {
            change()
            rule.mainClock.advanceTimeBy(500)
            rule.onAllNodes(isRoot()).onLast().captureRoboImage("src/test/screenshots/$name.png", roborazziOptions = EXACT)
        }
    }

    @Test
    fun `there are no screenshots while a password is asked for, and afterwards as before`() {
        showDialog()
        rule.onNode(isDialog()).assertExists()
        rule.runOnIdle { assertThat(isSecure).isTrue() }
        question = null
        rule.runOnIdle { assertThat(isSecure).isFalse() }

        // With app lock on the whole app is like that, and stays so
        rule.runOnUiThread { activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        question = PasswordQuestion()
        rule.waitForIdle()
        question = null
        rule.runOnIdle { assertThat(isSecure).isTrue() }
    }
}
