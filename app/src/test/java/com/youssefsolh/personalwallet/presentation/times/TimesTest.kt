package com.youssefsolh.personalwallet.presentation.times

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListContent
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import com.youssefsolh.personalwallet.screenshot.TimesSamples
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** What the list and the form say about a number of times. */
@RunWith(RobolectricTestRunner::class)
class TimesTest {

    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    @get:Rule
    val shownAmounts = ShownAmounts()

    private fun showList() = rule.setContent {
        RecurringListContent(state = TimesSamples.list, actions = RecurringListActions(), onNavigateBack = {})
    }

    private fun assertInList(text: String) {
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
    }

    private fun showField(state: EditRecurringUiState, onChange: (String) -> Unit = {}) = rule.setContent { TimesField(state, onChange) }

    @Test
    fun `the list says how many are done and what is still to come`() {
        showList()
        assertInList("23 of 24 done · $25.00 left to pay")
        assertInList("3 of 12 done · $900.00 left to pay")
        assertInList("0 of 6 done · $2,400.00 still to come")
        assertInList("4 of 10 done · $900.00 still to come")
    }

    @Test
    fun `hidden amounts stay hidden there`() {
        areAmountsHidden = true
        showList()
        assertInList("3 of 12 done · ••• left to pay")
    }

    @Test
    fun `the form adds up what is typed`() {
        // It can be seen in the form anyway
        areAmountsHidden = true
        showField(TimesSamples.new)
        rule.onNodeWithText("$1,200.00 in all").assertExists()
    }

    @Test
    fun `while editing it says how many are over`() {
        showField(TimesSamples.edit)
        rule.onNodeWithText("Done so far: 3. Still to come: $900.00.").assertExists()
    }

    @Test
    fun `next to a last day it says how many times that is`() {
        showField(TimesSamples.untilDay)
        rule.onNodeWithText("That is 7 times.").assertExists()
    }

    @Test
    fun `only whole numbers can be typed`() {
        var typed = ""
        showField(TimesSamples.new.copy(times = "")) { typed = it }
        rule.onNode(hasSetTextAction()).performTextInput("36")
        assertThat(typed).isEqualTo("36")
    }
}
