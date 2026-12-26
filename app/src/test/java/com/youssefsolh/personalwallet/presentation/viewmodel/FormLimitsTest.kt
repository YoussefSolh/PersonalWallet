package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.DebitCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.EditWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetWalletByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveBudgetUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetViewModel
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Every form where something can be typed that ends up in the database: too much of it is
 * refused or cut with a message, and the largest that is allowed goes through.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FormLimitsTest {

    private val testDispatcher = StandardTestDispatcher()

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"))
    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("10.00"))
    private val trip = Wallet(id = "trip", name = "Trip", balance = BigDecimal("10.00"), currency = "EUR")
    private val food = Category(id = "food", name = "Food", icon = "F", color = "#000000", type = TransactionType.EXPENSE)

    private val currencies: CurrencyRepository = mockk(relaxed = true) {
        every { getAllCurrencies() } returns flowOf(listOf(usd, eur))
        coEvery { getDefaultCurrencySync() } returns usd
        coEvery { getCurrencyByCode(any()) } returns null
    }
    private val getWallets: GetAllWalletsUseCase = mockk { coEvery { this@mockk() } returns flowOf(listOf(cash, trip)) }
    private val getCategories: GetCategoriesUseCase = mockk { coEvery { this@mockk(any()) } returns flowOf(listOf(food)) }
    private val addTransaction: AddTransactionUseCase = mockk { coEvery { this@mockk(any()) } returns Result.success(Unit) }

    private val mostDigits = "999999999999999.99"
    private val mostAmount = BigDecimal(mostDigits)
    private val tooManyDigits = "1000000000000000"
    private val tooLarge = UiText.Resource(R.string.error_amount_digits, listOf(15))
    private fun tooLong(limit: Int) = UiText.Resource(R.string.error_text_too_long, listOf(limit))

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

    @Test
    fun `a new wallet`() {
        val create: CreateWalletUseCase = mockk(relaxed = true)
        val viewModel = AddWalletViewModel(create, mockk(), mockk(), currencies, mockk(), mockk())
        viewModel.start(null)
        idle()
        viewModel.onNameChanged("n".repeat(201))
        assertThat(viewModel.uiState.value.nameError).isEqualTo(tooLong(200))
        viewModel.onBalanceChanged(tooManyDigits)
        viewModel.save()
        assertThat(viewModel.uiState.value.balanceError).isEqualTo(tooLarge)

        viewModel.onBalanceChanged(mostDigits)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { create("n".repeat(200), mostAmount, "USD") }
    }

    @Test
    fun `a wallet whose balance has outgrown the form can still be renamed`() {
        val outgrown = cash.copy(balance = BigDecimal("12345678901234567.00"))
        val getWallet: GetWalletByIdUseCase = mockk { coEvery { this@mockk("cash") } returns outgrown }
        val edit: EditWalletUseCase = mockk {
            coEvery { hasTransactions("cash") } returns true
            coEvery { this@mockk(any(), any(), any(), any(), any()) } returns Result.success(Unit)
        }
        val viewModel = AddWalletViewModel(mockk(), getWallet, edit, currencies, mockk(), mockk())
        viewModel.start("cash")
        idle()
        viewModel.onNameChanged("Pocket")
        viewModel.save()
        idle()
        coVerify(exactly = 1) { edit("cash", "Pocket", null, "USD", true) }
    }

    private fun transactionForm(type: TransactionType = TransactionType.EXPENSE): AddTransactionViewModel {
        val viewModel = AddTransactionViewModel(
            addTransaction, getCategories, getWallets, mockk(), mockk(), mockk(),
            mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
            mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
            currencies, SavedEntries(), mockk(), FakeDebitCards(), noSharing()
        )
        viewModel.start("cash", type)
        idle()
        return viewModel
    }

    @Test
    fun `a transaction`() {
        val viewModel = transactionForm()
        viewModel.onCategorySelected(food)
        viewModel.onDescriptionChanged("d".repeat(6_000))
        assertThat(viewModel.uiState.value.descriptionError).isEqualTo(tooLong(5_000))
        viewModel.onAmountChanged(tooManyDigits)
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(tooLarge)

        viewModel.onAmountChanged(mostDigits)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { addTransaction(match { it.amount == mostAmount && it.description == "d".repeat(5_000) }) }
    }

    @Test
    fun `a transfer, and what arrived of it`() {
        val viewModel = transactionForm(TransactionType.TRANSFER)
        viewModel.onDestinationSelected(trip)
        viewModel.onDescriptionChanged("d".repeat(5_001))
        assertThat(viewModel.uiState.value.descriptionError).isEqualTo(tooLong(5_000))
        viewModel.onAmountChanged(tooManyDigits)
        viewModel.onReceivedChanged(tooManyDigits)
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(tooLarge)
        assertThat(viewModel.uiState.value.receivedError).isEqualTo(tooLarge)

        viewModel.onAmountChanged(mostDigits)
        viewModel.onReceivedChanged(mostDigits)
        viewModel.save()
        idle()
        coVerify(exactly = 1) {
            addTransaction(
                match { it.amount == mostAmount && it.destinationAmount == mostAmount && it.description.length == 5_000 }
            )
        }
    }

    @Test
    fun `a transfer whose converted amount gets too large says so next to that amount`() {
        every { currencies.getAllCurrencies() } returns
            flowOf(listOf(usd, eur.copy(exchangeRateToDefault = BigDecimal("1000000"))))
        val viewModel = transactionForm(TransactionType.TRANSFER)
        viewModel.onDestinationSelected(trip)
        viewModel.onAmountChanged(mostDigits)
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.receivedError).isEqualTo(tooLarge)
        coVerify(exactly = 0) { addTransaction(any()) }
    }

    @Test
    fun `a category`() {
        val create: CreateCategoryUseCase = mockk(relaxed = true)
        val viewModel = AddCategoryViewModel(create, mockk(), mockk(), getCategories)
        viewModel.start(null)
        viewModel.onNameChanged("n".repeat(300))
        assertThat(viewModel.uiState.value.nameError).isEqualTo(tooLong(200))
        viewModel.save()
        idle()
        coVerify(exactly = 1) { create(match { it.name == "n".repeat(200) }) }
    }

    @Test
    fun `a currency and its rate`() {
        val add: AddCurrencyUseCase = mockk { coEvery { this@mockk(any()) } returns Result.success(Unit) }
        val viewModel = AddCurrencyViewModel(currencies, add, mockk())
        viewModel.start(null, isOwn = true)
        idle()
        viewModel.onCodeChanged("XYZ")
        viewModel.onNameChanged("n".repeat(201))
        viewModel.onSymbolChanged("s".repeat(21))
        assertThat(viewModel.uiState.value.nameError).isEqualTo(tooLong(200))
        assertThat(viewModel.uiState.value.symbolError).isEqualTo(tooLong(20))
        viewModel.onRateChanged(tooManyDigits)
        viewModel.save()
        assertThat(viewModel.uiState.value.rate.error).isEqualTo(tooLarge)
        viewModel.onRateChanged("0." + "0".repeat(40) + "1")
        viewModel.save()
        assertThat(viewModel.uiState.value.rate.error).isEqualTo(UiText.Resource(R.string.error_amount_decimals, listOf(40)))

        val lowest = "0." + "0".repeat(39) + "1"
        viewModel.onRateChanged(lowest)
        viewModel.save()
        idle()
        coVerify(exactly = 1) {
            add(match { it.name.length == 200 && it.symbol.length == 20 && it.exchangeRateToDefault == BigDecimal(lowest) })
        }
    }

    @Test
    fun `a budget`() {
        val budgets: BudgetRepository = mockk(relaxed = true) { coEvery { getBudgets() } returns flowOf(emptyList()) }
        val getStatus: GetBudgetStatusUseCase = mockk()
        coEvery { getStatus(any()) } returns Result.success(GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), emptyList()))
        val viewModel = EditBudgetViewModel(
            getStatus, getCategories, GetPeriodsUseCase(FakePeriodSettings()), SaveBudgetUseCase(budgets), mockk(), SavedEntries()
        )
        viewModel.start(null)
        idle()
        viewModel.onCategorySelected(food)
        viewModel.onAmountChanged(tooManyDigits)
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(tooLarge)

        viewModel.onAmountChanged(mostDigits)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { budgets.setBudget(match { it.amount == mostAmount }) }
    }

    @Test
    fun `a debt with a person`() {
        val debts: PersonDebtUseCase = mockk { coEvery { add(any(), any()) } returns Result.success(Unit) }
        val viewModel = EditPersonDebtViewModel(mockk(), currencies, getWallets, debts, mockk(), mockk())
        viewModel.start(null)
        idle()
        viewModel.onPersonChanged("p".repeat(201))
        viewModel.onDescriptionChanged("d".repeat(5_001))
        assertThat(viewModel.uiState.value.personError).isEqualTo(tooLong(200))
        assertThat(viewModel.uiState.value.descriptionError).isEqualTo(tooLong(5_000))
        viewModel.onAmountChanged(tooManyDigits)
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(tooLarge)

        viewModel.onAmountChanged(mostDigits)
        viewModel.save()
        idle()
        coVerify(exactly = 1) {
            debts.add(match { it.person.length == 200 && it.description.length == 5_000 && it.amount == mostAmount }, "cash")
        }
    }

    @Test
    fun `a payment of a debt`() {
        val debt = PersonDebt("d", "Sam", DebtDirection.LENT, mostAmount, "USD", date = 1)
        val repository: PersonDebtRepository = mockk { coEvery { getAll() } returns flowOf(listOf(PersonDebtWithPayments(debt))) }
        val payment = DebtPayment("p", "d", mostAmount, date = 2)
        val debts: PersonDebtUseCase = mockk { coEvery { addPayment(any(), any(), any(), any()) } returns Result.success(payment) }
        val viewModel = PersonDebtViewModel(repository, currencies, getWallets, debts, SavedEntries(), noSharing())
        viewModel.start("d")
        idle()
        viewModel.startPayment()
        viewModel.onPaymentAmountChanged(tooManyDigits)
        viewModel.savePayment()
        assertThat(viewModel.uiState.value.payment?.amountError).isEqualTo(tooLarge)

        viewModel.onPaymentAmountChanged(mostDigits)
        viewModel.savePayment()
        idle()
        coVerify(exactly = 1) { debts.addPayment("d", mostAmount, any(), any()) }
    }

    // ---- Recurring transactions

    private val rules: RecurringTransactionRepository = mockk(relaxed = true)
    private val addDue: AddDueTransactionsUseCase = mockk { coEvery { this@mockk(any()) } returns Result.success(0) }

    private fun recurringForm(): EditRecurringViewModel {
        val store = InMemoryWalletStore()
        val save = SaveRecurringTransactionUseCase(
            rules, store.runner, WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
        )
        val viewModel = EditRecurringViewModel(rules, getCategories, getWallets, DebitCardsUseCase(store.debitCards, store.walletRepository, store.runner), save, addDue, FakeReminderStore(), SavedEntries())
        viewModel.start(null)
        idle()
        viewModel.onCategorySelected(food)
        return viewModel
    }

    @Test
    fun `a recurring transaction`() {
        val viewModel = recurringForm()
        viewModel.onDescriptionChanged("d".repeat(5_001))
        assertThat(viewModel.uiState.value.descriptionError).isEqualTo(tooLong(5_000))
        viewModel.onAmountChanged(tooManyDigits)
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(tooLarge)

        viewModel.onAmountChanged(mostDigits)
        viewModel.save()
        idle()
        coVerify(exactly = 1) { rules.insert(match { it.amount == mostAmount && it.description.length == 5_000 }) }
    }

    @Test
    fun `a recurring transaction cannot start so long ago that it would flood the history`() {
        val day = 24L * 60 * 60 * 1000
        val viewModel = recurringForm()
        viewModel.onAmountChanged("3")
        viewModel.onFrequencySelected(RecurrenceFrequency.DAILY)
        viewModel.onDatePicked(PickerDates.toPickerMillis(System.currentTimeMillis() - 1_100 * day))
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.dateError)
            .isEqualTo(UiText.Resource(R.string.error_recurring_too_long_ago, listOf(1_000)))
        assertThat(viewModel.uiState.value.backlog).isNull()
        coVerify(exactly = 0) { rules.insert(any()) }

        // The same date is fine for something that repeats once a month, after a yes
        viewModel.onFrequencySelected(RecurrenceFrequency.MONTHLY)
        assertThat(viewModel.uiState.value.dateError).isNull()
        viewModel.save()
        assertThat(viewModel.uiState.value.backlog).isIn(36..38)
        viewModel.onBacklogAnswered(add = true)
        idle()
        coVerify(exactly = 1) { rules.insert(any()) }
    }

    // ---- What a form remembers while the app is closed

    @Test
    fun `a huge text that was pasted by mistake is not kept in full, and is refused`() {
        val pasted = "1".repeat(1_000_000)
        val viewModel = transactionForm()
        viewModel.onAmountChanged(pasted)
        viewModel.onDescriptionChanged(pasted)

        assertThat(viewModel.uiState.value.amount.length).isLessThan(200)
        assertThat(viewModel.uiState.value.description).hasLength(5_000)
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError).isEqualTo(tooLarge)
    }
}
