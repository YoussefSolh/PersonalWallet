package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtsUiState
import com.youssefsolh.personalwallet.screenshot.SampleData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Debts with people and transfers between the user's own wallets are two different things. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1600dp")
class DebtListContentTest {

    @get:Rule
    val rule = createComposeRule()

    private fun show(ownWallets: DebtUiState, people: PersonDebtsUiState) = rule.setContent {
        DebtListContent(
            state = ownWallets, people = people, actions = DebtListActions(), onNavigateBack = {}, onAddDebt = {}, onOpenDebt = {}
        )
    }

    private fun topOf(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().top

    @Test
    fun `the totals stand with the debts they are made of`() {
        show(SampleData.debts, SampleData.personDebts)

        assertThat(topOf("With people")).isLessThan(topOf("Owed to you"))
        assertThat(topOf("Owed to you")).isLessThan(topOf("Sam"))
        assertThat(topOf("Omar")).isLessThan(topOf("Between your own wallets"))
        assertThat(topOf("Between your own wallets")).isLessThan(topOf("Lent to Sam"))
    }

    @Test
    fun `without debts with people there is no total of nothing`() {
        show(SampleData.debts, PersonDebtsUiState(isLoading = false))

        rule.onNodeWithText("With people").assertDoesNotExist()
        rule.onNodeWithText("Owed to you").assertDoesNotExist()
        rule.onNodeWithText("Between your own wallets").assertIsDisplayed()
    }
}
