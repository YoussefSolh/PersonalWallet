package com.youssefsolh.personalwallet.presentation.goals

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.savedEntryText
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
class GoalMoneyViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val data = GoalTestData()
    private val store = data.store
    private val now = System.currentTimeMillis()
    private val savedEntries = SavedEntries()
    private val viewModel = GoalMoneyViewModel(
        data.observe, store.walletRepository, store.transactionRepository, store.currencyRepository, data.goals,
        data.saveRecurring, data.addDue, savedEntries
    )
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        data.everyday("cash", "500")
        data.everyday("euros", "500", "EUR")
    }

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun wallet(id: String) = store.wallets.getValue(id)

    @Test
    fun `the wallet used last and the part of the plan are filled in`() = runTest(testDispatcher) {
        // The whole amount within a few days is one step
        data.goal("Trip", target = "90", date = now + GoalTestData.DAY, created = now)
        data.pastTransfer("t", from = "euros", to = "Trip", amount = "5")
        data.pastTransfer("older", from = "cash", to = "Trip", amount = "5")
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()

        assertThat(state.wallet?.id).isEqualTo("euros")
        assertThat(state.wallets.map { it.id }).containsExactly("cash", "euros")
        // 90 dollars are 45 euros
        assertThat(state.transfer.amount).isEqualTo("45.00")
        assertThat(state.transfer.received).isEqualTo("90.00")

        viewModel.onWalletSelected(wallet("cash"))
        assertThat(state.transfer.amount).isEqualTo("90.00")
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.isSaved).isTrue()
        assertThat(data.balance("Trip").compareTo(BigDecimal("90"))).isEqualTo(0)
        assertThat(data.balance("cash").compareTo(BigDecimal("410"))).isEqualTo(0)

        // The app says where the money went, and can take it back
        val notice = savedEntries.notice.value!!
        val transfer = store.transactions.getValue(notice.entry!!.transaction.id)
        assertThat(notice.text).isEqualTo(savedEntryText(transfer, null, wallet("cash"), wallet("Trip")))
    }

    @Test
    fun `the amount offered has as many decimals as the currency of the wallet`() = runTest(testDispatcher) {
        data.everyday("yen", "50000", "JPY")
        data.everyday("dinars", "500", "KWD")
        // One tenth of a cent too much, from before the currency had two decimals
        data.goal("Trip", target = "90.001", date = now + GoalTestData.DAY, created = now)
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        viewModel.onWalletSelected(wallet("yen"))
        assertThat(state.transfer.amount).isEqualTo("9000")
        viewModel.onWalletSelected(wallet("dinars"))
        assertThat(state.transfer.amount).isEqualTo("22.500")
        viewModel.onWalletSelected(wallet("cash"))
        // Rounded up, so that the goal is reached
        assertThat(state.transfer.amount).isEqualTo("90.01")
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.isSaved).isTrue()
        assertThat(data.observe().first().open.single().isReached).isTrue()
    }

    @Test
    fun `an amount the user has typed stays when the wallet changes`() = runTest(testDispatcher) {
        data.goal("Trip", target = "90", date = now + GoalTestData.DAY, created = now)
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        viewModel.onAmountChanged("12")
        viewModel.onWalletSelected(wallet("euros"))
        assertThat(state.transfer.amount).isEqualTo("12")
        assertThat(state.transfer.received).isEqualTo("24.00")
        viewModel.onReceivedChanged("23.50")
        viewModel.save()
        advanceUntilIdle()

        assertThat(data.balance("Trip").compareTo(BigDecimal("23.5"))).isEqualTo(0)
        assertThat(data.balance("euros").compareTo(BigDecimal("488"))).isEqualTo(0)
    }

    @Test
    fun `a rate that was tapped stays when the amount is typed anew`() = runTest(testDispatcher) {
        data.goal("Trip")
        store.currencies["EUR"] = store.currencies.getValue("EUR").copy(secondRate = BigDecimal("0.25"))
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        viewModel.onWalletSelected(wallet("euros"))
        viewModel.onAmountChanged("10")
        viewModel.onReceivedChanged("40.00")
        viewModel.onAmountChanged("100")
        assertThat(state.transfer.received).isEqualTo("400.00")
        viewModel.onWalletSelected(wallet("cash"))
        viewModel.onWalletSelected(wallet("euros"))
        assertThat(state.transfer.received).isEqualTo("200.00")
    }

    @Test
    fun `without a date the amount of the last time is offered`() = runTest(testDispatcher) {
        data.goal("Trip")
        data.pastTransfer("t", from = "cash", to = "Trip", amount = "25")
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        assertThat(state.transfer.amount).isEqualTo("25.00")
        viewModel.onWalletSelected(wallet("euros"))
        assertThat(state.transfer.amount).isEmpty()
    }

    @Test
    fun `a new goal starts with the wallet that filled another one`() = runTest(testDispatcher) {
        data.goal("Trip")
        data.goal("Car")
        data.pastTransfer("t", from = "euros", to = "Car", amount = "25")
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        assertThat(state.wallet?.id).isEqualTo("euros")
    }

    @Test
    fun `more than the wallet holds is pointed out but allowed`() = runTest(testDispatcher) {
        data.goal("Trip")
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        viewModel.onAmountChanged("500.01")
        assertThat(state.transfer.overdraws).isTrue()
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.isSaved).isTrue()
    }

    @Test
    fun `no more can be taken out than there is`() = runTest(testDispatcher) {
        data.goal("Trip", saved = "80")
        viewModel.start("Trip", GoalMoneyMode.TAKE_OUT)
        advanceUntilIdle()
        assertThat(state.transfer.amount).isEmpty()
        viewModel.save()
        assertThat(state.transfer.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))
        viewModel.onAmountChanged("80.01")
        viewModel.save()
        assertThat(state.transfer.amountError).isEqualTo(UiText.Resource(R.string.error_goal_more_than_in_it))

        viewModel.onWalletSelected(wallet("euros"))
        viewModel.onAmountChanged("80")
        viewModel.save()
        advanceUntilIdle()
        assertThat(data.balance("Trip").signum()).isEqualTo(0)
        assertThat(data.balance("euros").compareTo(BigDecimal("540"))).isEqualTo(0)
    }

    @Test
    fun `a recurring transfer is set up with what is needed each time`() = runTest(testDispatcher) {
        data.goal("Trip", target = "100", date = PickerDates.endOfDay(PickerDates.toPickerMillis(now + 21 * GoalTestData.DAY)), created = now)
        viewModel.start("Trip", GoalMoneyMode.REGULARLY)
        advanceUntilIdle()
        // Once, because the date comes before the next month
        assertThat(state.frequency).isEqualTo(RecurrenceFrequency.MONTHLY)
        assertThat(state.transfer.amount).isEqualTo("100.00")
        viewModel.onFrequencySelected(RecurrenceFrequency.WEEKLY)
        // Today and three more times
        assertThat(state.transfer.amount).isEqualTo("25.00")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.isSaved).isTrue()
        with(store.recurring.values.single()) {
            assertThat(type).isEqualTo(TransactionType.TRANSFER)
            assertThat(categoryId).isEqualTo(SystemCategories.TRANSFER)
            assertThat(fromWalletId).isEqualTo("cash")
            assertThat(toWalletId).isEqualTo("Trip")
            assertThat(amount).isEqualTo(BigDecimal("25.00"))
            assertThat(frequency).isEqualTo(RecurrenceFrequency.WEEKLY)
            // The first one was due today and is in the history already
            assertThat(nextIndex).isEqualTo(1)
        }
        assertThat(data.balance("Trip").compareTo(BigDecimal("25"))).isEqualTo(0)
    }

    @Test
    fun `a first date can't be in the past`() = runTest(testDispatcher) {
        data.goal("Trip")
        viewModel.start("Trip", GoalMoneyMode.REGULARLY)
        advanceUntilIdle()
        viewModel.onAmountChanged("10")
        viewModel.onFirstDatePicked(PickerDates.toPickerMillis(now - GoalTestData.DAY))
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.firstDateError).isEqualTo(UiText.Resource(R.string.error_goal_first_date))
        assertThat(store.recurring).isEmpty()

        viewModel.onFirstDatePicked(PickerDates.toPickerMillis(now + GoalTestData.DAY))
        viewModel.save()
        advanceUntilIdle()
        assertThat(store.recurring).hasSize(1)
        assertThat(store.transactions).isEmpty()
    }

    @Test
    fun `without a rate a transfer needs the amount that arrived, and a recurring one is not possible`() = runTest(testDispatcher) {
        data.everyday("strange", "500", "XXX")
        data.goal("Trip", saved = "50")
        viewModel.start("Trip", GoalMoneyMode.TAKE_OUT)
        advanceUntilIdle()
        viewModel.onWalletSelected(wallet("strange"))
        viewModel.onAmountChanged("10")
        viewModel.save()
        assertThat(state.transfer.receivedError).isEqualTo(UiText.Resource(R.string.error_amount_required))
        viewModel.onReceivedChanged("3")
        viewModel.save()
        advanceUntilIdle()
        assertThat(data.balance("Trip").compareTo(BigDecimal("40"))).isEqualTo(0)
        assertThat(data.balance("strange").compareTo(BigDecimal("503"))).isEqualTo(0)

        val regular = GoalMoneyViewModel(
            data.observe, store.walletRepository, store.transactionRepository, store.currencyRepository, data.goals,
            data.saveRecurring, data.addDue, savedEntries
        )
        regular.start("Trip", GoalMoneyMode.REGULARLY)
        advanceUntilIdle()
        regular.onWalletSelected(wallet("strange"))
        regular.onAmountChanged("10")
        regular.save()
        advanceUntilIdle()
        assertThat(regular.uiState.value.walletError).isEqualTo(UiText.Resource(R.string.goal_regular_no_rate))
        assertThat(store.recurring).isEmpty()
    }

    @Test
    fun `without an everyday wallet there is nothing to choose`() = runTest(testDispatcher) {
        store.wallets.clear()
        data.goal("Trip")
        data.goal("Car")
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        assertThat(state.wallets).isEmpty()
        assertThat(state.wallet).isNull()
    }

    @Test
    fun `a goal that is gone is reported`() = runTest(testDispatcher) {
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        assertThat(state.transfer.loadError).isEqualTo(UiText.Resource(R.string.error_goal_not_found))
    }

    @Test
    fun `a failed transfer says so and keeps the form`() = runTest(testDispatcher) {
        data.goal("Trip")
        viewModel.start("Trip", GoalMoneyMode.PUT_ASIDE)
        advanceUntilIdle()
        viewModel.onAmountChanged("10")
        store.failNextWalletUpdate = true
        viewModel.save()
        advanceUntilIdle()
        assertThat(state.isSaved).isFalse()
        assertThat(state.transfer.isSaving).isFalse()
        assertThat(state.transfer.amount).isEqualTo("10")
        assertThat(state.transfer.message).isEqualTo(UiText.Resource(R.string.goal_money_failed))
    }
}
