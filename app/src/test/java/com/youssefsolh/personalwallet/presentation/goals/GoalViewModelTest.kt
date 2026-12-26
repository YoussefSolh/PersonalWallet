package com.youssefsolh.personalwallet.presentation.goals

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.SavedEntryNotice
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.nameText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class GoalViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val data = GoalTestData()
    private val store = data.store
    private val savedEntries = SavedEntries()
    private val viewModel = GoalViewModel(
        data.observe, store.walletRepository, data.list, store.recurringRepository, store.currencyRepository, data.goals, savedEntries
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

    /** The store does not tell about changes, so the test asks, as the screen does when it comes to the front. */
    private fun TestScope.show(id: String = "Trip") {
        viewModel.refresh(id)
        advanceUntilIdle()
    }

    private suspend fun rule(id: String, to: String) = store.recurringRepository.insert(
        RecurringTransaction(
            id = id, amount = BigDecimal("100"), type = TransactionType.TRANSFER, description = "",
            categoryId = SystemCategories.TRANSFER, fromWalletId = "cash", toWalletId = to,
            frequency = RecurrenceFrequency.MONTHLY, startDate = 1L
        )
    )

    @Test
    fun `the page shows the goal, its history from its own side, and what fills it`() = runTest(testDispatcher) {
        data.goal("Trip", target = "100")
        data.goals.putAside("Trip", "euros", BigDecimal("20")).getOrThrow()
        rule("mine", to = "Trip")
        rule("other", to = "euros")
        show()

        assertThat(state.isLoading).isFalse()
        assertThat(state.goal?.percent).isEqualTo(40)
        with(state.history.single().rows.single().item) {
            assertThat(isIncoming).isTrue()
            assertThat(amountInWallet.compareTo(BigDecimal("40"))).isEqualTo(0)
            assertThat(otherWalletName).isEqualTo("euros")
            assertThat(category?.id).isEqualTo(SystemCategories.TRANSFER)
        }
        assertThat(state.regularTransfers.single().rule.id).isEqualTo("mine")
        assertThat(state.regularTransfers.single().wallet?.id).isEqualTo("cash")
    }

    @Test
    fun `finishing asks where the money goes and offers the wallet used last`() = runTest(testDispatcher) {
        data.goal("Trip", saved = "60", target = "100")
        data.goals.putAside("Trip", "euros", BigDecimal("20")).getOrThrow()
        rule("mine", to = "Trip")
        show()
        assertThat(state.goal?.isReached).isTrue()
        viewModel.startFinishing()
        advanceUntilIdle()

        val closing = state.closing!!
        assertThat(closing.isDeletion).isFalse()
        assertThat(closing.needsWallet).isTrue()
        assertThat(closing.transfer.toWallet?.id).isEqualTo("euros")
        assertThat(closing.transfer.destinationChoices.map { it.id }).containsExactly("cash", "euros")
        assertThat(closing.asksWhatArrived).isTrue()
        assertThat(closing.transfer.received).isEqualTo("50.00")
        assertThat(state.hasRunningTransfer).isTrue()

        viewModel.onClosingReceivedChanged("49")
        viewModel.close()
        viewModel.close()
        advanceUntilIdle()
        assertThat(state.closing).isNull()
        show()

        assertThat(state.goal?.isFinished).isTrue()
        assertThat(state.hasRunningTransfer).isFalse()
        assertThat(state.history.flatMap { it.rows }).hasSize(2)
        assertThat(data.balance("euros").compareTo(BigDecimal("529"))).isEqualTo(0)
        assertThat(data.check().getOrThrow()).isEmpty()
    }

    @Test
    fun `everything is moved, also what has more decimals than the currency has now`() = runTest(testDispatcher) {
        data.goal("Trip", saved = "10.005")
        show()
        viewModel.startFinishing()
        advanceUntilIdle()
        viewModel.onClosingWalletSelected(store.wallets.getValue("euros"))
        assertThat(state.closing?.transfer?.received).isEqualTo("5.00")
        viewModel.close()
        advanceUntilIdle()
        assertThat(data.balance("Trip").signum()).isEqualTo(0)
        assertThat(data.balance("euros").compareTo(BigDecimal("505"))).isEqualTo(0)
        assertThat(data.check().getOrThrow()).isEmpty()
    }

    @Test
    fun `deleting closes the page`() = runTest(testDispatcher) {
        data.goal("Trip", saved = "340")
        val name = store.wallets.getValue("Trip").nameText
        show()
        viewModel.startDeleting()
        advanceUntilIdle()
        assertThat(state.closing?.isDeletion).isTrue()
        // Nothing was moved yet, so the first wallet is offered
        assertThat(state.closing?.transfer?.toWallet?.id).isEqualTo("cash")
        viewModel.close()
        advanceUntilIdle()

        assertThat(state.isDeleted).isTrue()
        assertThat(savedEntries.notice.value).isEqualTo(SavedEntryNotice(uiText(R.string.deleted_notice, name)))
        assertThat(data.balance("cash").compareTo(BigDecimal("840"))).isEqualTo(0)
        show()
        assertThat(state.loadError).isNull()
    }

    @Test
    fun `without a wallet to choose the money stays`() = runTest(testDispatcher) {
        store.wallets.clear()
        data.goal("Trip", saved = "340")
        show()
        viewModel.startDeleting()
        advanceUntilIdle()
        assertThat(state.closing?.hasNoWallet).isTrue()
        viewModel.close()
        advanceUntilIdle()
        assertThat(state.closing?.transfer?.toError).isEqualTo(UiText.Resource(R.string.error_wallet_required))
        assertThat(store.wallets.getValue("Trip").isDeleted).isFalse()

        viewModel.stopClosing()
        assertThat(state.closing).isNull()
    }

    @Test
    fun `money can go on into another goal`() = runTest(testDispatcher) {
        data.goal("Trip", saved = "340")
        data.goal("Car")
        show()
        viewModel.startFinishing()
        advanceUntilIdle()
        assertThat(state.closing!!.transfer.destinationChoices.map { it.id }).containsExactly("cash", "euros", "Car").inOrder()
        viewModel.onClosingWalletSelected(store.wallets.getValue("Car"))
        viewModel.close()
        advanceUntilIdle()
        assertThat(data.balance("Car").compareTo(BigDecimal("340"))).isEqualTo(0)
    }

    @Test
    fun `an empty goal is closed without asking for a wallet`() = runTest(testDispatcher) {
        data.goal("Trip")
        show()
        viewModel.startFinishing()
        advanceUntilIdle()
        assertThat(state.closing?.needsWallet).isFalse()
        viewModel.close()
        advanceUntilIdle()
        show()
        assertThat(state.goal?.isFinished).isTrue()
        assertThat(store.transactions).isEmpty()

        viewModel.reopen()
        advanceUntilIdle()
        show()
        assertThat(state.goal?.isFinished).isFalse()
    }

    @Test
    fun `what is booked while the question is open is moved as well`() = runTest(testDispatcher) {
        data.goal("Trip", saved = "100")
        show()
        viewModel.startFinishing()
        advanceUntilIdle()
        viewModel.onClosingWalletSelected(store.wallets.getValue("euros"))
        viewModel.onClosingReceivedChanged("48")
        data.goals.putAside("Trip", "cash", BigDecimal("20")).getOrThrow()
        show()

        // What was typed was meant for the amount from before
        assertThat(state.closing?.transfer?.amount).isEqualTo("120.00")
        assertThat(state.closing?.transfer?.received).isEqualTo("60.00")
        viewModel.close()
        advanceUntilIdle()
        assertThat(data.balance("euros").compareTo(BigDecimal("560"))).isEqualTo(0)
    }

    @Test
    fun `a failure leaves everything as it was`() = runTest(testDispatcher) {
        data.goal("Trip", saved = "100")
        show()
        viewModel.startDeleting()
        advanceUntilIdle()
        store.failNextWalletUpdate = true
        viewModel.close()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.goal_delete_failed))
        assertThat(state.isDeleted).isFalse()
        assertThat(state.isBusy).isFalse()
        assertThat(data.balance("Trip").compareTo(BigDecimal("100"))).isEqualTo(0)
    }

    @Test
    fun `a goal that does not exist is reported`() = runTest(testDispatcher) {
        show("nothing")
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.error_goal_not_found))
    }

    @Test
    fun `the list of goals can be loaded again after a failure`() = runTest(testDispatcher) {
        val failing: ObserveGoalsUseCase = mockk()
        every { failing(any(), any()) } returns flow { throw IllegalStateException("closed") }
        val list = GoalsViewModel(failing)
        assertThat(list.uiState.value.isLoading).isTrue()
        list.refresh()
        advanceUntilIdle()
        assertThat(list.uiState.value.loadError).isEqualTo(UiText.Resource(R.string.goals_load_failed))

        data.goal("Trip")
        coEvery { failing(any(), any()) } returns data.observe()
        list.refresh()
        advanceUntilIdle()
        assertThat(list.uiState.value.loadError).isNull()
        assertThat(list.uiState.value.overview.open.single().id).isEqualTo("Trip")
    }
}
