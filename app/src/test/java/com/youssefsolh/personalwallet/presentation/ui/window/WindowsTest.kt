package com.youssefsolh.personalwallet.presentation.ui.window

import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.presentation.home.WholeBottomSheet
import com.youssefsolh.personalwallet.testutil.tapInItsWindow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Dialogs, sheets and menus are windows of their own, and each says for itself which taps count in it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class WindowsTest {

    @get:Rule
    val rule = createComposeRule()

    private var taps = 0

    @Composable
    private fun Delete() = TextButton(onClick = { taps++ }) { Text("Delete") }

    private val windows: Map<String, @Composable () -> Unit> = mapOf(
        "AlertDialog" to { AlertDialog(onDismissRequest = {}, confirmButton = { Delete() }) },
        "DatePickerDialog" to { DatePickerDialog(onDismissRequest = {}, confirmButton = { Delete() }) { Text("March") } },
        "Dialog" to { Dialog(onDismissRequest = {}) { Delete() } },
        "ModalBottomSheet" to { WholeBottomSheet(onDismiss = {}) { Delete() } },
        "DropdownMenu" to { Box { DropdownMenu(expanded = true, onDismissRequest = {}) { Delete() } } },
        "FieldMenu" to {
            ExposedDropdownMenuBox(expanded = true, onExpandedChange = {}) {
                Text("Wallet", Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable))
                FieldMenu(expanded = true, onDismissRequest = {}) { Delete() }
            }
        }
    )

    @Test
    fun `a tap that went through another app's window counts in none of them`() {
        var open by mutableStateOf("")
        rule.setContent { Box(Modifier.fillMaxSize()) { key(open) { windows[open]?.invoke() } } }
        val delete = hasText("Delete") and hasClickAction()

        for (name in windows.keys) {
            open = name
            taps = 0
            rule.waitUntilExactlyOneExists(delete, TIMEOUT_MS)
            rule.waitForIdle()
            fun tap(flags: Int): Int {
                val node = rule.onNode(delete).fetchSemanticsNode()
                rule.runOnUiThread { node.tapInItsWindow(flags) }
                rule.waitForIdle()
                return taps
            }
            assertWithMessage(name).that(tap(MotionEvent.FLAG_WINDOW_IS_OBSCURED)).isEqualTo(0)
            assertWithMessage(name).that(tap(flags = 0)).isEqualTo(1)
            // Something lies next to the finger only
            assertWithMessage(name).that(tap(MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED)).isEqualTo(2)
        }
    }

    /** What opens a window, from the libraries of the app or from Android itself. Their settings may be used everywhere. */
    private val opensWindow = Regex(
        """\bandroidx?\.[\w.]+\.(\w*Dialog|\w*DropdownMenu|\w*BottomSheet|\w*DialogFragment|\w*Popup|Popup(Window|Menu)|\w*TooltipBox)\b(?!\.)"""
    )
    private val everythingOf = Regex("""import androidx\.compose\.(material3|ui\.window)\.\*""")

    @Test
    fun `no window of the app is from anywhere else`() {
        assertThat(opensWindow.containsMatchIn("import androidx.compose.material3.AlertDialog")).isTrue()
        assertThat(opensWindow.containsMatchIn("    androidx.compose.ui.window.Popup(onDismissRequest = {}) {")).isTrue()
        assertThat(opensWindow.containsMatchIn("import androidx.compose.ui.window.DialogProperties")).isFalse()

        val others = File("src/main/java").walk().filter { it.extension == "kt" && it.parentFile!!.path.endsWith("ui/window").not() }
            .flatMap { file -> file.readLines().filter { opensWindow.containsMatchIn(it) || everythingOf.containsMatchIn(it) }.map { "${file.name}: $it" } }
        assertWithMessage("Use those of presentation/ui/window").that(others.toList()).isEmpty()
    }

    @Test
    fun `each activity that shows something looks after its own window`() {
        val activities = File("src/main/java").walk().filter { it.extension == "kt" }.filter { "setContent {" in it.readText() }.toList()
        assertThat(activities.map { it.name }).containsAtLeast("MainActivity.kt", "CrashReportActivity.kt")
        for (file in activities) {
            for (call in listOf("coveredNotice.onCreate()", "coveredNotice.onTouch(event)")) {
                assertWithMessage(file.name).that(file.readText()).contains(call)
            }
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
