package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SnackbarMessageTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `a message with undo comes back after a rotation, and undo still works`() {
        var message by mutableStateOf<UiText?>(UiText.Plain("Deleted"))
        var undone = 0
        val screen = StateRestorationTester(rule)
        screen.setContent {
            val host = remember { SnackbarHostState() }
            SnackbarMessageEffect(message, host, onConsumed = { message = null }, actionLabel = "Undo", onAction = { undone++ })
            SnackbarHost(host)
        }
        rule.onNodeWithText("Deleted").assertIsDisplayed()

        screen.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Deleted").assertIsDisplayed()
        assertThat(message).isNotNull()

        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertThat(undone).isEqualTo(1)
        assertThat(message).isNull()
    }
}
