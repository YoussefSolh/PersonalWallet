package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.InterestTerms
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.EditWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetWalletByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletUse
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.presentation.accounts.AccountKind
import com.youssefsolh.personalwallet.presentation.cards.BillBefore
import com.youssefsolh.personalwallet.presentation.cards.CardForm
import com.youssefsolh.personalwallet.presentation.cards.OnBill
import com.youssefsolh.personalwallet.presentation.cards.withOtherSign
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.LocaleRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddWalletViewModelTest {

    @get:Rule
    val locale = LocaleRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: AddWalletViewModel
    private val createWalletUseCase: CreateWalletUseCase = mockk()
    private val getWalletByIdUseCase: GetWalletByIdUseCase = mockk()
    private val editWalletUseCase: EditWalletUseCase = mockk()
    private val currencyRepository: CurrencyRepository = mockk()
    private val addCurrency: AddCurrencyUseCase = mockk()
    private val getOnlineRate: GetOnlineRateUseCase = mockk()

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"))
    private val wallet = Wallet(id = "w1", name = "Bank", balance = BigDecimal("100.50"), currency = "EUR", currencySymbol = "€")

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, eur))
        coEvery { currencyRepository.getDefaultCurrencySync() } returns usd
        viewModel = AddWalletViewModel(
            createWalletUseCase, getWalletByIdUseCase, editWalletUseCase, currencyRepository, addCurrency, getOnlineRate
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

    @Test
    fun `a new wallet starts with the default currency selected`() = runTest {
        viewModel.start(null)
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isEditMode).isFalse()
        assertThat(state.isLoading).isFalse()
        assertThat(state.currencies).containsExactly(usd, eur).inOrder()
        assertThat(state.selectedCurrency).isEqualTo(usd)
    }

    @Test
    fun `a second tap on save after it worked does not create a second wallet`() = runTest {
        coEvery { createWalletUseCase("Cash", BigDecimal("5.00"), "USD") } returns Unit
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Cash")
        viewModel.onBalanceChanged("5")
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()

        // The screen is closing, but the button can still be hit
        viewModel.save()
        idle()

        coVerify(exactly = 1) { createWalletUseCase(any(), any(), any()) }
    }

    @Test
    fun `create passes the exact amount`() = runTest {
        coEvery { createWalletUseCase("Cash", BigDecimal("0.10"), "USD") } returns Unit
        viewModel.start(null)
        idle()

        viewModel.onNameChanged("  Cash ")
        viewModel.onBalanceChanged("0.10")
        viewModel.save()
        idle()

        coVerify(exactly = 1) { createWalletUseCase("Cash", BigDecimal("0.10"), "USD") }
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(viewModel.uiState.value.isSaving).isFalse()
    }

    @Test
    fun `a new wallet with no balance typed starts at zero`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()

        viewModel.onNameChanged("Cash")
        viewModel.save()
        idle()

        coVerify { createWalletUseCase("Cash", BigDecimal("0.00"), "USD") }
    }

    @Test
    fun `a negative starting balance is accepted`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()

        viewModel.onNameChanged("Credit card")
        viewModel.onBalanceChanged("-250,75")
        viewModel.onCurrencyChosen(CurrencyCatalog.describe(eur))
        viewModel.save()
        idle()

        coVerify { createWalletUseCase("Credit card", BigDecimal("-250.75"), "EUR") }
    }

    @Test
    fun `problems are reported per field and nothing is saved`() = runTest {
        viewModel.start(null)
        idle()

        viewModel.onNameChanged(" ")
        viewModel.onBalanceChanged("12x")
        viewModel.save()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.nameError).isEqualTo(UiText.Resource(R.string.error_wallet_name_required))
        assertThat(state.balanceError).isEqualTo(UiText.Resource(R.string.error_amount_not_a_number, listOf("1,250.50")))
        assertThat(state.currencyError).isNull()
        assertThat(state.isSaved).isFalse()
        coVerify(exactly = 0) { createWalletUseCase(any(), any(), any()) }
    }

    @Test
    fun `a one-letter name is too short`() = runTest {
        viewModel.start(null)
        idle()

        viewModel.onNameChanged("A")
        viewModel.save()

        assertThat(viewModel.uiState.value.nameError).isEqualTo(UiText.Resource(R.string.error_wallet_name_short, listOf(2)))
    }

    @Test
    fun `typing in a field clears its error`() = runTest {
        viewModel.start(null)
        idle()
        viewModel.save()
        assertThat(viewModel.uiState.value.nameError).isNotNull()

        viewModel.onNameChanged("Cash")

        assertThat(viewModel.uiState.value.nameError).isNull()
    }

    @Test
    fun `a failed create shows a message and keeps the form`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any()) } throws IllegalStateException("disk full")
        viewModel.start(null)
        idle()

        viewModel.onNameChanged("Cash")
        viewModel.save()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isSaved).isFalse()
        assertThat(state.isSaving).isFalse()
        assertThat(state.name).isEqualTo("Cash")
        // The exception's own text is never shown
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.wallet_save_failed))
    }

    @Test
    fun `editing fills the form from the stored wallet`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns true

        viewModel.start("w1")
        assertThat(viewModel.uiState.value.isLoading).isTrue()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isEditMode).isTrue()
        assertThat(state.isLoading).isFalse()
        assertThat(state.name).isEqualTo("Bank")
        assertThat(state.balance).isEqualTo("100.50")
        assertThat(state.selectedCurrency).isEqualTo(eur)
        assertThat(state.currencyLocked).isTrue()
    }

    @Test
    fun `saving an edit goes through the edit use case`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns false
        coEvery { editWalletUseCase("w1", "Main bank", BigDecimal("80.00"), "EUR", true) } returns Result.success(Unit)
        viewModel.start("w1")
        idle()

        viewModel.onNameChanged("Main bank")
        viewModel.onBalanceChanged("80")
        viewModel.save()
        idle()

        coVerify(exactly = 1) { editWalletUseCase("w1", "Main bank", BigDecimal("80.00"), "EUR", true) }
        coVerify(exactly = 0) { createWalletUseCase(any(), any(), any()) }
        assertThat(viewModel.uiState.value.isSaved).isTrue()
    }

    @Test
    fun `whether a wallet counts in the total is saved with it`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()
        assertThat(viewModel.uiState.value.isInTotal).isTrue()

        viewModel.onNameChanged("Shop till")
        viewModel.onInTotalChanged(false)
        viewModel.save()
        idle()

        coVerify(exactly = 1) { createWalletUseCase("Shop till", BigDecimal("0.00"), "USD", false) }
    }

    @Test
    fun `a wallet that does not count in the total can be counted again`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet.copy(isInTotal = false)
        coEvery { editWalletUseCase.hasTransactions("w1") } returns true
        coEvery { editWalletUseCase(any(), any(), any(), any(), any()) } returns Result.success(Unit)
        viewModel.start("w1")
        idle()
        assertThat(viewModel.uiState.value.isInTotal).isFalse()

        viewModel.onInTotalChanged(true)
        viewModel.save()
        idle()

        coVerify(exactly = 1) { editWalletUseCase("w1", "Bank", null, "EUR", true) }
    }

    @Test
    fun `clearing the balance of an existing wallet is an error, not zero`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns false
        viewModel.start("w1")
        idle()

        viewModel.onBalanceChanged("")
        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.balanceError).isEqualTo(UiText.Resource(R.string.error_amount_required))
        coVerify(exactly = 0) { editWalletUseCase(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a refused edit shows the reason`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns false
        coEvery { editWalletUseCase(any(), any(), any(), any(), any()) } returns
            Result.failure(DomainException(DomainError.WALLET_CURRENCY_LOCKED))
        viewModel.start("w1")
        idle()

        viewModel.save()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isSaved).isFalse()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_wallet_currency_locked))

        viewModel.clearMessage()
        assertThat(viewModel.uiState.value.message).isNull()
    }

    @Test
    fun `a wallet that no longer exists shows an error instead of the form`() = runTest {
        coEvery { getWalletByIdUseCase("gone") } returns null

        viewModel.start("gone")
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))
    }

    @Test
    fun `start is only acted on once`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns false
        viewModel.start("w1")
        idle()
        viewModel.onNameChanged("Typed by the user")

        viewModel.start("w1")
        idle()

        assertThat(viewModel.uiState.value.name).isEqualTo("Typed by the user")
        coVerify(exactly = 1) { getWalletByIdUseCase("w1") }
    }

    @Test
    fun `renaming a wallet leaves its balance alone`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns true
        coEvery { editWalletUseCase(any(), any(), any(), any(), any()) } returns Result.success(Unit)
        viewModel.start("w1")
        idle()

        viewModel.onNameChanged("Main bank")
        viewModel.save()
        idle()

        coVerify(exactly = 1) { editWalletUseCase("w1", "Main bank", null, "EUR", true) }
    }

    @Test
    fun `the balance has as many decimals as the chosen currency`() = runTest {
        val kwd = Currency(code = "KWD", name = "Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal("0.3"), decimals = 3)
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, kwd))
        coEvery { createWalletUseCase(any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Dinars")
        viewModel.onBalanceChanged("12.345")
        viewModel.save()
        assertThat(viewModel.uiState.value.balanceError)
            .isEqualTo(UiText.Resource(R.string.error_amount_too_many_decimals, listOf("1,250.50")))

        // The number stays what it is when another currency is chosen
        viewModel.onCurrencyChosen(CurrencyCatalog.describe(kwd))
        viewModel.save()
        idle()
        coVerify(exactly = 1) { createWalletUseCase("Dinars", BigDecimal("12.345"), "KWD") }
    }

    @Test
    fun `a balance that does not fit the newly chosen currency is not taken over silently`() = runTest {
        val jpy = Currency(code = "JPY", name = "Yen", symbol = "¥", exchangeRateToDefault = BigDecimal("150"), decimals = 0)
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, eur, jpy))
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns false
        viewModel.start("w1")
        idle()

        viewModel.onCurrencyChosen(CurrencyCatalog.describe(jpy))
        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.balanceError)
            .isEqualTo(UiText.Resource(R.string.error_amount_whole_only, listOf("1,250")))
        coVerify(exactly = 0) { editWalletUseCase(any(), any(), any(), any(), any()) }
    }

    private val dinar = CurrencyCatalog.find("KWD", Locale.US)!!

    @Test
    fun `a currency that is new to the app is added with the wallet, with the rate that was fetched`() = runTest {
        val added = slot<Currency>()
        coEvery { addCurrency(capture(added)) } returns Result.success(Unit)
        coEvery { createWalletUseCase(any(), any(), any()) } returns Unit
        coEvery { getOnlineRate("KWD") } returns Result.success(BigDecimal("0.3071"))
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Dinars")

        viewModel.onCurrencyChosen(dinar)
        assertThat(viewModel.uiState.value.newCurrency?.currency).isEqualTo(dinar)
        assertThat(viewModel.uiState.value.selectedCurrency?.unit).isEqualTo(MoneyUnit("KD", decimals = 3))
        assertThat(viewModel.uiState.value.defaultCurrencyCode).isEqualTo("USD")
        viewModel.fetchRate()
        idle()
        assertThat(viewModel.uiState.value.newCurrency?.rate?.text).isEqualTo("0.3071")
        coVerify(exactly = 0) { addCurrency(any()) }

        viewModel.onBalanceChanged("12.345")
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(added.captured.exchangeRateToDefault).isEqualTo(BigDecimal("0.3071"))
        assertThat(added.captured.isManualRate).isFalse()
        assertThat(added.captured.decimals).isEqualTo(3)
        coVerifyOrder {
            addCurrency(any())
            createWalletUseCase("Dinars", BigDecimal("12.345"), "KWD")
        }
    }

    @Test
    fun `a new currency needs no rate, but what is typed has to be one`() = runTest {
        val added = slot<Currency>()
        coEvery { addCurrency(capture(added)) } returns Result.success(Unit)
        coEvery { createWalletUseCase(any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Dinars")
        viewModel.onCurrencyChosen(dinar)
        viewModel.onRateChanged("0")
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.newCurrency?.rate?.error).isEqualTo(UiText.Resource(R.string.error_rate_not_positive))
        coVerify(exactly = 0) { addCurrency(any()) }

        viewModel.onRateChanged("")
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(added.captured.hasRate).isFalse()
    }

    @Test
    fun `when the wallet cannot be saved the new currency is not added twice`() = runTest {
        coEvery { addCurrency(any()) } returns Result.success(Unit)
        coEvery { createWalletUseCase(any(), any(), any()) } throws IllegalStateException("disk full") andThen Unit
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Dinars")
        viewModel.onCurrencyChosen(dinar)
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.wallet_save_failed))
        assertThat(viewModel.uiState.value.selectedCurrency?.code).isEqualTo("KWD")

        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        coVerify(exactly = 1) { addCurrency(any()) }
    }

    @Test
    fun `changing one's mind about a new currency leaves nothing behind`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Cash")
        viewModel.onCurrencyChosen(dinar)
        viewModel.onRateChanged("nonsense")
        viewModel.onCurrencyChosen(CurrencyCatalog.describe(eur))
        assertThat(viewModel.uiState.value.newCurrency).isNull()
        viewModel.save()
        idle()
        coVerify(exactly = 1) { createWalletUseCase("Cash", BigDecimal("0.00"), "EUR") }
        coVerify(exactly = 0) { addCurrency(any()) }
    }

    // Credit cards

    @Test
    fun `what is owed on a new card is a balance below zero`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Visa")
        viewModel.onCardChosen(true)
        viewModel.onBalanceChanged("250.75")
        viewModel.onCardChanged(viewModel.uiState.value.card.copy(limit = "1000", statementDay = "5", dueDay = "31"))
        // Some of it may be due in a few days, and only the user knows how much
        viewModel.save()
        assertThat(viewModel.uiState.value.card.onBillError).isEqualTo(uiText(R.string.error_card_on_bill))
        viewModel.onCardChanged(viewModel.uiState.value.card.copy(onBill = OnBill.PART, billPart = "300"))
        viewModel.save()
        assertThat(viewModel.uiState.value.card.onBillError).isEqualTo(uiText(R.string.error_card_on_bill_too_much))
        viewModel.onCardChanged(viewModel.uiState.value.card.copy(billPart = "200"))
        viewModel.save()
        idle()
        coVerify(exactly = 1) {
            createWalletUseCase("Visa", BigDecimal("-250.75"), "USD", true, CardTerms(BigDecimal("1000.00"), 5, 31, BigDecimal("200.00")))
        }
    }

    @Test
    fun `everything about a card may be left out, but not a due day alone or a day that no month has`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("Visa")
        viewModel.onCardChosen(true)
        val empty = viewModel.uiState.value.card
        for ((statement, due) in listOf("" to "20", "32" to "", "0" to "", "5" to "40")) {
            viewModel.onCardChanged(empty.copy(statementDay = statement, dueDay = due))
            viewModel.save()
            idle()
            assertThat(viewModel.uiState.value.card.hasErrors).isTrue()
        }
        viewModel.onCardChanged(empty)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { createWalletUseCase("Visa", BigDecimal("0.00"), "USD", true, CardTerms()) }
    }

    @Test
    fun `turning a wallet into a card and back in the form changes no balance`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet.copy(balance = BigDecimal("-100.50"))
        coEvery { editWalletUseCase.hasTransactions("w1") } returns true
        coEvery { editWalletUseCase(any(), any(), any(), any(), any(), any()) } returns Result.success(Unit)
        viewModel.start("w1")
        idle()
        assertThat(viewModel.uiState.value.balance).isEqualTo("-100.50")
        viewModel.onCardChosen(true)
        assertThat(viewModel.uiState.value.balance).isEqualTo("100.50")
        viewModel.onCardChosen(true)
        viewModel.onCardChosen(false)
        assertThat(viewModel.uiState.value.balance).isEqualTo("-100.50")
        viewModel.onCardChosen(true)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { editWalletUseCase("w1", "Bank", null, "EUR", true, WalletUse.Card(CardTerms())) }
    }

    @Test
    fun `a card shows what is owed, and becomes a wallet again`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet.copy(
            balance = BigDecimal("-100.50"), kind = WalletKind.CARD, creditLimit = BigDecimal("500"), statementDay = 5, dueDay = 20
        )
        coEvery { editWalletUseCase.hasTransactions("w1") } returns true
        coEvery { editWalletUseCase(any(), any(), any(), any(), any(), any()) } returns Result.success(Unit)
        viewModel.start("w1")
        idle()
        with(viewModel.uiState.value) {
            assertThat(balance).isEqualTo("100.50")
            assertThat(card).isEqualTo(CardForm(isCard = true, limit = "500.00", statementDay = "5", dueDay = "20"))
        }
        viewModel.onCardChosen(false)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { editWalletUseCase("w1", "Bank", null, "EUR", true, WalletUse.Everyday) }
    }

    @Test
    fun `a balance takes the other sign, whatever it is`() {
        assertThat(listOf("", "0.00", "12.5", "-12.5", "-", "99999999999999999999").map(::withOtherSign))
            .containsExactly("", "0.00", "-12.5", "12.5", "-", "-99999999999999999999").inOrder()
    }

    @Test
    fun `the bill is only asked about while something is owed and both days are known`() {
        val card = CardForm(isCard = true, statementDay = "5", dueDay = "20")
        fun ask(form: CardForm = card, balance: String = "10", isLocked: Boolean = false) =
            AddWalletUiState(card = form, balance = balance, currencyLocked = isLocked, today = LocalDate.parse("2026-03-10").toEpochDay()).billBefore
        val bill = BillBefore(LocalDate.parse("2026-03-05").toEpochDay(), LocalDate.parse("2026-03-20").toEpochDay())
        assertThat(ask()).isEqualTo(bill)
        assertThat(ask(card.copy(dueDay = ""))).isNull()
        assertThat(ask(card.copy(isCard = false))).isNull()
        for (balance in listOf("", "0.00", "-5")) assertThat(ask(balance = balance)).isNull()
        assertThat(ask(isLocked = true)).isNull()
    }

    // Kinds of accounts

    @Test
    fun `a new wallet begins with its kind, which is nothing that could be lost`() = runTest {
        viewModel.start(null)
        idle()
        assertThat(viewModel.uiState.value.isChoosingKind).isTrue()
        viewModel.onKindChosen(AccountKind.SAVINGS_ACCOUNT)
        with(viewModel.uiState.value) {
            assertThat(isChoosingKind).isFalse()
            assertThat(kind).isEqualTo(AccountKind.SAVINGS_ACCOUNT)
            assertThat(account.isEveryday).isFalse()
        }
        assertThat(viewModel.hasChanges.first()).isFalse()
        // For a bank account the switch is on again
        viewModel.onKindChosen(AccountKind.BANK)
        assertThat(viewModel.uiState.value.account.isEveryday).isTrue()
        viewModel.onNameChanged("Bank")
        assertThat(viewModel.hasChanges.first()).isTrue()
    }

    @Test
    fun `a savings account is saved with its interest`() = runTest {
        coEvery { createWalletUseCase(any(), any(), any(), any(), any(), any()) } returns Unit
        viewModel.start(null)
        idle()
        viewModel.onKindChosen(AccountKind.SAVINGS_ACCOUNT)
        viewModel.onNameChanged("Savings")
        assertThat(viewModel.uiState.value.account.asksForDays).isFalse()
        viewModel.onAccountChanged(viewModel.uiState.value.account.copy(rate = "120"))
        assertThat(viewModel.uiState.value.account.asksForDays).isTrue()
        viewModel.save()
        assertThat(viewModel.uiState.value.account.rateError).isEqualTo(uiText(R.string.error_interest_rate))
        viewModel.onAccountChanged(viewModel.uiState.value.account.copy(rate = "3.125", every = InterestPeriod.YEAR, day = "32", lowBalance = "50"))
        viewModel.save()
        assertThat(viewModel.uiState.value.account.rateError).isNull()
        assertThat(viewModel.uiState.value.account.dayError).isEqualTo(uiText(R.string.error_card_day))
        viewModel.onAccountChanged(viewModel.uiState.value.account.copy(day = "31"))
        viewModel.save()
        idle()
        val terms = AccountTerms(
            AccountType.SAVINGS_ACCOUNT, InterestTerms(BigDecimal("3.125"), InterestPeriod.YEAR, 31, 12), isEveryday = false, BigDecimal("50.00")
        )
        coVerify(exactly = 1) { createWalletUseCase("Savings", BigDecimal("0.00"), "USD", true, null, terms) }
    }

    @Test
    fun `an old wallet looks as it did, and can get a kind later`() = runTest {
        coEvery { getWalletByIdUseCase("w1") } returns wallet
        coEvery { editWalletUseCase.hasTransactions("w1") } returns true
        coEvery { editWalletUseCase(any(), any(), any(), any(), any(), any()) } returns Result.success(Unit)
        viewModel.start("w1")
        idle()
        with(viewModel.uiState.value) {
            assertThat(isChoosingKind).isFalse()
            assertThat(kind).isNull()
            assertThat(account.asksForEveryday || account.asksForLowBalance || account.asksForRate).isFalse()
        }
        viewModel.onKindChosen(AccountKind.E_WALLET)
        assertThat(viewModel.hasChanges.first()).isTrue()
        viewModel.save()
        idle()
        coVerify(exactly = 1) { editWalletUseCase("w1", "Bank", null, "EUR", true, WalletUse.Account(AccountTerms(AccountType.E_WALLET))) }
    }
}
