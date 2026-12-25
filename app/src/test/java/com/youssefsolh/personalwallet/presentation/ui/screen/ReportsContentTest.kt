package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.screenshot.HomeSamples
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** From a number in the report to the transactions it is made of. */
@RunWith(RobolectricTestRunner::class)
class ReportsContentTest {

    @get:Rule
    val rule = createComposeRule()

    private var state by mutableStateOf(HomeSamples.reports.copy(openCategories = emptySet()))
    private val opened = mutableListOf<TransactionListRoute>()
    private val previousLocale = Locale.getDefault()

    @Before
    fun show() {
        Locale.setDefault(Locale.US)
        rule.setContent {
            ReportsContent(
                state = state,
                actions = ReportsActions(
                    onCategoryToggled = { state = state.copy(openCategories = state.openCategories + it) },
                    onOpenTransactions = { opened += it }
                )
            )
        }
    }

    @After
    fun restoreLocale() = Locale.setDefault(previousLocale)

    private fun row(text: String) = rule.onNode(hasText(text) and hasClickAction()).performScrollTo()

    private fun transactions(category: String?, alone: Boolean = false, type: String = "EXPENSE") = TransactionListRoute(
        type = type, categoryId = category, withoutSubcategories = alone, start = state.startDate, end = state.endDate
    )

    @Test
    fun `a main category opens up, and each of its parts leads to its transactions`() {
        rule.onNodeWithText("Groceries").assertDoesNotExist()

        row("Food & dining").assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)).performClick()
        assertThat(opened).isEmpty()
        row("Food & dining").assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))

        row("Groceries").performClick()
        row("Without a subcategory").performClick()
        row("Show transactions").performClick()
        assertThat(opened).containsExactly(
            transactions("expense_groceries"),
            transactions("expense_food", alone = true),
            transactions("expense_food")
        ).inOrder()
    }

    @Test
    fun `a category without subcategories and the totals lead there at once`() {
        row("Transportation").performClick()
        row("Income").performClick()
        row("Expenses").performClick()

        assertThat(opened).containsExactly(
            transactions("expense_transport"),
            transactions(null, type = "INCOME"),
            transactions(null)
        ).inOrder()
    }

    @Test
    fun `income has its categories too, and they are left out when nothing came in`() {
        rule.onNodeWithText("Income by category").assertExists()
        row("Salary").performClick()
        assertThat(opened).containsExactly(transactions("income_salary", type = "INCOME"))

        state = state.copy(report = state.report?.copy(incomeCategories = emptyList()))
        rule.waitForIdle()
        rule.onNodeWithText("Income by category").assertDoesNotExist()
        rule.onNodeWithText("Spending by category").assertExists()
    }
}
