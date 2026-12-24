package com.youssefsolh.personalwallet.presentation.compare

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.screenshot.CompareSamples
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** What each part of the page does, and what a screen reader says for it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1000dp-xhdpi")
class CompareContentTest {

    @get:Rule(order = 0)
    val time = FixedTime(locale = Locale.US)

    @get:Rule(order = 1)
    val shownAmounts = ShownAmounts()

    @get:Rule(order = 2)
    val rule = createComposeRule()

    private val done = mutableListOf<Any>()

    private fun show(state: CompareUiState) = rule.setContent {
        CompareContent(
            state = state,
            actions = CompareActions(
                onTick = { id, isFound -> done += id to isFound },
                onTickAll = { done += "all" },
                onEarlierShown = { done += "earlier" to it },
                onAddMissing = { type, amount -> done += type to amount },
                onAdjust = { done += "adjust" },
                onAmountsHidden = { done += "hidden" to it }
            ),
            transactionActions = TransactionActions(),
            onNavigateBack = {}
        )
    }

    private fun inList(matcher: SemanticsMatcher) = rule.onNode(hasScrollToNodeAction()).performScrollToNode(matcher).let { rule.onNode(matcher) }

    @Test
    fun `the box ticks an entry, its line opens it`() {
        show(CompareSamples.difference)

        inList(isToggleable() and hasContentDescription("Found there: Weekly shop, -$84.30")).assertIsOff().performClick()
        inList(isToggleable() and hasContentDescription("Found there: Bus pass, -$45.00")).assertIsOn().performClick()
        assertThat(done).containsExactly("shop" to true, "bus" to false).inOrder()

        inList(hasContentDescription("Weekly shop, Expense $84.30, Groceries, with a photo")).performClick()
        rule.onNodeWithText("Edit").assertExists()
    }

    @Test
    fun `what is left is said, with the entry that may explain it`() {
        show(CompareSamples.difference)

        rule.onNodeWithText("$84.30 less than what you marked").assertExists()
        rule.onNodeWithText("“Weekly shop” of Mar 15, 2026 is exactly this amount and is not marked.").assertExists()
        rule.onNodeWithText("Mark it").performScrollTo().performClick()
        rule.onNodeWithText("Add what is missing").performScrollTo().performClick()
        rule.onNodeWithText("Adjust balance").performScrollTo().performClick()

        assertThat(done).containsExactly("shop" to true, TransactionType.EXPENSE to "84.30", "adjust").inOrder()
    }

    @Test
    fun `more at the bank is an income that is missing here`() {
        show(CompareSamples.missing.copy(bank = "3000"))

        rule.onNodeWithText("Add what is missing").performScrollTo().performClick()

        val (type, amount) = done.single() as Pair<*, *>
        assertThat(type).isEqualTo(TransactionType.INCOME)
        assertThat(amount.toString().toBigDecimal()).isEqualTo(3000.toBigDecimal() - CompareSamples.missing.ticked!!.amount)
    }

    @Test
    fun `it matches although the bank does not know everything yet`() {
        show(CompareSamples.match)

        rule.onNodeWithText("It matches").assertExists()
        rule.onNodeWithText("1 transaction is not marked").assertExists()
        rule.onNodeWithText("Add what is missing").assertDoesNotExist()
    }

    @Test
    fun `equal balances only need the ticks`() {
        show(CompareSamples.same)

        rule.onNodeWithText("Both balances are the same. Mark all transactions to finish.").assertExists()
        rule.onAllNodes(hasText("Mark all")).fetchSemanticsNodes().let { assertThat(it).hasSize(2) }
    }

    @Test
    fun `before the first tick it says what to do`() {
        show(CompareSamples.start.copy(bank = "1"))

        rule.onNodeWithText("Mark the transactions you find there. Then you see what is missing.").assertExists()
        rule.onNodeWithText("Add what is missing").assertDoesNotExist()
    }

    @Test
    fun `what was compared before can be shown again`() {
        show(CompareSamples.nothingOpen)

        rule.onNodeWithText("Everything here is compared.").assertExists()
        rule.onNodeWithText("Mark all").assertDoesNotExist()
        rule.onNodeWithText("Transactions").assertDoesNotExist()
        inList(hasText("Show what was compared before")).performClick()

        assertThat(done).containsExactly("earlier" to true)
    }

    @Test
    fun `who has hidden the amounts can show them here`() {
        areAmountsHidden = true
        show(CompareSamples.difference)

        rule.onNodeWithText("••• less than what you marked").assertExists()
        // What is typed stays
        rule.onNodeWithText("2,388.00", substring = true).assertExists()
        rule.onNodeWithContentDescription("Show amounts").performClick()

        assertThat(done).containsExactly("hidden" to false)
    }
}
