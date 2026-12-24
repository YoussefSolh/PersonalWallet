package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.activity.ComponentDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/** What leads out of a small form in a dialog. */
@RunWith(RobolectricTestRunner::class)
class FormDialogTest {

    @get:Rule
    val rule = createComposeRule()

    private var hasChanges by mutableStateOf(false)
    private var isBusy by mutableStateOf(false)
    private var closed = 0

    /** Without a text field: with one in a dialog the rule never comes to rest on Robolectric. */
    private fun show() = rule.setContent {
        FormDialog(title = "Name", hasChanges = hasChanges, isBusy = isBusy, onSave = {}, onClose = { closed++ }) { Text("Fields") }
    }

    private fun goBack() {
        rule.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun `Back leaves a form with nothing on it that would be lost`() {
        show()
        goBack()
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun `Back asks first when something would be lost, and the form is there again if the user stays`() {
        hasChanges = true
        show()
        goBack()
        rule.onNodeWithText("Fields").assertDoesNotExist()
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithText("Fields").assertIsDisplayed()
        assertThat(closed).isEqualTo(0)

        goBack()
        rule.onNodeWithText("Discard").performClick()
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun `Cancel is clear enough without a question`() {
        hasChanges = true
        show()
        rule.onNodeWithText("Cancel").performClick()
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun `nothing leads out while it is being saved`() {
        isBusy = true
        show()
        goBack()
        rule.onNodeWithText("Cancel").performClick()
        assertThat(closed).isEqualTo(0)
    }
}
