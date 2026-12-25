package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.screenshot.HomeSamples
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where a transaction opens: over its list, or beside it when the window has room for both. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w600dp-h900dp-mdpi")
class DetailsBesideTheListTest {

    @get:Rule
    val rule = createComposeRule()

    private val opened = mutableListOf<String>()
    private var hasRoom by mutableStateOf(false)

    private fun showList() = rule.setContent {
        TransactionsContent(
            HomeSamples.transactionsTab, SearchActions(), TransactionActions(), onAdd = {}, onNavigateBack = null,
            onOpenDetails = { id: String -> opened += id }.takeIf { hasRoom }
        )
    }

    private fun tapOnTheBusPass() {
        rule.onNode(hasContentDescription("Bus pass", substring = true)).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `what is open over the list moves beside it when the phone is unfolded`() {
        showList()
        tapOnTheBusPass()
        rule.onNodeWithText("Repeat").assertIsDisplayed()
        assertThat(opened).isEmpty()

        hasRoom = true
        rule.waitForIdle()
        assertThat(opened).hasSize(1)
        rule.onNodeWithText("Repeat").assertDoesNotExist()
    }

    @Test
    fun `with room beside the list nothing opens over it`() {
        hasRoom = true
        showList()
        tapOnTheBusPass()
        assertThat(opened).hasSize(1)
        rule.onNodeWithText("Repeat").assertDoesNotExist()
    }
}
