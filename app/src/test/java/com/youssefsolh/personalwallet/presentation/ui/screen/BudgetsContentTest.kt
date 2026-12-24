package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the screen says when it has no budget to show. */
@RunWith(RobolectricTestRunner::class)
class BudgetsContentTest {

    @get:Rule
    val rule = createComposeRule()

    private fun show(withoutRate: List<String>) = rule.setContent {
        BudgetsContent(
            state = BudgetsUiState(overview = GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), emptyList(), withoutRate)),
            actions = BudgetsActions(),
            onNavigateBack = {}
        )
    }

    @Test
    fun `without any budget it says how to begin`() {
        show(withoutRate = emptyList())
        rule.onNodeWithText("No budgets yet").assertIsDisplayed()
    }

    @Test
    fun `when all of them are left out it says why`() {
        show(withoutRate = listOf("LBP"))
        rule.onNodeWithText("No budgets yet").assertDoesNotExist()
        rule.onNodeWithText("Left out, because there is no exchange rate: LBP").assertIsDisplayed()
    }
}
