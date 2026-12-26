package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBacklogUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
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

/** The list of bills and recurring transactions. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecurringListViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val testDispatcher = StandardTestDispatcher()

    private val store = InMemoryWalletStore()

    /** Tells about changes, as the real one does. */
    private val rules = object : RecurringTransactionRepository {
        val all = MutableStateFlow<List<RecurringTransaction>>(emptyList())
        override suspend fun getAll(): Flow<List<RecurringTransaction>> = all
        override suspend fun getById(id: String) = all.value.firstOrNull { it.id == id }
        override suspend fun insert(rule: RecurringTransaction) = all.update { it + rule }
        override suspend fun update(rule: RecurringTransaction) = all.update { list -> list.map { if (it.id == rule.id) rule else it } }
        override suspend fun delete(id: String) = all.update { list -> list.filterNot { it.id == id } }
    }
    private val categories: CategoryRepository = mockk()
    private val addTransaction = AddTransactionUseCase(
        store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards
    )
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val planner: ReminderPlanner = mockk(relaxed = true)
    private var now = time.at("2026-03-15T10:00")

    private val dailyWork = FakeDailyWork()
    private val addDue = AddDueTransactionsUseCase(rules, store.walletRepository, addTransaction, store.runner, dailyWork)

    private val savedState = SavedStateHandle()

    private fun newViewModel() = RecurringListViewModel(
        rules,
        categories,
        GetAllWalletsUseCase(store.walletRepository),
        AnswerBillUseCase(rules, store.walletRepository, addTransaction, store.runner),
        notifier,
        planner,
        AnswerBacklogUseCase(rules, addDue, store.runner, dailyWork),
        dailyWork,
        ChoreSignal(),
        savedState
    ).apply { now = { this@RecurringListViewModelTest.now } }

    private val viewModel by lazy(::newViewModel)
    private val state get() = viewModel.uiState.value

    private fun rule(id: String, start: String, asksFirst: Boolean = true) = RecurringTransaction(
        id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "home",
        fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at(start),
        asksFirst = asksFirst
    )

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        store.addWallet("bank", "1000")
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns
            flowOf(listOf(Category(id = "home", name = "Home", icon = "x", color = "#000000", type = TransactionType.EXPENSE)))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `it tells what is due from what comes next and from what is paused or over`() = runTest(testDispatcher) {
        rules.all.value = listOf(
            rule("next month", "2026-04-01"),
            rule("power", "2026-01-31T18:00"),
            rule("today", "2026-03-15T18:00"),
            rule("salary", "2026-03-27", asksFirst = false),
            rule("paused", "2026-02-01").copy(isPaused = true),
            rule("over", "2026-01-05").copy(endDate = time.at("2026-02-05"), nextIndex = 2)
        )
        viewModel.refresh()
        advanceUntilIdle()

        // The oldest first
        assertThat(state.due.map { it.rule.id }).containsExactly("power", "today").inOrder()
        // Jan 31 and Feb 28 have come, Mar 31 has not
        assertThat(state.due.first().openDates).isEqualTo(2)
        assertThat(state.due.last().daysLeft).isEqualTo(0)
        assertThat(state.next.map { it.rule.id }).containsExactly("salary", "next month").inOrder()
        assertThat(state.next.first().daysLeft).isEqualTo(12)
        assertThat(state.paused.map { it.rule.id }).containsExactly("over", "paused")
        assertThat(state.due.first().ownWallet?.id).isEqualTo("bank")
        assertThat(state.isLoading).isFalse()
    }

    @Test
    fun `skipping goes on to the next date without adding anything, and can be taken back`() = runTest(testDispatcher) {
        rules.all.value = listOf(rule("rent", "2026-03-15T18:00"))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.skip(state.due.single())
        advanceUntilIdle()

        assertThat(state.due).isEmpty()
        assertThat(state.next.single().rule.nextDate).isEqualTo(time.at("2026-04-15T18:00"))
        assertThat(state.message).isEqualTo(uiText(R.string.bill_skipped, UiText.Plain("rent")))
        assertThat(store.transactions).isEmpty()
        verify { notifier.removeBill("rent") }

        viewModel.undoSkip()
        advanceUntilIdle()
        assertThat(state.due.single().rule.nextIndex).isEqualTo(0)
    }

    @Test
    fun `it says so when skipping can not be taken back any more`() = runTest(testDispatcher) {
        rules.all.value = listOf(rule("rent", "2026-03-15T18:00"))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.skip(state.due.single())
        advanceUntilIdle()
        // Answered in advance in the meantime
        rules.update(rules.all.value.single().copy(nextIndex = 2))

        viewModel.undoSkip()
        advanceUntilIdle()
        assertThat(rules.all.value.single().nextIndex).isEqualTo(2)
        assertThat(state.message).isEqualTo(uiText(R.string.undo_failed))
        assertThat(state.skipped).isNull()
    }

    @Test
    fun `a bill that was answered in its notification meanwhile is not skipped too`() = runTest(testDispatcher) {
        rules.all.value = listOf(rule("rent", "2026-03-15T18:00"))
        viewModel.refresh()
        advanceUntilIdle()
        val shown = state.due.single()
        rules.update(shown.rule.copy(nextIndex = 1))

        viewModel.skip(shown)
        advanceUntilIdle()
        assertThat(rules.all.value.single().nextIndex).isEqualTo(1)
        assertThat(state.message).isEqualTo(uiText(R.string.bill_answered_already))
        assertThat(state.skipped).isNull()
    }

    @Test
    fun `a bill becomes due overnight`() = runTest(testDispatcher) {
        rules.all.value = listOf(rule("rent", "2026-03-16T18:00"))
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.due).isEmpty()

        now = time.at("2026-03-16T00:05")
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.due).hasSize(1)
    }

    @Test
    fun `putting off reminds of everything that is due once more, and only once for each visit`() = runTest(testDispatcher) {
        rules.all.value = listOf(
            rule("rent", "2026-03-15T18:00"),
            rule("power", "2026-01-10").copy(nextIndex = 1),
            rule("later", "2026-03-20"),
            rule("salary", "2026-03-15", asksFirst = false)
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.putOffReminders()
        viewModel.putOffReminders()
        advanceUntilIdle()

        coVerify(exactly = 1) { planner.remindLater("rent", 0, now) }
        coVerify(exactly = 1) { planner.remindLater("power", 1, now) }
        coVerify(exactly = 2) { planner.remindLater(any(), any(), any()) }
        verify { notifier.removeBill("rent") }
        assertThat(state.message).isEqualTo(uiText(R.string.bills_later))

        // Android closed the app, and the screen comes back as it was
        newViewModel().putOffReminders()
        advanceUntilIdle()
        coVerify(exactly = 2) { planner.remindLater(any(), any(), any()) }
    }

    @Test
    fun `with nothing due there is nothing to put off`() = runTest(testDispatcher) {
        viewModel.putOffReminders()
        advanceUntilIdle()
        coVerify(exactly = 0) { planner.remindLater(any(), any(), any()) }
        assertThat(state.message).isNull()
    }

    @Test
    fun `after a long time one answer is for everything that waits`() = runTest(testDispatcher) {
        dailyWork.times.value = DailyWorkTimes(last = time.at("2025-06-01"))
        rules.all.value = listOf(rule("rent", "2026-01-10", asksFirst = false), rule("power", "2026-03-10"))
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.due.map { it.rule.id }).containsExactly("rent", "power").inOrder()
        assertThat(state.backlog).isEqualTo(Backlog(dates = 3, lastWork = time.at("2025-06-01"), today = now))

        viewModel.skipAll()
        advanceUntilIdle()
        assertThat(state.due.map { it.rule.id }).containsExactly("power")
        assertThat(state.backlog).isNull()
        assertThat(state.message).isEqualTo(uiText(R.string.backlog_skipped))

        viewModel.undoSkip()
        advanceUntilIdle()
        assertThat(state.backlog?.dates).isEqualTo(3)

        viewModel.addAll()
        advanceUntilIdle()
        assertThat(store.transactions).hasSize(3)
        assertThat(state.backlog).isNull()
        assertThat(state.message).isEqualTo(uiText(R.string.backlog_added))
        assertThat(state.skippedDates).isNull()
    }
}
