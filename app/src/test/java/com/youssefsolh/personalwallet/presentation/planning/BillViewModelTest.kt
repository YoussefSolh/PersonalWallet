package com.youssefsolh.personalwallet.presentation.planning

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoAddedBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.SavedEntryNotice
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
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

/** The screen that adds or skips one bill. */
@OptIn(ExperimentalCoroutinesApi::class)
class BillViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val testDispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val categories: CategoryRepository = mockk()
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val addTransaction = AddTransactionUseCase(store.transactionRepository, updater, store.runner)
    private var now = time.at("2026-03-15T10:00")
    private val answerBill = AnswerBillUseCase(store.recurringRepository, store.walletRepository, addTransaction, store.runner)
    private val undoSavedEntry = UndoSavedEntryUseCase(
        store.transactionRepository, DeleteTransactionUseCase(store.transactionRepository, updater, store.runner), updater, store.runner
    )
    private val savedEntries = SavedEntries()
    private val notice get() = savedEntries.notice.value!!
    private val viewModel by lazy {
        BillViewModel(
            store.recurringRepository,
            categories,
            store.walletRepository,
            answerBill,
            UndoAddedBillUseCase(answerBill, undoSavedEntry, store.runner),
            notifier,
            savedEntries
        ).apply { now = { this@BillViewModelTest.now } }
    }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        store.addWallet("bank", "1000")
        store.addCurrency("USD", "1", isDefault = true)
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns
            flowOf(listOf(Category(id = "home", name = "Home", icon = "x", color = "#000000", type = TransactionType.EXPENSE)))
        store.recurring["power"] = RecurringTransaction(
            id = "power", amount = BigDecimal("84.20"), type = TransactionType.EXPENSE, description = "Electricity",
            categoryId = "home", fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY,
            startDate = time.at("2026-02-08T18:00"), asksFirst = true
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the amount and the day can be changed before it is added`() = runTest(testDispatcher) {
        viewModel.start("power")
        advanceUntilIdle()
        assertThat(state.amount).isEqualTo("84.20")
        assertThat(state.date).isEqualTo(time.at("2026-02-08T18:00"))
        assertThat(state.row?.openDates).isEqualTo(2)

        viewModel.onAmountChanged("91.05")
        viewModel.onDatePicked(PickerDates.toPickerMillis(time.at("2026-02-10")))
        viewModel.add()
        viewModel.add()
        advanceUntilIdle()

        val added = store.transactions.values.single()
        assertThat(added.amount).isEqualTo(BigDecimal("91.05"))
        assertThat(added.timestamp).isEqualTo(time.at("2026-02-10T18:00"))
        assertThat(store.balanceOf("bank").compareTo(BigDecimal("908.95"))).isEqualTo(0)
        // The usual amount stays, and the next date is asked about on its own
        assertThat(store.recurring.getValue("power").amount).isEqualTo(BigDecimal("84.20"))
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(1)
        assertThat(state.isDone).isTrue()
        verify { notifier.removeBill("power") }
    }

    @Test
    fun `what was added is named, and taking it back asks about the bill again`() = runTest(testDispatcher) {
        viewModel.start("power")
        advanceUntilIdle()
        viewModel.onAmountChanged("91.05")
        viewModel.add()
        advanceUntilIdle()
        assertThat(notice.text).isEqualTo(
            uiText(R.string.entry_saved, UiText.Plain("Electricity"), formatMoney(BigDecimal("91.05"), MoneyUnit("$")), UiText.Plain("bank"))
        )

        assertThat(notice.undo!!.act()).isTrue()
        assertThat(store.balanceOf("bank").compareTo(BigDecimal("1000"))).isEqualTo(0)
        assertThat(store.transactions.values.filterNot { it.isDeleted }).isEmpty()
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(0)
    }

    @Test
    fun `once the next date is answered too, what was added can not be taken back any more`() = runTest(testDispatcher) {
        viewModel.start("power")
        advanceUntilIdle()
        viewModel.add()
        advanceUntilIdle()
        store.recurring["power"] = store.recurring.getValue("power").copy(nextIndex = 2)

        assertThat(notice.undo!!.act()).isFalse()
        assertThat(store.transactions.values.filterNot { it.isDeleted }).hasSize(1)
        assertThat(store.balanceOf("bank").compareTo(BigDecimal("915.80"))).isEqualTo(0)
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(2)
    }

    @Test
    fun `skipping adds nothing and goes on to the next date, and can be taken back`() = runTest(testDispatcher) {
        viewModel.start("power")
        advanceUntilIdle()
        viewModel.skip()
        advanceUntilIdle()

        assertThat(store.transactions).isEmpty()
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(1)
        assertThat(state.isDone).isTrue()
        assertThat(notice.text).isEqualTo(uiText(R.string.bill_skipped, UiText.Plain("Electricity")))

        assertThat(notice.undo!!.act()).isTrue()
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(0)
    }

    @Test
    fun `an amount is needed`() = runTest(testDispatcher) {
        viewModel.start("power")
        advanceUntilIdle()
        viewModel.onAmountChanged("")
        viewModel.add()
        advanceUntilIdle()
        assertThat(state.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))
        assertThat(store.transactions).isEmpty()
        assertThat(state.isDone).isFalse()
    }

    @Test
    fun `one that was answered in the notification is not added again`() = runTest(testDispatcher) {
        viewModel.start("power")
        advanceUntilIdle()
        store.recurring["power"] = store.recurring.getValue("power").copy(nextIndex = 1)
        viewModel.add()
        advanceUntilIdle()
        assertThat(store.transactions).isEmpty()
        assertThat(state.isDone).isTrue()
        assertThat(notice).isEqualTo(SavedEntryNotice(uiText(R.string.bill_answered_already)))
    }

    @Test
    fun `a notification from before says that there is nothing left to do`() = runTest(testDispatcher) {
        // Answered up to a date that is weeks away
        store.recurring["power"] = store.recurring.getValue("power").copy(nextIndex = 2)
        viewModel.start("power")
        advanceUntilIdle()
        assertThat(state.isAnswered).isTrue()
        assertThat(state.row).isNull()

        viewModel.start("deleted")
        advanceUntilIdle()
        assertThat(state.isAnswered).isTrue()
    }

    @Test
    fun `one that is announced in advance can be paid early, and then counts from today`() = runTest(testDispatcher) {
        now = time.at("2026-02-05T10:00")
        viewModel.start("power")
        advanceUntilIdle()
        assertThat(state.row?.daysLeft).isEqualTo(3)
        assertThat(state.date).isEqualTo(now)
        viewModel.add()
        advanceUntilIdle()
        assertThat(store.transactions.values.single().timestamp).isEqualTo(now)
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(1)
    }

    @Test
    fun `a second notification shows its own bill`() = runTest(testDispatcher) {
        store.recurring["water"] = store.recurring.getValue("power").copy(id = "water", description = "Water", amount = BigDecimal("30"))
        viewModel.start("power")
        advanceUntilIdle()
        viewModel.onAmountChanged("99")
        viewModel.start("water")
        advanceUntilIdle()
        assertThat(state.row?.rule?.id).isEqualTo("water")
        assertThat(state.amount).isEqualTo("30.00")
    }

    @Test
    fun `when it can not be added, nothing is changed and it says so`() = runTest(testDispatcher) {
        viewModel.start("power")
        advanceUntilIdle()
        store.failNextWalletUpdate = true
        viewModel.add()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(uiText(R.string.bill_add_failed))
        assertThat(state.isDone).isFalse()
        assertThat(state.isSaving).isFalse()
        assertThat(store.transactions).isEmpty()
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(0)
    }
}
