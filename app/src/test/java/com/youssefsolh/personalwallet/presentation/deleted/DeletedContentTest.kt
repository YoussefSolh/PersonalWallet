package com.youssefsolh.personalwallet.presentation.deleted

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.screenshot.DeletedSamples
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** What each part of the page does, and what a screen reader says for it. */
@RunWith(RobolectricTestRunner::class)
class DeletedContentTest {

    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val done = mutableListOf<Any>()

    private fun show(state: DeletedUiState) = rule.setContent {
        DeletedContent(
            state = state,
            actions = DeletedActions(
                onToggled = { done += it },
                onAllToggled = { done += "all" },
                onPutBack = { done += "back" },
                onDeleteForGood = { done += it }
            ),
            onNavigateBack = {}
        )
    }

    private fun inList(matcher: SemanticsMatcher) =
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(matcher).let { rule.onNode(matcher) }

    @Test
    fun `each line is a check box that says all about it, below the days that are left`() {
        show(DeletedSamples.chosen)

        inList(hasText("Kept for 30 more days") and isHeading()).assertExists()
        inList(hasContentDescription("Weekly shop, Expense $84.30, Groceries, Everyday account, Today, with a photo")).assertIsOn().performClick()
        inList(hasContentDescription("Transfer, Transfer $500.00, Everyday account → Savings, with a fee of $1.50, Thu, Mar 12")).assertIsOn()
        inList(hasText("Kept for 1 more day") and isHeading()).assertExists()
        inList(hasContentDescription("Concert", substring = true)).assertIsOff().performClick()

        assertThat(done).containsExactly("shop", "concert").inOrder()
    }

    @Test
    fun `putting back needs no question, deleting for good does`() {
        show(DeletedSamples.chosen)
        rule.onNodeWithText("2 transactions chosen").assertExists()
        rule.onNodeWithText("Put back").performClick()
        assertThat(done).containsExactly("back")

        rule.onNode(hasText("Delete for good")).performClick()
        rule.onNodeWithText("2 transactions are deleted with their photos. This can't be undone.").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        assertThat(done).containsExactly("back")

        rule.onNode(hasText("Delete for good")).performClick()
        rule.onAllNodes(hasText("Delete for good"))[1].performClick()
        assertThat(done).containsExactly("back", DeletedForGood.CHOSEN).inOrder()
    }

    @Test
    fun `those that can't be put back are explained, and can only be deleted`() {
        show(DeletedSamples.page)
        rule.onNodeWithText("Put back").assertDoesNotExist()
        inList(hasText("3 transactions can't be put back, because their wallet was deleted or they belong to a debt.")).assertExists()

        inList(hasText("Delete for good")).performClick()
        rule.onNodeWithText("3 transactions are deleted with their photos. This can't be undone.").assertExists()
        rule.onAllNodes(hasText("Delete for good"))[1].performClick()
        assertThat(done).containsExactly(DeletedForGood.LOST)
    }

    @Test
    fun `all can be chosen at once`() {
        show(DeletedSamples.page)
        inList(hasText("Choose all")).performClick()
        assertThat(done).containsExactly("all")
    }

    @Test
    fun `an empty page says what it is for`() {
        show(DeletedUiState(isLoading = false))
        rule.onNodeWithText("Nothing here").assertExists()
        rule.onNodeWithText("Transactions you delete stay here for 30 days, with their photos. After that they are gone for good.").assertExists()
        rule.onNodeWithText("Choose all").assertDoesNotExist()
    }
}
