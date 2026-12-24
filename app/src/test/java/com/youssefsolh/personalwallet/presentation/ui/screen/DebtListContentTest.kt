package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtsUiState
import com.youssefsolh.personalwallet.screenshot.PeopleSamples
import com.youssefsolh.personalwallet.screenshot.SampleData
import com.youssefsolh.personalwallet.testutil.LocaleRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Debts with people and transfers between the user's own wallets are two different things. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1800dp")
class DebtListContentTest {

    @get:Rule
    val locale = LocaleRule()

    @get:Rule
    val rule = createComposeRule()

    private val opened = mutableListOf<String>()

    private fun show(ownWallets: DebtUiState, people: PersonDebtsUiState) = rule.setContent {
        DebtListContent(
            state = ownWallets,
            people = people,
            actions = DebtListActions(),
            onNavigateBack = {},
            onAddDebt = {},
            onOpenPerson = { opened += it }
        )
    }

    private fun topOf(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().top

    @Test
    fun `the totals stand with the debts they are made of`() {
        show(SampleData.debts, PeopleSamples.list)

        assertThat(topOf("With people")).isLessThan(topOf("Owed to you"))
        assertThat(topOf("Owed to you")).isLessThan(topOf("Show 2 people with nothing open"))
        assertThat(topOf("Show 2 people with nothing open")).isLessThan(topOf("Between your own wallets"))
        assertThat(topOf("Between your own wallets")).isLessThan(topOf("Lent to Sam"))
    }

    @Test
    fun `without debts with people there is no total of nothing`() {
        show(SampleData.debts, PersonDebtsUiState(isLoading = false))

        rule.onNodeWithText("With people").assertDoesNotExist()
        rule.onNodeWithText("Owed to you").assertDoesNotExist()
        rule.onNodeWithText("Between your own wallets").assertIsDisplayed()
    }

    @Test
    fun `several debts with one person are one line with the difference`() {
        show(DebtUiState(isLoading = false), PeopleSamples.list)

        // Owed to the user: 75.00, 15.50 and 110.00. The user owes 24.00
        rule.onNodeWithContentDescription("Sam, Owes you, $176.50, Overdue since Mar 13, 2026, 4 open debts").performClick()
        assertThat(opened).containsExactly("Sam")
    }

    @Test
    fun `a single debt says what it was for`() {
        show(DebtUiState(isLoading = false), PeopleSamples.list)
        rule.onNodeWithContentDescription("Omar, Owes you, $15.50, Lunch").assertIsDisplayed()
        rule.onNodeWithContentDescription("Maya, You owe, $300.00, Due on Apr 4, 2026").assertIsDisplayed()
    }

    @Test
    fun `a sum says what is not in it, and when both sides are the same`() {
        show(DebtUiState(isLoading = false), PeopleSamples.list)
        rule.onNodeWithContentDescription("Noor, Owes you, $54.35, 2 open debts, without PTS").assertIsDisplayed()
        rule.onNodeWithContentDescription("Kim, Even, $0.00, 2 open debts").assertIsDisplayed()
    }

    @Test
    fun `people with nothing open come when they are asked for`() {
        show(DebtUiState(isLoading = false), PeopleSamples.list)
        rule.onNodeWithContentDescription("Lena, Settled, $40.00").assertDoesNotExist()

        rule.onNodeWithText("Show 2 people with nothing open").performClick()
        rule.onNodeWithContentDescription("Lena, Settled, $40.00").performClick()
        assertThat(opened).containsExactly("Lena")
        rule.onNodeWithText("Hide people with nothing open").performClick()
        rule.onNodeWithContentDescription("Lena, Settled, $40.00").assertDoesNotExist()
    }
}
