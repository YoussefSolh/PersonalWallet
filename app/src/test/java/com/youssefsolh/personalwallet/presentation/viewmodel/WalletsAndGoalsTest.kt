package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.DebitCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.goals.GoalTestData
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal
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

/** Which forms offer savings goals next to the everyday wallets, and which ones don't. */
@OptIn(ExperimentalCoroutinesApi::class)
class WalletsAndGoalsTest {

    private val testDispatcher = StandardTestDispatcher()
    private val data = GoalTestData()
    private val store = data.store
    private val getWallets = GetAllWalletsUseCase(store.walletRepository)
    private val cards = DebitCardsUseCase(store.debitCards, store.walletRepository, store.runner)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        // The goals are older, so a list that forgets to sort them out starts with one
        data.goal("Trip", saved = "10")
        data.goal("Done")
        data.everyday("cash", "100")
        data.everyday("bank", "100")
    }

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `a transfer offers goals after the everyday wallets, but not finished ones`() = runTest(testDispatcher) {
        data.goals.finish("Done", null).getOrThrow()
        val viewModel = AddTransactionViewModel(
            mockk(), mockk(), getWallets, mockk(), mockk(), mockk(),
            mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
            mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
            store.currencyRepository, SavedEntries(), mockk(), FakeDebitCards(), noSharing()
        )
        viewModel.start("cash", TransactionType.TRANSFER)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.sourceWallets.map { it.id }).containsExactly("cash", "bank", "Trip").inOrder()
        assertThat(state.otherWallets.map { it.id }).containsExactly("bank", "Trip").inOrder()
    }

    @Test
    fun `a recurring entry offers goals for a transfer only`() = runTest(testDispatcher) {
        val getCategories: GetCategoriesUseCase = mockk()
        coEvery { getCategories(any()) } returns flowOf(emptyList())
        val viewModel = EditRecurringViewModel(
            store.recurringRepository, getCategories, getWallets, cards, data.saveRecurring, data.addDue, FakeReminderStore(), SavedEntries()
        )
        viewModel.start(null)
        advanceUntilIdle()
        fun state() = viewModel.uiState.value

        assertThat(state().wallet?.id).isEqualTo("cash")
        assertThat(state().walletChoices.map { it.id }).containsExactly("cash", "bank")

        viewModel.onTypeSelected(TransactionType.TRANSFER)
        assertThat(state().otherWallets.map { it.id }).containsExactly("bank", "Trip", "Done")
        // From a goal regularly into a wallet is possible, but not as income or spending
        viewModel.onPaidWith(store.wallets.getValue("Trip"), null)
        viewModel.onTypeSelected(TransactionType.EXPENSE)
        assertThat(state().wallet?.id).isEqualTo("cash")
        viewModel.onPaidWith(store.wallets.getValue("bank"), null)
        viewModel.onTypeSelected(TransactionType.INCOME)
        assertThat(state().wallet?.id).isEqualTo("bank")
    }

    @Test
    fun `a rule that fills a goal opens with it, also when it is finished`() = runTest(testDispatcher) {
        store.recurringRepository.insert(
            RecurringTransaction(
                id = "r", amount = BigDecimal("5"), type = TransactionType.TRANSFER, description = "",
                categoryId = SystemCategories.TRANSFER, fromWalletId = "cash", toWalletId = "Done",
                frequency = RecurrenceFrequency.MONTHLY, startDate = Long.MAX_VALUE / 2
            )
        )
        data.goals.finish("Done", null).getOrThrow()
        val viewModel = EditRecurringViewModel(
            store.recurringRepository, mockk(), getWallets, cards, data.saveRecurring, data.addDue, FakeReminderStore(), SavedEntries()
        )
        viewModel.start("r")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.destination?.id).isEqualTo("Done")
        assertThat(state.isPaused).isTrue()
        assertThat(state.otherWallets.map { it.id }).containsExactly("bank", "Trip")
    }

    @Test
    fun `money for or from a person goes through an everyday wallet`() = runTest(testDispatcher) {
        val form = EditPersonDebtViewModel(store.personDebtRepository, store.currencyRepository, getWallets, mockk(), data.addCurrency, mockk())
        form.start(null)
        store.personDebtRepository.insertDebt(PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal("5"), "USD", date = 1L))
        val debt = PersonDebtViewModel(store.personDebtRepository, store.currencyRepository, getWallets, mockk(), SavedEntries(), noSharing())
        debt.start("d")
        advanceUntilIdle()

        assertThat(form.uiState.value.wallets.map { it.id }).containsExactly("cash", "bank")
        assertThat(form.uiState.value.walletId).isEqualTo("cash")
        assertThat(debt.uiState.value.wallets.map { it.id }).containsExactly("cash", "bank")
    }
}
