package com.youssefsolh.personalwallet.presentation.lockedcopy

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.youssefsolh.personalwallet.presentation.ui.common.FormDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.rebuildScreen
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import com.youssefsolh.personalwallet.waitFor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Temporary: where the parts of the dialog are while the keyboard is open. */
@RunWith(AndroidJUnit4::class)
class SidewaysTrialTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun report(text: String) =
        instrumentation.sendStatus(0, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n$text\n") })

    private fun look(name: String) {
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        SystemClock.sleep(1_500)
        val lines = automation.windows.flatMap { window ->
            val bounds = Rect().also(window::getBoundsInScreen)
            listOf("  window type ${window.type} ${window.title}: $bounds") + if (window.type == 1) parts(window.root) else emptyList()
        }
        report("SIDEWAYS $name\n" + lines.joinToString("\n"))
    }

    private fun parts(node: AccessibilityNodeInfo?): List<String> {
        if (node == null) return emptyList()
        val bounds = Rect().also(node::getBoundsInScreen)
        val name = node.text ?: node.contentDescription
        val own = if (name != null || node.className == "android.widget.EditText") {
            listOf("    ${node.className} '$name' $bounds visible ${node.isVisibleToUser} focused ${node.isFocused}")
        } else {
            emptyList()
        }
        return own + (0 until node.childCount).flatMap { parts(node.getChild(it)) }
    }

    private fun show(content: @Composable () -> Unit) {
        rule.activityRule.scenario.onActivity { it.setContent { PersonalWalletTheme { content() } } }
        rule.waitFor(hasSetTextAction(), 60_000)
        SystemClock.sleep(3_000)
    }

    @Test
    fun look() {
        val dialog = @Composable { UnlockDialog(PasswordQuestion(canLockNew = true), onAnswer = { _, _ -> }, onDismiss = {}) }
        show(dialog)
        look("upright")
        val activity = rule.activity
        rebuildScreen(60_000) { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        show(dialog)
        look("sideways")
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("my dog")
        look("sideways, typed")
        show {
            FormDialog(title = "Another dialog of the app", hasChanges = false, isBusy = false, onSave = {}, onClose = {}) {
                FormTextField(value = "", onValueChange = {}, label = "Name")
            }
        }
        rule.onNode(hasSetTextAction()).performClick()
        SystemClock.sleep(3_000)
        look("another dialog of the app")
    }
}
