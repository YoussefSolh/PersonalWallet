package com.youssefsolh.personalwallet.presentation.planning

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetUpcomingUseCase
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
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

/** The first lines of each part of the Planning tab. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanningViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val testDispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val getStatus: GetBudgetStatusUseCase = mockk()
    private val categories: CategoryRepository = mockk()
    private val chores = ChoreSignal()
    private val viewModel by lazy {
        PlanningViewModel(
            getStatus,
            GetUpcomingUseCase(store.recurringRepository, categories, store.walletRepository, FakeDailyWork()),
            store.personDebtRepository,
            store.currencyRepository,
            chores
        ).apply { now = { time.at("2026-03-15T10:00") } }
    }
    private val state get() = viewModel.uiState.value

    private fun budget(category: String) = BudgetStatus(
        budget = Budget(id = category, categoryId = category, amount = BigDecimal.TEN, currency = "USD"),
        category = null, limit = BigDecimal.TEN, spent = BigDecimal.ONE
    )

    private fun rule(id: String, start: String, asksFirst: Boolean = false) {
        store.recurring[id] = RecurringTransaction(
            id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "home",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.YEARLY, startDate = time.at(start),
            asksFirst = asksFirst
        )
    }

    private fun debt(id: String, due: String?, date: String = "2026-01-01", paid: String? = null, currency: String = "USD") {
        store.personDebts[id] = PersonDebt(
            id = id, person = id, direction = DebtDirection.LENT, amount = BigDecimal("50"), currency = currency,
            date = time.at(date), dueDate = due?.let { time.at(it) }
        )
        if (paid != null) store.debtPayments[id] = DebtPayment(id, id, BigDecimal(paid), time.at("2026-02-01"))
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        store.addWallet("bank", "1000")
        store.addCurrency("USD", "1", isDefault = true)
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(emptyList())
        coEvery { getStatus(any()) } returns
            Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), listOf("a", "b", "c", "d").map(::budget)))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `each part has its three most important lines`() = runTest(testDispatcher) {
        rule("insurance", "2027-01-20")
        rule("rent", "2026-04-01")
        rule("phone", "2026-03-16")
        rule("power", "2026-03-10", asksFirst = true)
        debt("no date", due = null, date = "2026-03-01")
        debt("paid", due = "2026-03-01", paid = "50")
        debt("next month", due = "2026-04-10")
        debt("late", due = "2026-03-12", paid = "20", currency = "EUR")
        debt("old", due = null)
        store.addCurrency("EUR", "1")
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(state.budgets.items.map { it.budget.id }).containsExactly("a", "b", "c").inOrder()
        assertThat(state.budgetUnit.symbol).isEqualTo("$")

        // The bill that waits, then what comes next, however far away it is
        assertThat(state.bills.items.map { it.rule.id }).containsExactly("power", "phone", "rent").inOrder()
        assertThat(state.bills.items.map { it.daysLeft }).containsExactly(-5, 1, 17).inOrder()
        assertThat(state.bills.items.map { it.openDates > 0 }).containsExactly(true, false, false).inOrder()

        assertThat(state.debts.items.map { it.item.debt.id }).containsExactly("late", "next month", "no date").inOrder()
        assertThat(state.debts.items.map { it.daysLeft }).containsExactly(-3, 26, null).inOrder()
        assertThat(state.debts.items.first().item.remaining).isEqualTo(BigDecimal("30"))
        assertThat(state.debts.items.first().unit.symbol).isEqualTo("EUR")
        assertThat(listOf(state.budgets, state.bills, state.debts).any { it.isLoading || it.hasFailed }).isFalse()
    }

    @Test
    fun `a part that fails does not take the others with it`() = runTest(testDispatcher) {
        coEvery { getStatus(any()) } returns Result.failure(IllegalStateException("disk"))
        coEvery { categories.getAllCategoriesIncludingDeleted() } throws IllegalStateException("disk")
        debt("late", due = "2026-03-12")
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(state.budgets.hasFailed).isTrue()
        assertThat(state.bills.hasFailed).isTrue()
        assertThat(state.debts.hasFailed).isFalse()
        assertThat(state.debts.items).hasSize(1)

        coEvery { getStatus(any()) } returns Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), emptyList()))
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.budgets.hasFailed).isFalse()
        assertThat(state.budgets.items).isEmpty()
    }

    @Test
    fun `it knows of budgets that can't be shown`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.areBudgetsLeftOut).isFalse()

        coEvery { getStatus(any()) } returns
            Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), emptyList(), withoutRate = listOf("LBP")))
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.areBudgetsLeftOut).isTrue()
    }

    @Test
    fun `it reads again when the app has added something by itself`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.bills.items).isEmpty()

        rule("rent", "2026-04-01")
        chores.onFinished()
        advanceUntilIdle()
        assertThat(state.bills.items).hasSize(1)
    }
}
