package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class BudgetsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val getStatus: GetBudgetStatusUseCase = mockk()
    private val getCategories: GetCategoriesUseCase = mockk()
    private val budgetRepository: BudgetRepository = mockk(relaxed = true)
    private val chores = ChoreSignal()
    private val viewModel by lazy { BudgetsViewModel(getStatus, getCategories, budgetRepository, chores) }
    private val state get() = viewModel.uiState.value

    private val food = Category(id = "food", name = "Food", icon = "🍎", color = "#000000", type = TransactionType.EXPENSE)
    private val fuel = food.copy(id = "fuel", name = "Fuel")
    private val status = BudgetStatus(
        budget = Budget(id = "b1", categoryId = "food", amount = BigDecimal("200"), currency = "EUR", createdAt = 5),
        category = food,
        limit = BigDecimal("210.00"),
        spent = BigDecimal("10.00")
    )

    @Before
    fun setup() {
        coEvery { getCategories(TransactionType.EXPENSE) } returns flowOf(listOf(food, fuel))
        coEvery { getStatus(any()) } returns
            Result.success(GetBudgetStatusUseCase.Month(0, 1, "USD", MoneyUnit("$"), listOf(status)))
    }

    @Test
    fun `only categories without a budget are offered`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.freeCategories).containsExactly(fuel)
    }

    @Test
    fun `a budget needs a category and an amount`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.startNew()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.form?.categoryError).isEqualTo(UiText.Resource(R.string.error_category_required))
        assertThat(state.form?.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))
        coVerify(exactly = 0) { budgetRepository.setBudget(any()) }
    }

    @Test
    fun `saving twice stores one budget and closes the form`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.startNew()
        viewModel.onCategorySelected(fuel)
        viewModel.onAmountChanged("80")
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        coVerify(exactly = 1) {
            budgetRepository.setBudget(match { it.categoryId == "fuel" && it.currency == "USD" && it.amount.toInt() == 80 })
        }
        assertThat(state.form).isNull()
    }

    @Test
    fun `an edited budget keeps its id and takes the currency its amount is shown in`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.startEdit(status)
        assertThat(state.form?.amount).isEqualTo("210.00")
        viewModel.save()
        advanceUntilIdle()

        coVerify { budgetRepository.setBudget(match { it.id == "b1" && it.currency == "USD" && it.createdAt == 5L }) }
    }

    @Test
    fun `a failed save keeps the form and says so`() = runTest(testDispatcher) {
        coEvery { budgetRepository.setBudget(any()) } throws IllegalStateException("disk")
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.startEdit(status)
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.form?.saveError).isEqualTo(UiText.Resource(R.string.budget_save_failed))
        assertThat(state.form?.isSaving).isFalse()
    }
}
