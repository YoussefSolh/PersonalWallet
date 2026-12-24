package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** The list of budgets. The form for one of them has its own view model. */
@OptIn(ExperimentalCoroutinesApi::class)
class BudgetsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val getStatus: GetBudgetStatusUseCase = mockk()
    private val chores = ChoreSignal()
    private val viewModel by lazy { BudgetsViewModel(getStatus, chores) }
    private val state get() = viewModel.uiState.value

    private fun status(category: String, spent: String, start: Long, end: Long) = BudgetStatus(
        budget = Budget(id = category, categoryId = category, amount = BigDecimal("100"), currency = "USD"),
        category = null,
        limit = BigDecimal("100"),
        spent = BigDecimal(spent),
        start = start,
        end = end
    )

    private fun answer(vararg budgets: BudgetStatus) =
        coEvery { getStatus(any()) } returns Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), budgets.toList()))

    @Test
    fun `budgets are grouped by their period, the longest first, with the one for everything on top`() =
        runTest(testDispatcher) {
            answer(
                status("cinema", "90", start = 200, end = 299),
                status("food", "80", start = 0, end = 999),
                status(Budget.ALL_SPENDING, "50", start = 0, end = 999),
                status("fuel", "20", start = 0, end = 999)
            )
            viewModel.refresh()
            advanceUntilIdle()

            assertThat(state.groups.map { group -> group.budgets.map { it.budget.categoryId } }).containsExactly(
                listOf(Budget.ALL_SPENDING, "food", "fuel"),
                listOf("cinema")
            ).inOrder()
            assertThat(state.groups.first().end).isEqualTo(999)
        }

    @Test
    fun `it reads again when the app has added something by itself`() = runTest(testDispatcher) {
        answer()
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.overview?.budgets).isEmpty()

        answer(status("food", "10", start = 0, end = 999))
        chores.onFinished()
        advanceUntilIdle()
        assertThat(state.overview?.budgets).hasSize(1)
    }

    @Test
    fun `a failure is shown, and trying again helps`() = runTest(testDispatcher) {
        coEvery { getStatus(any()) } returns Result.failure(IllegalStateException("disk"))
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.overview).isNull()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.budgets_load_failed))

        answer()
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.loadError).isNull()
        assertThat(state.overview).isNotNull()
    }
}
