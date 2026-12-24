package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.savedEntryText
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.LocaleRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class TransferViewModelTest {

    @get:Rule
    val locale = LocaleRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: TransferViewModel
    private val addTransactionUseCase: AddTransactionUseCase = mockk()
    private val getAllWalletsUseCase: GetAllWalletsUseCase = mockk()
    private val currencyRepository: CurrencyRepository = mockk()

    private val everyday = Wallet(id = "w1", name = "Everyday", balance = BigDecimal("500.00"), currency = "USD", currencySymbol = "$")
    private val cash = Wallet(id = "w2", name = "Cash", balance = BigDecimal("80.00"), currency = "USD", currencySymbol = "$")
    private val savings = Wallet(id = "w3", name = "Savings", balance = BigDecimal("900.00"), currency = "EUR", currencySymbol = "€")

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"))

    private val wallets = MutableStateFlow(listOf(everyday, cash, savings))
    private val saved = slot<Transaction>()
    private val savedEntries = SavedEntries()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        coEvery { getAllWalletsUseCase() } returns wallets
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, eur))
        coEvery { addTransactionUseCase(capture(saved)) } returns Result.success(Unit)
        viewModel = TransferViewModel(addTransactionUseCase, getAllWalletsUseCase, currencyRepository, savedEntries)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

    private fun start(from: String? = "w1") {
        viewModel.start(from)
        idle()
    }

    @Test
    fun `the wallet the screen was opened from is the source`() = runTest {
        assertThat(viewModel.uiState.value.isLoading).isTrue()

        start()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.fromWallet).isEqualTo(everyday)
        assertThat(state.toWallet).isNull()
        assertThat(state.destinationChoices).containsExactly(cash, savings).inOrder()
    }

    @Test
    fun `without a starting wallet the source has to be chosen`() = runTest {
        start(from = null)
        viewModel.onAmountChanged("10")

        viewModel.save()

        val state = viewModel.uiState.value
        assertThat(state.fromError).isEqualTo(UiText.Resource(R.string.error_source_required))
        assertThat(state.toError).isEqualTo(UiText.Resource(R.string.error_destination_required))
        coVerify(exactly = 0) { addTransactionUseCase(any()) }

        viewModel.onFromWalletSelected(everyday)
        viewModel.onToWalletSelected(cash)
        assertThat(viewModel.uiState.value.fromError).isNull()
        assertThat(viewModel.uiState.value.toError).isNull()
    }

    @Test
    fun `a second tap on save after it worked does not transfer again`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("25")
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()

        // The screen is closing, but the button can still be hit
        viewModel.save()
        idle()

        coVerify(exactly = 1) { addTransactionUseCase(any()) }
    }

    @Test
    fun `a transfer within one currency is saved without a separate received amount`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("25,5")
        viewModel.onDescriptionChanged("  Pocket money ")
        assertThat(viewModel.uiState.value.isCrossCurrency).isFalse()

        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.isSaved).isTrue()
        with(saved.captured) {
            assertThat(type).isEqualTo(TransactionType.TRANSFER)
            assertThat(categoryId).isEqualTo(SystemCategories.TRANSFER)
            assertThat(amount).isEqualTo(BigDecimal("25.50"))
            assertThat(fromWalletId).isEqualTo("w1")
            assertThat(toWalletId).isEqualTo("w2")
            assertThat(description).isEqualTo("Pocket money")
            assertThat(isDebt).isFalse()
            assertThat(destinationAmount).isNull()
        }
    }

    @Test
    fun `the description is optional for an ordinary transfer`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("10")

        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.descriptionError).isNull()
        assertThat(saved.captured.description).isEmpty()
        // The app says what it was, and can take it back
        val notice = savedEntries.notice.value!!
        assertThat(notice.entry).isEqualTo(SavedEntry(saved.captured))
        assertThat(notice.text).isEqualTo(savedEntryText(saved.captured, null, everyday, cash))
    }

    @Test
    fun `a debt needs a description`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("10")
        viewModel.onDebtToggled(true)

        viewModel.save()
        assertThat(viewModel.uiState.value.descriptionError)
            .isEqualTo(UiText.Resource(R.string.error_description_required))
        coVerify(exactly = 0) { addTransactionUseCase(any()) }

        viewModel.onDescriptionChanged("Lent to Sam")
        viewModel.save()
        idle()

        assertThat(saved.captured.isDebt).isTrue()
        assertThat(saved.captured.debtSettled).isFalse()
        assertThat(saved.captured.description).isEqualTo("Lent to Sam")
    }

    @Test
    fun `between currencies the amount received follows the saved rate`() = runTest {
        start()
        viewModel.onToWalletSelected(savings)
        viewModel.onAmountChanged("100")

        val state = viewModel.uiState.value
        assertThat(state.isCrossCurrency).isTrue()
        assertThat(state.convertedAmount).isEqualTo(BigDecimal("92.00"))
        assertThat(state.received).isEqualTo("92.00")

        viewModel.onAmountChanged("200")
        assertThat(viewModel.uiState.value.received).isEqualTo("184.00")

        viewModel.save()
        idle()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("200.00"))
        assertThat(saved.captured.destinationAmount).isEqualTo(BigDecimal("184.00"))
    }

    @Test
    fun `converting back uses the rate the other way round`() = runTest {
        start(from = "w3")
        viewModel.onToWalletSelected(everyday)
        viewModel.onAmountChanged("92")

        assertThat(viewModel.uiState.value.convertedAmount).isEqualTo(BigDecimal("100.00"))
    }

    @Test
    fun `what the user types as received is kept when the amount changes`() = runTest {
        start()
        viewModel.onToWalletSelected(savings)
        viewModel.onAmountChanged("100")

        viewModel.onReceivedChanged("90.5")
        viewModel.onAmountChanged("101")

        val state = viewModel.uiState.value
        assertThat(state.received).isEqualTo("90.5")
        assertThat(state.convertedAmount).isEqualTo(BigDecimal("92.92"))

        viewModel.save()
        idle()
        assertThat(saved.captured.destinationAmount).isEqualTo(BigDecimal("90.50"))
    }

    @Test
    fun `choosing another wallet goes back to the saved rate`() = runTest {
        start()
        viewModel.onToWalletSelected(savings)
        viewModel.onAmountChanged("100")
        viewModel.onReceivedChanged("90")

        viewModel.onToWalletSelected(cash)
        viewModel.onToWalletSelected(savings)

        assertThat(viewModel.uiState.value.received).isEqualTo("92.00")
    }

    @Test
    fun `an emptied or invalid received amount is reported and nothing is saved`() = runTest {
        start()
        viewModel.onToWalletSelected(savings)
        viewModel.onAmountChanged("100")

        viewModel.onReceivedChanged("")
        viewModel.save()
        assertThat(viewModel.uiState.value.receivedError).isEqualTo(UiText.Resource(R.string.error_amount_required))

        viewModel.onReceivedChanged("abc")
        assertThat(viewModel.uiState.value.receivedError).isNull()
        viewModel.save()
        assertThat(viewModel.uiState.value.receivedError).isEqualTo(UiText.Resource(R.string.error_amount_not_a_number, listOf("1,250.50")))

        idle()
        coVerify(exactly = 0) { addTransactionUseCase(any()) }
    }

    @Test
    fun `with no amount yet only the amount is reported missing`() = runTest {
        start()
        viewModel.onToWalletSelected(savings)

        viewModel.save()

        val state = viewModel.uiState.value
        assertThat(state.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))
        assertThat(state.receivedError).isNull()
    }

    @Test
    fun `without a saved rate the amount received has to be typed`() = runTest {
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd))
        start()
        viewModel.onToWalletSelected(savings)
        viewModel.onAmountChanged("100")

        assertThat(viewModel.uiState.value.convertedAmount).isNull()
        assertThat(viewModel.uiState.value.received).isEmpty()
        viewModel.save()
        assertThat(viewModel.uiState.value.receivedError).isEqualTo(UiText.Resource(R.string.error_amount_required))

        viewModel.onReceivedChanged("93")
        viewModel.save()
        idle()
        assertThat(saved.captured.destinationAmount).isEqualTo(BigDecimal("93.00"))
    }

    @Test
    fun `choosing the destination as the source swaps the two`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)

        viewModel.onFromWalletSelected(cash)

        val state = viewModel.uiState.value
        assertThat(state.fromWallet).isEqualTo(cash)
        assertThat(state.toWallet).isEqualTo(everyday)
    }

    @Test
    fun `more than the balance is pointed out but allowed`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)

        viewModel.onAmountChanged("500")
        assertThat(viewModel.uiState.value.overdraws).isFalse()
        viewModel.onAmountChanged("500.01")
        assertThat(viewModel.uiState.value.overdraws).isTrue()

        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("500.01"))
    }

    @Test
    fun `a fee is saved next to the transfer`() = runTest {
        val fee = slot<BigDecimal>()
        coEvery { addTransactionUseCase(capture(saved), capture(fee)) } returns Result.success(Unit)
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("498")

        viewModel.onFeeChanged("2,5")
        assertThat(viewModel.uiState.value.overdraws).isTrue()
        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("498.00"))
        assertThat(fee.captured).isEqualTo(BigDecimal("2.50"))
    }

    @Test
    fun `a fee that is no amount is reported, one of zero is none`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("10")
        viewModel.onFeeChanged("abc")
        viewModel.save()
        assertThat(viewModel.uiState.value.feeError).isEqualTo(UiText.Resource(R.string.error_amount_not_a_number, listOf("1,250.50")))
        coVerify(exactly = 0) { addTransactionUseCase(any(), any()) }

        viewModel.onFeeChanged("0")
        assertThat(viewModel.uiState.value.feeError).isNull()
        viewModel.save()
        idle()
        coVerify(exactly = 1) { addTransactionUseCase(any(), null) }
    }

    @Test
    fun `a savings goal pays no fee, even if one was typed before it was chosen`() = runTest {
        val goal = Wallet(id = "g", name = "Trip", balance = BigDecimal("50.00"), currency = "USD", kind = WalletKind.SAVINGS)
        wallets.value += goal
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("10")
        viewModel.onFeeChanged("1")
        viewModel.onFromWalletSelected(goal)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { addTransactionUseCase(any(), null) }
    }

    @Test
    fun `balances stay current while the form is open`() = runTest {
        start()
        viewModel.onAmountChanged("450")
        assertThat(viewModel.uiState.value.overdraws).isFalse()

        wallets.value = listOf(everyday.copy(balance = BigDecimal("400.00")), cash, savings)
        idle()

        assertThat(viewModel.uiState.value.fromWallet?.balance).isEqualTo(BigDecimal("400.00"))
        assertThat(viewModel.uiState.value.overdraws).isTrue()
    }

    @Test
    fun `an amount that is not valid is reported next to the field`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)

        viewModel.onAmountChanged("0")
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(UiText.Resource(R.string.error_amount_not_positive))

        viewModel.onAmountChanged("1.2345")
        assertThat(viewModel.uiState.value.amountError).isNull()
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(UiText.Resource(R.string.error_amount_too_many_decimals, listOf("1,250.50")))
    }

    @Test
    fun `a refused transfer explains why and keeps the form`() = runTest {
        coEvery { addTransactionUseCase(any()) } returns Result.failure(DomainException(DomainError.WALLET_NOT_FOUND))
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("10")

        viewModel.save()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isSaved).isFalse()
        assertThat(state.isSaving).isFalse()
        assertThat(state.amount).isEqualTo("10")
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))

        viewModel.clearMessage()
        assertThat(viewModel.uiState.value.message).isNull()
    }

    @Test
    fun `an unexpected failure shows a general message, never the exception's text`() = runTest {
        coEvery { addTransactionUseCase(any()) } returns Result.failure(IllegalStateException("SQLITE_BUSY"))
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("10")

        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.transfer_failed))
    }

    @Test
    fun `wallets that cannot be loaded show an error instead of an empty form`() = runTest {
        coEvery { getAllWalletsUseCase() } returns flow { throw IllegalStateException("boom") }

        start()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.error_generic))
    }

    @Test
    fun `a second tap while saving does not transfer twice`() = runTest {
        start()
        viewModel.onToWalletSelected(cash)
        viewModel.onAmountChanged("10")

        viewModel.save()
        viewModel.save()
        idle()

        coVerify(exactly = 1) { addTransactionUseCase(any()) }
    }

    @Test
    fun `each of the two amounts has the decimals of its own currency`() = runTest {
        val yen = everyday.copy(id = "yen", name = "Yen", currency = "JPY", currencySymbol = "¥", currencyDecimals = 0)
        val dinar = everyday.copy(id = "dinar", name = "Dinar", currency = "KWD", currencySymbol = "KD", currencyDecimals = 3)
        val jpy = Currency(code = "JPY", name = "Yen", symbol = "¥", exchangeRateToDefault = BigDecimal("150"), decimals = 0)
        val kwd = Currency(code = "KWD", name = "Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal("0.3"), decimals = 3)
        wallets.value = listOf(yen, dinar)
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, jpy, kwd))
        start(from = "yen")
        viewModel.onToWalletSelected(dinar)

        viewModel.onAmountChanged("1000.5")
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError)
            .isEqualTo(UiText.Resource(R.string.error_amount_whole_only, listOf("1,250")))

        viewModel.onAmountChanged("1000")
        assertThat(viewModel.uiState.value.received).isEqualTo("2.000")
        viewModel.onReceivedChanged("1.985")
        viewModel.save()
        idle()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("1000"))
        assertThat(saved.captured.destinationAmount).isEqualTo(BigDecimal("1.985"))
    }
}
