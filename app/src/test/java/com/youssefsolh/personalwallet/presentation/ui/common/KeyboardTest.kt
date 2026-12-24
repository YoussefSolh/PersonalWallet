package com.youssefsolh.personalwallet.presentation.ui.common

import android.app.Activity
import android.os.Looper
import android.view.InputEvent
import android.view.KeyEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.home.WholeBottomSheet
import com.youssefsolh.personalwallet.presentation.navigation.EscapeGoesBack
import com.youssefsolh.personalwallet.presentation.navigation.HomeRoute
import com.youssefsolh.personalwallet.presentation.navigation.SettingsRoute
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import java.math.BigDecimal

/** What the keys of a real keyboard do, on a tablet or on a computer that runs Android apps. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class KeyboardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /**
     * Presses Esc the way Android does it: for the [window] as a whole, which asks everybody in it. An
     * activity or a dialog that is handed the key directly leaves out a part of that.
     */
    private fun pressEscape(window: Window = rule.activity.window) {
        val root = window.decorView.parent
        val main = shadowOf(Looper.getMainLooper())
        // Only a window that has the focus gets keys, and Robolectric gives it to that of the activity alone
        root.javaClass.getMethod("windowFocusChanged", Boolean::class.java).invoke(root, true)
        main.idle()
        val dispatch = root.javaClass.getMethod("dispatchInputEvent", InputEvent::class.java)
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            dispatch.invoke(root, KeyEvent(action, KeyEvent.KEYCODE_ESCAPE))
            main.idle()
        }
        rule.waitForIdle()
    }

    @Test
    fun `Esc goes back, and does not close the app`() {
        lateinit var navigation: NavHostController
        rule.setContent {
            navigation = rememberNavController()
            NavHost(navigation, startDestination = HomeRoute) {
                composable<HomeRoute> { Text("Home") }
                composable<SettingsRoute> { Text("Settings") }
            }
            EscapeGoesBack()
        }
        val back = rule.activity.onBackPressedDispatcher
        rule.runOnIdle {
            assertThat(back.hasEnabledCallbacks()).isFalse()
            navigation.navigate(SettingsRoute)
        }
        rule.onNodeWithText("Settings").assertIsDisplayed()
        assertThat(back.hasEnabledCallbacks()).isTrue()
        pressEscape()
        rule.onNodeWithText("Home").assertIsDisplayed()
        rule.onNodeWithText("Settings").assertDoesNotExist()

        pressEscape()
        rule.onNodeWithText("Home").assertIsDisplayed()
        assertThat((rule.activity as Activity).isFinishing).isFalse()
    }

    @Test
    fun `Esc closes a sheet`() {
        var isOpen by mutableStateOf(true)
        rule.setContent { if (isOpen) WholeBottomSheet(onDismiss = { isOpen = false }) { Text("Filters") } }
        rule.onNodeWithText("Filters").assertIsDisplayed()
        pressEscape(ShadowDialog.getLatestDialog().window!!)
        assertThat(isOpen).isFalse()
    }

    @Test
    fun `a menu opens with Enter, but not with the one that led to it`() {
        val bank = Wallet(id = "w", name = "Bank", balance = BigDecimal.TEN)
        rule.setContent {
            Column {
                FormTextField(value = "", onValueChange = {}, label = "Name")
                WalletDropdown(label = "From", selected = null, wallets = listOf(bank), onSelected = {})
            }
        }
        rule.onNode(hasText("Name") and hasSetTextAction()).performClick().performKeyInput { pressKey(Key.Enter) }
        val menu = rule.onNode(hasText("From") and hasClickAction())
        menu.assertIsFocused()
        rule.onNodeWithText("Bank").assertDoesNotExist()
        menu.performKeyInput { pressKey(Key.Enter) }
        rule.onNodeWithText("Bank").assertIsDisplayed()
    }
}
