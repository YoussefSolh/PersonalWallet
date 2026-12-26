package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.DebitCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditRecurringViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val repository: RecurringTransactionRepository = mockk(relaxed = true)
    private val getCategories: GetCategoriesUseCase = mockk()
    private val getWallets: GetAllWalletsUseCase = mockk()
    private val addDue: AddDueTransactionsUseCase = mockk()
    private val store = InMemoryWalletStore()
    private val save = SaveRecurringTransactionUseCase(
        repository, store.runner, WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    )
    private val cards = DebitCardsUseCase(store.debitCards, store.walletRepository, store.runner)
    private val reminders = FakeReminderStore()
    private val savedEntries = SavedEntries()
    private val viewModel by lazy { EditRecurringViewModel(repository, getCategories, getWallets, cards, save, addDue, reminders, savedEntries) }
    private val state get() = viewModel.uiState.value

    private val bank = Wallet(id = "bank", name = "Bank", balance = BigDecimal("1000"))
    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("10"))
    private val rentCategory = Category(id = "rent", name = "Rent", icon = "🏠", color = "#000000", type = TransactionType.EXPENSE)

    // Started long ago and was used twice; the next date is still to come
    private val start = System.currentTimeMillis() - 45L * 24 * 60 * 60 * 1000
    private val rent = RecurringTransaction(
        id = "r1", amount = BigDecimal("500"), type = TransactionType.EXPENSE, description = "Flat", categoryId = "rent",
        fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = start, nextIndex = 2,
        createdAt = 7
    )

    @Before
    fun setup() {
        coEvery { getWallets() } returns flowOf(listOf(bank, cash))
        coEvery { getCategories(any()) } returns flowOf(listOf(rentCategory))
        coEvery { addDue(any()) } returns Result.success(0)
        coEvery { repository.getById("r1") } returns rent
    }

    @Test
    fun `tapping save twice creates one rule, and adds what is due`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onAmountChanged("500")
        viewModel.onCategorySelected(rentCategory)
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.isDone).isTrue()
        coVerify(exactly = 1) {
            repository.insert(match { it.fromWalletId == "bank" && it.toWalletId == null && it.nextIndex == 0 })
        }
        coVerify(exactly = 1) { addDue(any()) }
    }

    @Test
    fun `a free trial moves the first payment behind it, and an earlier one is refused`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onAmountChanged("9.99")
        viewModel.onSubscriptionChanged(true)
        val lastDay = LocalDays.number(state.nextDate) + 14
        viewModel.onTrialPicked(lastDay * LocalDays.DAY_MILLIS)
        assertThat(LocalDays.number(state.nextDate)).isEqualTo(lastDay + 1)
        viewModel.onDatePicked((lastDay - 3) * LocalDays.DAY_MILLIS)
        viewModel.save()
        assertThat(state.dateError).isEqualTo(UiText.Resource(R.string.subs_trial_error))
        viewModel.onDatePicked((lastDay + 5) * LocalDays.DAY_MILLIS)
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.insert(match { it.isSubscription && it.trialEndsOn == lastDay && it.previousAmount == null }) }
    }

    @Test
    fun `an income is no subscription, whatever was chosen before`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onAmountChanged("9.99")
        viewModel.onSubscriptionChanged(true)
        viewModel.onTrialPicked(state.nextDate)
        viewModel.onTypeSelected(TransactionType.INCOME)
        assertThat(state.canBeSubscription).isFalse()
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.insert(match { !it.isSubscription && it.trialEndsOn == null }) }
    }

    @Test
    fun `every problem is shown next to its field`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.save()
        assertThat(state.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))

        viewModel.onTypeSelected(TransactionType.TRANSFER)
        viewModel.save()
        assertThat(state.destinationError).isEqualTo(UiText.Resource(R.string.error_destination_required))
        coVerify(exactly = 0) { repository.insert(any()) }
    }

    /** As for a transaction, writing it down matters more. The form shows where it goes. */
    @Test
    fun `without a category it goes under Other, for a bill as well`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(state.categoryId).isEqualTo("expense_other")
        viewModel.onAmountChanged("12")
        viewModel.onAsksFirstChanged(true)
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.insert(match { it.categoryId == "expense_other" && it.asksFirst }) }
    }

    @Test
    fun `another type has another place for what has no category`() = runTest(testDispatcher) {
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.categoryId).isEqualTo("rent")
        viewModel.onTypeSelected(TransactionType.INCOME)
        assertThat(state.categoryId).isEqualTo("income_other")
        viewModel.onTypeSelected(TransactionType.EXPENSE)
        assertThat(state.categoryId).isEqualTo("expense_other")
    }

    @Test
    fun `income goes into the wallet`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onTypeSelected(TransactionType.INCOME)
        viewModel.onCategorySelected(rentCategory)
        viewModel.onAmountChanged("10")
        viewModel.save()
        advanceUntilIdle()

        coVerify { repository.insert(match { it.fromWalletId == null && it.toWalletId == "bank" }) }
    }

    @Test
    fun `changing the amount keeps counting from the first date`() = runTest(testDispatcher) {
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.nextDate).isEqualTo(rent.nextDate)
        viewModel.onAmountChanged("550")
        viewModel.save()
        advanceUntilIdle()

        coVerify {
            repository.update(
                match { it.startDate == start && it.nextIndex == 2 && it.createdAt == 7L && it.amount.toInt() == 550 }
            )
        }
    }

    @Test
    fun `another date starts the schedule anew`() = runTest(testDispatcher) {
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.onDatePicked(PickerDates.toPickerMillis(rent.nextDate + 5L * 24 * 60 * 60 * 1000))
        val picked = state.nextDate
        viewModel.save()
        advanceUntilIdle()

        coVerify { repository.update(match { it.startDate == picked && it.nextIndex == 0 }) }
    }

    @Test
    fun `dates that passed during a pause are not caught up on`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returns rent.copy(nextIndex = 0, isPaused = true)
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.onPausedChanged(false)
        viewModel.save()
        advanceUntilIdle()

        val expected = Recurrence.firstIndexAfter(System.currentTimeMillis(), start, RecurrenceFrequency.MONTHLY, 0)
        assertThat(expected).isGreaterThan(0)
        coVerify { repository.update(match { !it.isPaused && it.nextIndex == expected }) }
    }

    @Test
    fun `another frequency leaves out the date that was added while the form was open`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returnsMany listOf(rent, rent.copy(nextIndex = 3))
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.onFrequencySelected(RecurrenceFrequency.WEEKLY)
        viewModel.save()
        advanceUntilIdle()

        val nextWeek = Recurrence.date(rent.nextDate, RecurrenceFrequency.WEEKLY, 1)
        coVerify(exactly = 1) { repository.update(match { it.frequency == RecurrenceFrequency.WEEKLY && it.nextDate == nextWeek }) }
    }

    @Test
    fun `a rule that is brought back goes on after what was added while the form was open`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returnsMany listOf(rent, rent.copy(nextIndex = 3))
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.delete()
        advanceUntilIdle()

        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()

        coVerify(exactly = 1) { repository.insert(match { it.nextIndex == 3 }) }
    }

    @Test
    fun `a rule can be deleted, and brought back as it was`() = runTest(testDispatcher) {
        viewModel.start("r1")
        advanceUntilIdle()
        val stored = repository.getById("r1")!!
        viewModel.delete()
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.delete("r1") }
        assertThat(state.isDone).isTrue()
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(uiText(R.string.deleted_notice, UiText.Plain(stored.description)))
        assertThat(notice.undo!!.act()).isTrue()
        coVerify(exactly = 1) { repository.insert(stored) }
    }

    @Test
    fun `a first date long ago asks before it adds everything since`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onAmountChanged("500")
        viewModel.onCategorySelected(rentCategory)
        viewModel.onDatePicked(PickerDates.toPickerMillis(start))
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.backlog).isEqualTo(2)
        coVerify(exactly = 0) { repository.insert(any()) }

        viewModel.onBacklogAnswered(add = false)
        advanceUntilIdle()
        assertThat(state.backlog).isNull()
        coVerify(exactly = 0) { repository.insert(any()) }

        viewModel.save()
        viewModel.onBacklogAnswered(add = true)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.insert(any()) }
        assertThat(state.isDone).isTrue()
    }

    @Test
    fun `a bill with a first date long ago is asked about, not added`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onAmountChanged("500")
        viewModel.onCategorySelected(rentCategory)
        viewModel.onDatePicked(PickerDates.toPickerMillis(start))
        viewModel.onAsksFirstChanged(true)
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.backlog).isNull()
        // It starts with the last date that has come, so there is one question and not one for each month
        coVerify(exactly = 1) { repository.insert(match { it.asksFirst && it.nextIndex == 1 }) }
    }

    @Test
    fun `when nobody is asked any more, the open dates of the bill are named before they are added`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returns rent.copy(asksFirst = true, nextIndex = 0)
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.asksFirst).isTrue()
        viewModel.onAsksFirstChanged(false)
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.backlog).isEqualTo(2)
        coVerify(exactly = 0) { repository.update(any()) }

        viewModel.onBacklogAnswered(add = true)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.update(match { !it.asksFirst && it.nextIndex == 0 }) }
        coVerify(exactly = 1) { addDue(any()) }
    }

    @Test
    fun `a last day is kept, and can be taken away again`() = runTest(testDispatcher) {
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.endDate).isNull()
        viewModel.onEndPicked(PickerDates.toPickerMillis(rent.nextDate + 300L * DAY))
        val picked = state.endDate
        assertThat(picked).isNotNull()
        viewModel.save()
        advanceUntilIdle()
        // Where it is one of the dates, it is kept with a mark, so the day counts and not the moment
        coVerify { repository.update(match { LocalDays.number(it.endDate!!) == LocalDays.number(picked!!) && it.nextIndex == 2 }) }

        viewModel.onEndPicked(null)
        assertThat(state.endDate).isNull()
    }

    @Test
    fun `the last day can not be before the next date`() = runTest(testDispatcher) {
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.onEndPicked(PickerDates.toPickerMillis(rent.nextDate - DAY))
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.endError).isEqualTo(UiText.Resource(R.string.error_recurring_end))
        coVerify(exactly = 0) { repository.update(any()) }

        // The day of the next date itself is fine
        viewModel.onEndPicked(PickerDates.toPickerMillis(rent.nextDate))
        assertThat(state.endError).isNull()
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.update(any()) }
    }

    @Test
    fun `a rule that has ended can still be renamed`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returns rent.copy(endDate = rent.dateOf(1))
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.onDescriptionChanged("Old flat")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.endError).isNull()
        coVerify { repository.update(match { it.description == "Old flat" && it.hasEnded }) }
    }

    @Test
    fun `a number of times becomes a last day`() = runTest(testDispatcher) {
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onAmountChanged("100")
        viewModel.onCategorySelected(rentCategory)
        viewModel.onEndPicked(PickerDates.toPickerMillis(state.nextDate + 100L * DAY))
        viewModel.onTimesChanged("12")
        assertThat(state.endDate).isNull()
        val last = Recurrence.date(state.nextDate, RecurrenceFrequency.MONTHLY, 11)
        assertThat(state.lastDay).isEqualTo(last)
        assertThat(state.timesInAll).isEqualTo(12)

        viewModel.save()
        advanceUntilIdle()
        coVerify { repository.insert(match { it.endDate == last && it.times == 12 && it.runsNumberOfTimes }) }
    }

    @Test
    fun `a last day takes the place of the number, and says how many that are`() = runTest(testDispatcher) {
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.onTimesChanged("5")
        viewModel.onEndPicked(PickerDates.toPickerMillis(rent.dateOf(3)))
        assertThat(state.times).isEmpty()
        assertThat(state.timesInAll).isEqualTo(4)

        // A day that was picked stays a day, even if it is one of the dates
        viewModel.save()
        advanceUntilIdle()
        coVerify { repository.update(match { it.times == 4 && !it.runsNumberOfTimes }) }
    }

    @Test
    fun `the number of a stored rule is shown, and can't be lower than what is over`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returns rent.copy(endDate = rent.dateOf(11))
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.times).isEqualTo("12")
        assertThat(state.endDate).isNull()
        assertThat(state.lastDay).isEqualTo(rent.dateOf(11))
        assertThat(state.done).isEqualTo(2)

        for (wrong in listOf("2", "0", "1001", "99999999999", "2.5")) {
            viewModel.onTimesChanged(wrong)
            viewModel.save()
            assertThat(state.timesError).isEqualTo(UiText.Resource(R.string.error_recurring_times, listOf(3, 1000)))
        }
        coVerify(exactly = 0) { repository.update(any()) }

        viewModel.onTimesChanged("3")
        viewModel.save()
        advanceUntilIdle()
        coVerify { repository.update(match { it.endDate == rent.dateOf(2) && it.nextIndex == 2 }) }
    }

    @Test
    fun `a rule that has run very often can still run more often`() = runTest(testDispatcher) {
        val daily = rent.copy(frequency = RecurrenceFrequency.DAILY, startDate = System.currentTimeMillis() - 1_500L * DAY, nextIndex = 1_501)
        coEvery { repository.getById("r1") } returns daily
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.fewestTimes to state.mostTimes).isEqualTo(1_502 to 2_501)
        viewModel.onFrequencySelected(RecurrenceFrequency.YEARLY)
        assertThat(state.mostTimes).isEqualTo(1_601)
    }

    @Test
    fun `the number of a daily rule is too high for a yearly one`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returns rent.copy(frequency = RecurrenceFrequency.DAILY).let { it.copy(endDate = it.dateOf(999)) }
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.times).isEqualTo("1000")
        // It would run for a thousand years
        viewModel.onFrequencySelected(RecurrenceFrequency.YEARLY)
        viewModel.save()
        assertThat(state.timesError).isEqualTo(UiText.Resource(R.string.error_recurring_times, listOf(3, 100)))
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.update(any()) }
    }

    @Test
    fun `without a number it goes on for good`() = runTest(testDispatcher) {
        coEvery { repository.getById("r1") } returns rent.copy(endDate = rent.dateOf(11))
        viewModel.start("r1")
        advanceUntilIdle()
        viewModel.onTimesChanged("")
        assertThat(state.lastDay).isNull()
        viewModel.save()
        advanceUntilIdle()
        coVerify { repository.update(match { it.endDate == null && it.nextIndex == 2 }) }
    }

    @Test
    fun `a rule whose number is over keeps its last day when it is renamed`() = runTest(testDispatcher) {
        val over = rent.copy(startDate = start - 400L * DAY, endDate = Recurrence.date(start - 400L * DAY, RecurrenceFrequency.MONTHLY, 1))
        coEvery { repository.getById("r1") } returns over
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.lastDay).isEqualTo(over.endDate)
        viewModel.onDescriptionChanged("Old flat")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.timesError).isNull()
        coVerify { repository.update(match { it.description == "Old flat" && it.endDate == over.endDate && it.hasEnded }) }
    }

    @Test
    fun `Android is only asked for the permission when bills are mentioned at all`() = runTest(testDispatcher) {
        assertThat(viewModel.remindsOfBills()).isTrue()
        reminders.update { it.copy(bills = false) }
        assertThat(viewModel.remindsOfBills()).isFalse()

        viewModel.onNotificationsRefused()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.recurring_asks_refused))
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }

    @Test
    fun `a purchase in instalments keeps its price and its dates, and stays in its currency`() = runTest(testDispatcher) {
        val card = Wallet(id = "card", name = "Card", balance = BigDecimal("-10"), kind = WalletKind.CARD)
        val euros = Wallet(id = "euros", name = "Euros", balance = BigDecimal("10"), currency = "EUR")
        coEvery { getWallets() } returns flowOf(listOf(bank, card, euros))
        val purchase = rent.copy(
            amount = BigDecimal("33.33"), fromWalletId = "card", instalmentTotal = BigDecimal("133.34"),
            endDate = RuleSchedule(start, RecurrenceFrequency.MONTHLY).lastOf(4)
        )
        coEvery { repository.getById("r1") } returns purchase
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.instalments).isEqualTo(purchase)
        assertThat(state.walletChoices).containsExactly(bank, card)

        viewModel.onDescriptionChanged("Bicycle")
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.update(match { it.copy(updatedAt = 0) == purchase.copy(description = "Bicycle", updatedAt = 0) }) }
    }

    @Test
    fun `it can be paid with a card of the wallet, which another wallet takes away`() = runTest(testDispatcher) {
        store.debitCards.insert(DebitCard("visa", walletId = "bank", name = "Visa"))
        store.debitCards.insert(DebitCard("blocked", walletId = "bank", name = "Old card", isActive = false))
        store.addWallet("bank", "1000")
        store.addWallet("cash", "10")
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(state.debitCard).isNull()
        assertThat(state.debitCards.map { it.id }).containsExactly("visa")
        val visa = state.debitCards.single()

        viewModel.onPaidWith(bank, visa)
        assertThat(state.debitCard).isEqualTo(visa)
        viewModel.onPaidWith(cash, null)
        assertThat(state.debitCard).isNull()

        viewModel.onPaidWith(bank, visa)
        viewModel.onAmountChanged("5")
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.insert(match { it.fromWalletId == "bank" && it.debitCardId == "visa" }) }
    }

    @Test
    fun `a deleted card does not show, and goes with the next change`() = runTest(testDispatcher) {
        store.debitCards.insert(DebitCard("visa", walletId = "bank", name = "Visa"))
        store.addWallet("bank", "1000")
        coEvery { repository.getById("r1") } returns rent.copy(debitCardId = "deleted")
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.debitCard).isNull()
        assertThat(viewModel.hasChanges.first()).isFalse()
        viewModel.onAmountChanged("550")
        viewModel.save()
        advanceUntilIdle()
        coVerify { repository.update(match { it.debitCardId == null && it.amount.toInt() == 550 }) }
    }

    @Test
    fun `a card that is switched off stays until another way to pay is chosen`() = runTest(testDispatcher) {
        val off = DebitCard("visa", walletId = "bank", name = "Visa", isActive = false)
        store.debitCards.insert(off)
        store.addWallet("bank", "1000")
        store.addWallet("cash", "10")
        coEvery { repository.getById("r1") } returns rent.copy(debitCardId = "visa")
        viewModel.start("r1")
        advanceUntilIdle()
        assertThat(state.debitCard).isEqualTo(off)
        assertThat(state.debitCardChoices).containsExactly(off)
        assertThat(viewModel.hasChanges.first()).isFalse()

        viewModel.onPaidWith(bank, null)
        assertThat(state.debitCard).isNull()
        assertThat(state.debitCardChoices).isEmpty()
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.update(match { it.debitCardId == null }) }
    }
}
