package com.youssefsolh.personalwallet.presentation.ui.common

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The question before something that was entered is thrown away. */
@RunWith(RobolectricTestRunner::class)
class LeavingFormsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var hasChanges by mutableStateOf(false)
    private var isSaved by mutableStateOf(false)
    private var left = 0
    private lateinit var view: View

    private fun open(restoration: StateRestorationTester? = null) {
        val form = @androidx.compose.runtime.Composable {
            view = LocalView.current
            GoOnWhenSaved(isSaved) { left++ }
            val leave = askBeforeLeaving(hasChanges) { left++ }
            TextButton(onClick = leave) { Text("Arrow") }
        }
        if (restoration != null) restoration.setContent(form) else rule.setContent(form)
        rule.waitForIdle()
    }

    private fun text(@StringRes id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private val question get() = text(R.string.discard_title)

    private val back get() = rule.activity.onBackPressedDispatcher
    private fun goBack() {
        rule.runOnUiThread { back.onBackPressed() }
        rule.waitForIdle()
    }

    /** Then the gesture belongs to the navigation, which shows what is behind the form while the finger moves. */
    @Test
    fun `without a change nothing is asked, and Back is left alone`() {
        open()
        assertThat(back.hasEnabledCallbacks()).isFalse()
        rule.onNodeWithText("Arrow").performClick()
        question.assertDoesNotExist()
        assertThat(left).isEqualTo(1)
    }

    @Test
    fun `with a change Back and the arrow ask first`() {
        hasChanges = true
        open()
        goBack()
        question.assertIsDisplayed()
        assertThat(left).isEqualTo(0)
        text(R.string.discard_keep).performClick()
        question.assertDoesNotExist()
        assertThat(left).isEqualTo(0)

        rule.onNodeWithText("Arrow").performClick()
        question.assertIsDisplayed()
        text(R.string.discard_confirm).performClick()
        rule.waitForIdle()
        assertThat(left).isEqualTo(1)

        // While the form fades out nobody is asked again
        question.assertDoesNotExist()
        assertThat(back.hasEnabledCallbacks()).isFalse()
    }

    /** Back from the form of a new currency leads to the list of all, and from there to the next form. */
    @Test
    fun `a screen that goes on with something else asks about that as well`() {
        hasChanges = true
        open()
        goBack()
        text(R.string.discard_confirm).performClick()
        rule.waitForIdle()
        assertThat(left).isEqualTo(1)
        hasChanges = false
        rule.waitForIdle()

        hasChanges = true
        rule.waitForIdle()
        question.assertDoesNotExist()
        goBack()
        question.assertIsDisplayed()
        assertThat(left).isEqualTo(1)
    }

    @Test
    fun `whoever takes back the change is not asked any more`() {
        hasChanges = true
        open()
        hasChanges = false
        rule.waitForIdle()
        assertThat(back.hasEnabledCallbacks()).isFalse()
    }

    @Test
    fun `the question is still there after the phone was turned`() {
        hasChanges = true
        val screen = StateRestorationTester(rule)
        open(screen)
        goBack()
        screen.emulateSavedInstanceStateRestore()
        question.assertIsDisplayed()
    }

    @Test
    fun `while a form is being saved Back and the arrow wait`() {
        var isSaving by mutableStateOf(true)
        rule.setContent {
            FormPage(
                title = "Form",
                onNavigateBack = { left++ },
                button = FormButton("Add it", onClick = {}, isBusy = isSaving),
                messages = remember { SnackbarHostState() }
            ) { }
        }
        val arrow = rule.onNodeWithContentDescription(rule.activity.getString(R.string.action_back))
        goBack()
        arrow.performClick()
        assertThat(left).isEqualTo(0)
        assertThat(rule.activity.isFinishing).isFalse()

        // It could not be saved
        isSaving = false
        arrow.performClick()
        assertThat(left).isEqualTo(1)
    }

    @Test
    fun `a form closes once it is saved, with a tick to feel`() {
        open()
        assertThat(left).isEqualTo(0)
        isSaved = true
        rule.waitForIdle()
        assertThat(left).isEqualTo(1)
        assertThat(shadowOf(view).lastHapticFeedbackPerformed()).isEqualTo(HapticFeedbackConstants.CONFIRM)
    }

    @Test
    fun `a list gives the tick when something is gone from it, not when it is loaded`() {
        var count by mutableStateOf<Int?>(null)
        rule.setContent {
            view = LocalView.current
            TickWhenChanged(count)
        }
        fun tick() = shadowOf(view).lastHapticFeedbackPerformed()
        count = 3
        rule.waitForIdle()
        assertThat(tick()).isEqualTo(-1)
        count = 2
        rule.waitForIdle()
        assertThat(tick()).isEqualTo(HapticFeedbackConstants.CONFIRM)
    }
}
