package com.youssefsolh.personalwallet.presentation.lockedcopy

import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.autofill.AutofillManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAutofillManager

/** The fields for a password, with a keyboard in front of them. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class LockedCopyScreensTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val password = "my dog eats blue socks"
    private val isSecure get() = rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    private var question by mutableStateOf<PasswordQuestion?>(PasswordQuestion(canLockNew = true))
    private val answers = mutableListOf<Pair<String, Boolean>>()

    private fun showDialog() = rule.setContent {
        question?.let { UnlockDialog(it, onAnswer = { typed, lockNew -> answers += String(typed) to lockNew }, onDismiss = { question = null }) }
    }

    private var state by mutableStateOf(BackupLockUiState(lock = BackupLockState.OFF))
    private val chosen = mutableListOf<Pair<String, String>>()
    private val checked = mutableListOf<String>()
    private var typing = 0
    private var left = 0

    private val actions = BackupLockActions(
        onChoose = { typed, again -> chosen += String(typed) to String(again) },
        onCheck = { checked += String(it) },
        onChoosing = { state = state.copy(isChoosing = it) },
        onTyping = { typing++ }
    )

    private fun showScreen() = rule.setContent { BackupLockContent(state, actions, onNavigateBack = { left++ }) }

    private val fields get() = rule.onAllNodes(hasSetTextAction())
    private val back get() = rule.onNodeWithContentDescription("Back")

    /** What is drawn in the field. */
    private val SemanticsNodeInteraction.shown: String
        get() {
            val layouts = mutableListOf<TextLayoutResult>()
            fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            return layouts.single().layoutInput.text.text
        }

    /** What a screen reader gets. */
    private val SemanticsNodeInteraction.forScreenReader: AccessibilityNodeInfo
        get() = fetchSemanticsNode().let { node ->
            (node.root as ViewRootForTest).view.accessibilityNodeProvider.createAccessibilityNodeInfo(node.id)!!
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

        // The key on a real keyboard
        fields[0].performKeyInput { pressKey(Key.Enter) }
        assertThat(answers).hasSize(3)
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
        assertThat(fields[0].forScreenReader.isPassword).isTrue()
        assertThat(fields[0].forScreenReader.text.toString()).isEqualTo("•".repeat(password.length))
        rule.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        assertThat(fields[0].shown).isEqualTo(password)
        assertThat(fields[1].shown).isEqualTo(password)
        assertThat(fields[0].forScreenReader.isPassword).isFalse()
        assertThat(fields[0].forScreenReader.text.toString()).isEqualTo(password)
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
    fun `on a real keyboard Enter goes on to the second field, and saves there`() {
        showScreen()
        fields[0].requestFocus().performKeyInput { pressKey(Key.Enter) }
        fields[1].assertIsFocused()
        assertThat(chosen).isEmpty()
        fields[1].performKeyInput { pressKey(Key.Enter) }
        assertThat(chosen).hasSize(1)
    }

    @Test
    fun `a password that is typed and not saved is not thrown away without a word`() {
        showScreen()
        back.performClick()
        assertThat(left).isEqualTo(1)

        fields[0].performTextInput(password)
        back.performClick()
        rule.onNodeWithText("Keep editing").performClick()
        assertThat(left).isEqualTo(1)
        back.performClick()
        rule.onNodeWithText("Discard").performClick()
        assertThat(left).isEqualTo(2)
    }

    @Test
    fun `what is being saved goes on when the user leaves, so nothing is asked`() {
        showScreen()
        fields[0].performTextInput(password)
        state = state.copy(isBusy = true)
        back.performClick()
        assertThat(left).isEqualTo(1)
    }

    @Test
    fun `from another password the way back leads to the one there is`() {
        state = BackupLockUiState(lock = BackupLockState.ON)
        showScreen()
        rule.onNodeWithText("Choose a new password").performScrollTo().performClick()
        fields[1].performTextInput(password)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Discard").performClick()
        rule.onNodeWithText("New backups are locked").assertExists()

        rule.onNodeWithText("Choose a new password").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        assertThat(fields[1].shown).isEmpty()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("New backups are locked").assertExists()
        assertThat(left).isEqualTo(0)
    }

    @Test
    fun `turning the phone takes nothing away that was typed, leaving does`() {
        var isOpen by mutableStateOf(true)
        fun show() = rule.activityRule.scenario.onActivity { activity ->
            activity.setContent { if (isOpen) BackupLockContent(state, actions, onNavigateBack = {}) }
        }
        show()
        fields[0].performTextInput(password)
        fields[1].performTextInput("my dog")
        rule.activityRule.scenario.recreate()
        show()
        rule.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        assertThat(fields[0].shown).isEqualTo(password)
        assertThat(fields[1].shown).isEqualTo("my dog")

        isOpen = false
        rule.waitForIdle()
        isOpen = true
        rule.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        assertThat(fields[0].shown).isEmpty()
        assertThat(fields[1].shown).isEmpty()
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
            "backup_password_checking_light" to { state = BackupLockUiState(lock = BackupLockState.ON, isBusy = true, isChecking = true) },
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
        rule.runOnUiThread { rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        question = PasswordQuestion()
        rule.waitForIdle()
        question = null
        rule.runOnIdle { assertThat(isSecure).isTrue() }
    }

    @Test
    @Config(shadows = [NotingPasswordManager::class])
    fun `the password manager is to forget what was typed and is not in use`() {
        val heard = NotingPasswordManager.heard.apply { clear() }
        var isOpen by mutableStateOf(true)
        rule.setContent {
            if (isOpen) BackupLockContent(state, actions, onNavigateBack = { isOpen = false })
            question?.let { UnlockDialog(it, onAnswer = { _, _ -> }, onDismiss = { question = null }) }
        }
        fun leaves(leave: () -> Unit) {
            rule.waitForIdle()
            heard.clear()
            leave()
            rule.waitForIdle()
        }

        fields.onLast().performTextInput("my dog")
        leaves { rule.onNodeWithText("Cancel").performClick() }
        assertThat(heard).containsExactly("cancel", "commit").inOrder()

        state = BackupLockUiState(lock = BackupLockState.ON)
        for (leave in listOf<() -> Unit>(
            { back.performClick() },
            { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        )) {
            isOpen = true
            fields[0].performTextInput("my dog")
            leaves(leave)
            assertThat(isOpen).isFalse()
            assertThat(heard).containsExactly("cancel", "commit").inOrder()
        }

        state = BackupLockUiState(lock = BackupLockState.OFF)
        isOpen = true
        fields[0].performTextInput(password)
        back.performClick()
        leaves { rule.onNodeWithText("Discard").performClick() }
        assertThat(heard).containsExactly("cancel", "commit").inOrder()

        // One that is just being saved may be kept
        isOpen = true
        fields[0].performTextInput(password)
        state = state.copy(isBusy = true)
        leaves { back.performClick() }
        assertThat(heard).containsExactly("commit")
    }
}

/** Notes what the phone's password manager is told. */
@Implements(AutofillManager::class)
class NotingPasswordManager : ShadowAutofillManager() {
    @Implementation
    fun commit() {
        heard += "commit"
    }

    @Implementation
    fun cancel() {
        heard += "cancel"
    }

    companion object {
        val heard = mutableListOf<String>()
    }
}
