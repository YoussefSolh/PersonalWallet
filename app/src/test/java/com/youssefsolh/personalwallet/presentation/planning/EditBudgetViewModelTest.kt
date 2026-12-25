package com.youssefsolh.personalwallet.presentation.planning

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteBudgetUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveBudgetUseCase
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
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
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class EditBudgetViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val getStatus: GetBudgetStatusUseCase = mockk()
    private val getCategories: GetCategoriesUseCase = mockk()
    private val repository: BudgetRepository = mockk(relaxed = true)
    private val savedEntries = SavedEntries()
    private val viewModel by lazy {
        EditBudgetViewModel(
            getStatus, getCategories, GetPeriodsUseCase(FakePeriodSettings()), SaveBudgetUseCase(repository),
            DeleteBudgetUseCase(repository, InMemoryWalletStore().runner), savedEntries
        ).apply { now = { time.at("2026-03-15T10:00") } }
    }
    private val state get() = viewModel.uiState.value

    private val food = Category(id = "food", name = "Food", icon = "🍎", color = "#000000", type = TransactionType.EXPENSE)
    private val fuel = food.copy(id = "fuel", name = "Fuel")
    private val stored = Budget(
        id = "b1", categoryId = "food", amount = BigDecimal("200"), currency = "EUR", createdAt = 5, updatedAt = 7
    )

    /** 200 EUR are 210 USD, and 15 USD were left over from before. */
    private val status = BudgetStatus(
        budget = stored, category = food, limit = BigDecimal("225.00"), spent = BigDecimal("10.00"),
        carriedOver = BigDecimal("15.00")
    )

    @Before
    fun setup() {
        coEvery { getCategories(TransactionType.EXPENSE) } returns flowOf(listOf(food, fuel))
        coEvery { getStatus(any()) } returns Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), listOf(status)))
        coEvery { repository.getBudgets() } returns flowOf(listOf(stored))
    }

    @Test
    fun `only categories without a budget are offered`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(state.categories).containsExactly(fuel)
        assertThat(state.canBeForAllSpending).isTrue()
    }

    @Test
    fun `there is one budget for all spending`() = runTest(testDispatcher) {
        val all = status.copy(budget = stored.copy(categoryId = Budget.ALL_SPENDING), category = null)
        coEvery { getStatus(any()) } returns Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), listOf(all)))
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(state.canBeForAllSpending).isFalse()
        assertThat(state.categories).containsExactly(food, fuel)
    }

    @Test
    fun `a budget needs a category and an amount`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.categoryError).isEqualTo(UiText.Resource(R.string.error_category_required))
        assertThat(state.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))
        coVerify(exactly = 0) { repository.setBudget(any()) }

        // A budget for all spending needs no category
        viewModel.onForAllSelected(true)
        viewModel.save()
        assertThat(state.categoryError).isNull()
        assertThat(state.amountError).isNotNull()
    }

    @Test
    fun `saving twice stores one budget and closes the form`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onCategorySelected(fuel)
        viewModel.onAmountChanged("80")
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        coVerify(exactly = 1) {
            repository.setBudget(
                match {
                    it.categoryId == "fuel" && it.currency == "USD" && it.amount.toInt() == 80 &&
                        it.period == BudgetPeriod.MONTH && it.startDate == null && !it.carriesOver
                }
            )
        }
        assertThat(state.isDone).isTrue()
    }

    @Test
    fun `two weeks are counted from the day that was picked, and the form shows where that leads`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onForAllSelected(true)
        viewModel.onAmountChanged("400")
        viewModel.onPeriodSelected(BudgetPeriod.TWO_WEEKS)
        viewModel.onStartPicked(PickerDates.toPickerMillis(time.at("2026-03-20")))
        viewModel.onCarriesOverChanged(true)

        // The day is still to come, so the two weeks before it are the ones that are going on
        assertThat(state.currentPeriod?.start).isEqualTo(time.at("2026-03-06"))
        assertThat(state.currentPeriod?.end).isEqualTo(time.at("2026-03-20") - 1)

        viewModel.save()
        advanceUntilIdle()
        coVerify {
            repository.setBudget(
                match {
                    it.isForAllSpending && it.period == BudgetPeriod.TWO_WEEKS && it.carriesOver &&
                        it.startDate == time.at("2026-03-20T10:00")
                }
            )
        }
    }

    @Test
    fun `a limit that is not touched stays as it was set, in its own currency`() = runTest(testDispatcher) {
        viewModel.start("b1")
        advanceUntilIdle()
        // What was carried over is not part of the limit
        assertThat(state.amount).isEqualTo("210.00")
        viewModel.onCarriesOverChanged(true)
        viewModel.save()
        advanceUntilIdle()

        coVerify {
            repository.setBudget(
                match { it.id == "b1" && it.currency == "EUR" && it.amount.toInt() == 200 && it.createdAt == 5L && it.updatedAt > 7 }
            )
        }
    }

    @Test
    fun `a new limit is in the currency it is shown in`() = runTest(testDispatcher) {
        viewModel.start("b1")
        advanceUntilIdle()
        viewModel.onAmountChanged("300")
        viewModel.save()
        advanceUntilIdle()

        coVerify { repository.setBudget(match { it.id == "b1" && it.currency == "USD" && it.amount.toInt() == 300 }) }
    }

    @Test
    fun `saving without a change does not start the carry-over anew`() = runTest(testDispatcher) {
        viewModel.start("b1")
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()
        coVerify { repository.setBudget(match { it.id == "b1" && it.updatedAt == 7L }) }
    }

    @Test
    fun `a failed save keeps the form and says so`() = runTest(testDispatcher) {
        coEvery { repository.setBudget(any()) } throws IllegalStateException("disk")
        viewModel.start("b1")
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.budget_save_failed))
        assertThat(state.isSaving).isFalse()
        assertThat(state.isDone).isFalse()
        assertThat(state.amount).isEqualTo("210.00")
    }

    @Test
    fun `a budget can be deleted, and brought back as it was`() = runTest(testDispatcher) {
        viewModel.start("b1")
        advanceUntilIdle()
        viewModel.delete()
        viewModel.delete()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.deleteBudget("b1") }
        assertThat(state.isDone).isTrue()
        assertThat(state.isDeleted).isTrue()
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(uiText(R.string.deleted_notice, UiText.Plain("Food")))

        coEvery { repository.getBudgets() } returns flowOf(emptyList())
        assertThat(notice.undo!!.act()).isTrue()
        coVerify(exactly = 1) { repository.setBudget(stored) }

        // Another one for the same category stays
        coEvery { repository.getBudgets() } returns flowOf(listOf(stored.copy(id = "b2")))
        assertThat(notice.undo!!.act()).isFalse()
        coVerify(exactly = 1) { repository.setBudget(any()) }
    }

    @Test
    fun `a budget that is gone is named as such`() = runTest(testDispatcher) {
        viewModel.start("gone")
        advanceUntilIdle()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.budget_not_found))
        assertThat(state.isLoading).isFalse()
    }
}
