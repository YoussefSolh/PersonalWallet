package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.GetActiveDebtsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SettleDebtUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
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
class DebtViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val getActiveDebtsUseCase: GetActiveDebtsUseCase = mockk()
    private val settleDebtUseCase: SettleDebtUseCase = mockk()
    private val getAllWalletsUseCase: GetAllWalletsUseCase = mockk()
    private lateinit var viewModel: DebtViewModel

    private val everyday = Wallet(id = "w1", name = "Everyday", balance = BigDecimal("500.00"), currency = "USD", currencySymbol = "$")
    private val cash = Wallet(id = "w2", name = "Cash", balance = BigDecimal("80.00"), currency = "USD", currencySymbol = "$")
    private val travel = Wallet(id = "w3", name = "Travel", balance = BigDecimal("900.00"), currency = "EUR", currencySymbol = "€")

    private val lentToSam = debt("d1", "60.00", from = "w1", to = "w2")
    private val flight = debt("d2", "250.00", from = "w1", to = "w3", destinationAmount = "230.00")

    private val debts = MutableStateFlow(listOf(lentToSam, flight))
    private val wallets = MutableStateFlow(listOf(everyday, cash, travel))

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        coEvery { getActiveDebtsUseCase() } returns debts
        coEvery { getAllWalletsUseCase() } returns wallets
        coEvery { settleDebtUseCase(any()) } returns Result.success(Unit)
        viewModel = DebtViewModel(getActiveDebtsUseCase, settleDebtUseCase, getAllWalletsUseCase)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun debt(id: String, amount: String, from: String, to: String, destinationAmount: String? = null) = Transaction(
        id = id,
        amount = BigDecimal(amount),
        type = TransactionType.TRANSFER,
        description = id,
        categoryId = SystemCategories.TRANSFER,
        fromWalletId = from,
        toWalletId = to,
        isDebt = true,
        timestamp = 1_000,
        destinationAmount = destinationAmount?.let { BigDecimal(it) }
    )

    private val state get() = viewModel.uiState.value

    @Test
    fun `it starts out loading`() {
        assertThat(state.isLoading).isTrue()
        assertThat(state.debts).isEmpty()
    }

    @Test
    fun `each open debt comes with its two wallets`() = runTest(testDispatcher) {
        advanceUntilIdle()

        assertThat(state.isLoading).isFalse()
        assertThat(state.loadError).isNull()
        assertThat(state.debts.map { it.debt.id }).containsExactly("d1", "d2").inOrder()
        assertThat(state.debts[0].fromWallet).isEqualTo(everyday)
        assertThat(state.debts[0].toWallet).isEqualTo(cash)
        assertThat(state.debts[1].toWallet).isEqualTo(travel)
    }

    @Test
    fun `what goes back is what arrived, in the receiving wallet's currency`() = runTest(testDispatcher) {
        advanceUntilIdle()

        val (sameCurrency, crossCurrency) = state.debts
        assertThat(sameCurrency.isCrossCurrency).isFalse()
        assertThat(sameCurrency.amountToReturn).isEqualTo(BigDecimal("60.00"))
        assertThat(crossCurrency.isCrossCurrency).isTrue()
        assertThat(crossCurrency.amountToReturn).isEqualTo(BigDecimal("230.00"))
    }

    @Test
    fun `a debt keeps its place when one of its wallets was deleted`() = runTest(testDispatcher) {
        wallets.value = listOf(everyday, travel)
        advanceUntilIdle()

        val row = state.debts.first { it.debt.id == "d1" }
        assertThat(row.fromWallet).isEqualTo(everyday)
        assertThat(row.toWallet).isNull()
        assertThat(row.isCrossCurrency).isFalse()
    }

    @Test
    fun `once the receiving wallet is deleted, what goes back is what the other one gets`() = runTest(testDispatcher) {
        wallets.value = listOf(everyday, cash)
        advanceUntilIdle()

        val row = state.debts.first { it.debt.id == "d2" }
        assertThat(row.toWallet).isNull()
        // Not 230.00, which were euros
        assertThat(row.amountToReturn).isEqualTo(BigDecimal("250.00"))
        assertThat(row.returnUnit).isEqualTo(everyday.unit)
    }

    @Test
    fun `the list follows the debts and the wallets as they change`() = runTest(testDispatcher) {
        advanceUntilIdle()

        debts.value = listOf(flight)
        wallets.value = listOf(everyday, cash, travel.copy(name = "Holiday"))
        advanceUntilIdle()

        assertThat(state.debts.map { it.debt.id }).containsExactly("d2")
        assertThat(state.debts.single().toWallet?.name).isEqualTo("Holiday")
    }

    @Test
    fun `a failed load shows a message, and trying again recovers`() = runTest(testDispatcher) {
        coEvery { getActiveDebtsUseCase() } returns flow<List<Transaction>> { throw IllegalStateException("db") }
        viewModel = DebtViewModel(getActiveDebtsUseCase, settleDebtUseCase, getAllWalletsUseCase)
        advanceUntilIdle()

        assertThat(state.isLoading).isFalse()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.debts_load_failed))

        coEvery { getActiveDebtsUseCase() } returns debts
        viewModel.retry()
        assertThat(state.isLoading).isTrue()
        assertThat(state.loadError).isNull()
        advanceUntilIdle()

        assertThat(state.isLoading).isFalse()
        assertThat(state.debts).hasSize(2)
    }

    @Test
    fun `settling passes the debt on and says so`() = runTest(testDispatcher) {
        advanceUntilIdle()

        viewModel.settle("d2")
        assertThat(state.settlingId).isEqualTo("d2")
        advanceUntilIdle()

        coVerify(exactly = 1) { settleDebtUseCase(flight) }
        assertThat(state.settlingId).isNull()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.debts_settled))

        viewModel.clearMessage()
        assertThat(state.message).isNull()
    }

    @Test
    fun `a second tap while one debt is being settled does nothing`() = runTest(testDispatcher) {
        val inFlight = CompletableDeferred<Result<Unit>>()
        coEvery { settleDebtUseCase(lentToSam) } coAnswers { inFlight.await() }
        advanceUntilIdle()

        viewModel.settle("d1")
        advanceUntilIdle()
        viewModel.settle("d1")
        viewModel.settle("d2")
        advanceUntilIdle()

        assertThat(state.settlingId).isEqualTo("d1")
        coVerify(exactly = 1) { settleDebtUseCase(any()) }

        inFlight.complete(Result.success(Unit))
        advanceUntilIdle()
        assertThat(state.settlingId).isNull()
    }

    @Test
    fun `a debt that is no longer in the list is not settled`() = runTest(testDispatcher) {
        advanceUntilIdle()

        viewModel.settle("gone")
        advanceUntilIdle()

        assertThat(state.settlingId).isNull()
        assertThat(state.message).isNull()
        coVerify(exactly = 0) { settleDebtUseCase(any()) }
    }

    @Test
    fun `a failed settlement says why when the reason is known`() = runTest(testDispatcher) {
        coEvery { settleDebtUseCase(any()) } returns Result.failure(DomainException(DomainError.WALLET_NOT_FOUND))
        advanceUntilIdle()

        viewModel.settle("d1")
        advanceUntilIdle()

        assertThat(state.settlingId).isNull()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))
    }

    @Test
    fun `any other failed settlement gets the screen's own message, never the exception's`() = runTest(testDispatcher) {
        coEvery { settleDebtUseCase(any()) } returns Result.failure(IllegalStateException("SQLITE_CONSTRAINT"))
        advanceUntilIdle()

        viewModel.settle("d1")
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.debts_settle_failed))
    }
}
