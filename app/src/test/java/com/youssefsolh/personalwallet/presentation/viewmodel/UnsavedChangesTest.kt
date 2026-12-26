package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.received
import com.youssefsolh.personalwallet.presentation.goals.GoalFormViewModel
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyMode
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyViewModel
import com.youssefsolh.personalwallet.presentation.goals.GoalTestData
import com.youssefsolh.personalwallet.presentation.goals.GoalViewModel
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentViewModel
import com.youssefsolh.personalwallet.presentation.people.PersonViewModel
import com.youssefsolh.personalwallet.presentation.planning.BillViewModel
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetViewModel
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Every form of the app: what the user has entered is never lost without a word, and nobody is
 * asked about a form that was only opened. On Robolectric for its Bundle.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class UnsavedChangesTest {

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    /**
     * Opens a form, fills in something with [change], takes that back by hand with [takeBack], and
     * saves. [held] is what is on the form. Android closes the app in between, twice.
     */
    private fun <V : ViewModel> check(
        open: (SavedStateHandle) -> V,
        hasChanges: V.() -> Flow<Boolean>,
        held: V.() -> List<Any?>,
        change: V.() -> Unit,
        takeBack: V.() -> Unit,
        save: V.() -> Unit
    ) {
        fun V.asks(): Boolean = runBlocking { hasChanges().first() }
        val handle = SavedStateHandle()
        val form = open(handle)
        val atFirst = form.held()
        assertWithMessage("asks about a form that was only opened").that(form.asks()).isFalse()
        assertWithMessage("the same after a break").that(open(handle.afterProcessDeath()).asks()).isFalse()

        form.change()
        assertWithMessage("asks before something is lost").that(form.asks()).isTrue()
        val back = open(handle.afterProcessDeath())
        assertThat(back.held()).isEqualTo(form.held())
        assertThat(back.held()).isNotEqualTo(atFirst)
        assertWithMessage("the same after a break").that(back.asks()).isTrue()

        back.takeBack()
        assertThat(back.held()).isEqualTo(atFirst)
        assertWithMessage("asks although everything is as it was").that(back.asks()).isFalse()

        form.save()
        assertWithMessage("asks after saving").that(form.asks()).isFalse()
    }

    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("100"))
    private val bank = Wallet(id = "bank", name = "Bank", balance = BigDecimal("1000"))
    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val food = Category(id = "food", name = "Food", icon = "x", color = "#000000", type = TransactionType.EXPENSE)

    private val getWallets: GetAllWalletsUseCase = mockk { coEvery { this@mockk() } returns flowOf(listOf(cash, bank)) }
    private val getCategories: GetCategoriesUseCase = mockk { coEvery { this@mockk(any()) } returns flowOf(listOf(food)) }
    private val currencies: CurrencyRepository = mockk {
        every { getAllCurrencies() } returns flowOf(listOf(usd))
        coEvery { getDefaultCurrencySync() } returns usd
    }

    private val trip = Wallet(id = "trip", name = "Trip", balance = BigDecimal("50"), currency = "EUR")

    /** To a wallet in another currency, so that all fields are there. */
    private fun openTransfer(handle: SavedStateHandle, wallets: List<Wallet> = listOf(cash, trip)) =
        openEntry(handle, wallets = wallets) { start("cash", TransactionType.TRANSFER) }

    @Test
    fun `the form for a transfer`() = check(
        open = ::openTransfer,
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(sourceWallet, destinationWallet, amount, received, fee, description, isDebt) } },
        change = {
            onAmountChanged("25")
            onReceivedChanged("20")
            onFeeChanged("1.50")
            onDescriptionChanged("For the trip")
            onDebtToggled(true)
        },
        takeBack = {
            onAmountChanged("")
            onReceivedChanged("")
            onFeeChanged("")
            onDescriptionChanged("")
            onDebtToggled(false)
        },
        save = { save() }
    )

    @Test
    fun `a wallet that was chosen counts as well`() {
        val form = openTransfer(SavedStateHandle(), listOf(cash, bank, trip))
        form.onDestinationSelected(bank)
        assertThat(runBlocking { form.hasChanges.first() }).isTrue()
    }

    private val rent = RecurringTransaction(
        id = "r", amount = BigDecimal("500.00"), type = TransactionType.EXPENSE, description = "Flat", categoryId = "food",
        fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = 1_000L
    )
    private var storedRule = rent
    private val visa = DebitCard("visa", walletId = "cash", name = "Visa")

    private fun openRecurring(handle: SavedStateHandle, ruleId: String?): EditRecurringViewModel {
        val rules: RecurringTransactionRepository = mockk { coEvery { getById("r") } answers { storedRule } }
        return EditRecurringViewModel(
            recurringRepository = rules,
            getCategoriesUseCase = getCategories,
            getAllWalletsUseCase = getWallets,
            debitCards = mockk { coEvery { usable() } returns listOf(visa) },
            saveRecurringTransactionUseCase = mockk {
                coEvery { create(any(), any(), any()) } returns Result.success(Unit)
                coEvery { update(any(), any(), any(), any(), any()) } returns Result.success(Unit)
            },
            addDueTransactionsUseCase = mockk { coEvery { this@mockk(any()) } returns Result.success(0) },
            reminderStore = FakeReminderStore(),
            savedEntries = SavedEntries(),
            savedState = handle
        ).apply { start(ruleId) }
    }

    @Test
    fun `the form for a new recurring transaction`() = check(
        open = { openRecurring(it, ruleId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(type, amount, description, wallet, debitCard, frequency, asksFirst, endDate, times) } },
        change = {
            onAmountChanged("500")
            onTimesChanged("12")
            onDescriptionChanged("Flat")
            onFrequencySelected(RecurrenceFrequency.YEARLY)
            onAsksFirstChanged(true)
            onPaidWith(cash, visa)
        },
        takeBack = {
            onAmountChanged("")
            onTimesChanged("")
            onDescriptionChanged("")
            onFrequencySelected(RecurrenceFrequency.MONTHLY)
            onAsksFirstChanged(false)
            onPaidWith(cash, null)
        },
        save = {
            onCategorySelected(food)
            save()
        }
    )

    @Test
    fun `the form for a recurring transaction that exists`() = check(
        open = { openRecurring(it, ruleId = "r") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(amount, description, wallet, categoryId, nextDate, isPaused) } },
        change = {
            onAmountChanged("520.00")
            onPausedChanged(true)
        },
        takeBack = {
            onAmountChanged("500.00")
            onPausedChanged(false)
        },
        save = { save() }
    )

    /** The app has added the rent of this month while it was closed. Going back to the old date would add it once more. */
    @Test
    fun `a break does not take back what the app has done in the meantime`() {
        val handle = SavedStateHandle()
        openRecurring(handle, "r").onAmountChanged("520.00")
        storedRule = rent.copy(nextIndex = 1)
        val back = openRecurring(handle.afterProcessDeath(), "r").uiState.value
        assertThat(back.amount).isEqualTo("520.00")
        assertThat(back.nextDate).isEqualTo(storedRule.nextDate)
    }

    private val lent = PersonDebtWithPayments(
        PersonDebt(
            id = "d", person = "Sam", direction = DebtDirection.LENT, amount = BigDecimal("60.00"), currency = "USD",
            description = "Tickets", date = 1_000L
        ),
        payments = emptyList()
    )

    private fun openDebt(handle: SavedStateHandle, debtId: String?): EditPersonDebtViewModel {
        val debts: PersonDebtRepository = mockk { coEvery { getById("d") } returns lent }
        return EditPersonDebtViewModel(
            debtRepository = debts,
            currencyRepository = currencies,
            getAllWalletsUseCase = getWallets,
            personDebtUseCase = mockk {
                coEvery { add(any(), any()) } returns Result.success(Unit)
                coEvery { edit(any(), any(), any(), any()) } returns Result.success(Unit)
            },
            addCurrency = mockk(),
            getOnlineRate = mockk(),
            savedState = handle
        ).apply { start(debtId) }
    }

    @Test
    fun `the form for a new debt`() = check(
        open = { openDebt(it, debtId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(direction, person, amount, wallet, description, dueDate) } },
        change = {
            onDirectionSelected(DebtDirection.BORROWED)
            onPersonChanged("Sam")
            onAmountChanged("60")
            onWalletSelected(null)
            onDueDatePicked(0L)
        },
        takeBack = {
            onDirectionSelected(DebtDirection.LENT)
            onPersonChanged("")
            onAmountChanged("")
            onWalletSelected(cash)
            onDueDatePicked(null)
        },
        save = { save() }
    )

    @Test
    fun `the form for a debt that exists`() = check(
        open = { openDebt(it, debtId = "d") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(person, description, dueDate) } },
        change = { onDescriptionChanged("Concert tickets") },
        takeBack = { onDescriptionChanged("Tickets") },
        save = { save() }
    )

    // Wallets, categories and currencies

    private fun openWallet(handle: SavedStateHandle, walletId: String?) = AddWalletViewModel(
        createWalletUseCase = mockk { coEvery { this@mockk(any(), any(), any(), any()) } returns Unit },
        getWalletByIdUseCase = mockk { coEvery { this@mockk("bank") } answers { storedBank } },
        editWalletUseCase = mockk {
            coEvery { hasTransactions(any()) } returns true
            coEvery { this@mockk(any(), any(), any(), any(), any()) } returns Result.success(Unit)
        },
        currencyRepository = currencies,
        addCurrency = mockk(),
        getOnlineRate = mockk(),
        savedState = handle
    ).apply { start(walletId) }

    private var storedBank = bank

    @Test
    fun `the form for a new wallet`() = check(
        open = { openWallet(it, walletId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(name, balance, currencyCode, newCurrency, isInTotal) } },
        change = {
            onNameChanged("Holiday")
            onBalanceChanged("20")
            onCurrencyChosen(CurrencyCatalog.find("JPY")!!)
            onRateChanged("150")
            onInTotalChanged(false)
        },
        takeBack = {
            onNameChanged("")
            onBalanceChanged("")
            onCurrencyAdded("USD")
            onInTotalChanged(true)
        },
        save = {
            onCurrencyAdded("USD")
            save()
        }
    )

    @Test
    fun `the form for a wallet that exists`() = check(
        open = { openWallet(it, walletId = "bank") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(name, balance, currencyCode, isInTotal) } },
        change = { onNameChanged("Savings bank") },
        takeBack = { onNameChanged("Bank") },
        save = { save() }
    )

    @Test
    fun `a balance that nobody has touched is the one of today after a break`() {
        val handle = SavedStateHandle()
        openWallet(handle, "bank").onNameChanged("Savings bank")
        storedBank = bank.copy(balance = BigDecimal("1200"))
        val back = openWallet(handle.afterProcessDeath(), "bank").uiState.value
        assertThat(back.name).isEqualTo("Savings bank")
        assertThat(back.balance).isEqualTo("1200.00")
    }

    private fun openCategory(handle: SavedStateHandle, categoryId: String?) = AddCategoryViewModel(
        createCategoryUseCase = mockk(relaxed = true),
        updateCategoryUseCase = mockk(relaxed = true),
        getCategoryByIdUseCase = mockk { coEvery { this@mockk("hobbies") } returns food.copy(id = "hobbies", name = "Hobbies", isCustom = true) },
        getCategoriesUseCase = getCategories,
        savedState = handle
    ).apply { start(categoryId, TransactionType.EXPENSE, initialName = "Climbing".takeIf { categoryId == null }.orEmpty()) }

    @Test
    fun `the form for a new category, which has the name that was searched for`() = check(
        open = { openCategory(it, categoryId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(name, icon, color, type, parentId) } },
        change = {
            onNameChanged("Climbing and shoes")
            onColorChanged("#009688")
            onParentChanged(food)
        },
        takeBack = {
            onNameChanged("Climbing")
            onColorChanged("#2196F3")
            onParentChanged(null)
        },
        save = { save() }
    )

    @Test
    fun `the form for a category that exists`() = check(
        open = { openCategory(it, categoryId = "hobbies") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(name, icon, color, type, parentId) } },
        change = { onIconChanged("🎨") },
        takeBack = { onIconChanged("x") },
        save = { save() }
    )

    private val euro = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"), isManualRate = true)

    private fun openCurrency(handle: SavedStateHandle, code: String? = null, isOwn: Boolean = false): AddCurrencyViewModel {
        val repository: CurrencyRepository = mockk(relaxed = true) {
            every { getAllCurrencies() } returns flowOf(listOf(usd, euro))
            coEvery { getCurrencyByCode("EUR") } returns euro
        }
        return AddCurrencyViewModel(repository, mockk { coEvery { this@mockk(any()) } returns Result.success(Unit) }, mockk(), handle)
            .apply { start(code, isOwn) }
    }

    private fun AddCurrencyUiState.fields() = listOf(isChoosing, code, name, symbol, decimals, rate, isUpdatedOnline, secondRate, usesSecondRate)

    @Test
    fun `the form for a currency from the list of all`() = check(
        open = { handle -> openCurrency(handle).apply { if (uiState.value.isChoosing) onCurrencyChosen(CurrencyCatalog.find("KWD")!!) } },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() },
        change = {
            onSymbolChanged("KD.")
            onDecimalsChanged(2)
        },
        takeBack = {
            onSymbolChanged(CurrencyCatalog.find("KWD")!!.symbol)
            onDecimalsChanged(3)
        },
        save = { save() }
    )

    @Test
    fun `the form for a currency of the user's own`() = check(
        open = { openCurrency(it, isOwn = true) },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() },
        change = {
            onCodeChanged("pts")
            onNameChanged("Points")
            onSymbolChanged("pt")
        },
        takeBack = {
            onCodeChanged("")
            onNameChanged("")
            onSymbolChanged("")
        },
        save = { save() }
    )

    @Test
    fun `the form for a currency that exists`() = check(
        open = { openCurrency(it, code = "EUR") },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() },
        change = { onRateChanged("0.95") },
        takeBack = { onRateChanged("0.92") },
        save = { save() }
    )

    @Test
    fun `the second rate of a currency`() = check(
        open = { openCurrency(it, code = "EUR") },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() },
        change = {
            onSecondRateChanged("0.80")
            onSecondRateUsed(true)
        },
        takeBack = {
            onSecondRateChanged("")
            onSecondRateUsed(false)
        },
        save = { save() }
    )

    /** Back from the form leads to the list of all currencies, and there is nothing to lose. */
    @Test
    fun `while a currency is being chosen nothing is asked`() {
        val form = openCurrency(SavedStateHandle())
        assertThat(runBlocking { form.hasChanges.first() }).isFalse()
        form.onCurrencyChosen(CurrencyCatalog.find("KWD")!!)
        form.onSymbolChanged("KD.")
        form.chooseAgain()
        assertThat(runBlocking { form.hasChanges.first() }).isFalse()
        form.onCurrencyChosen(CurrencyCatalog.find("JPY")!!)
        assertThat(runBlocking { form.hasChanges.first() }).isFalse()
    }

    // Planning and goals

    private fun openBudget(handle: SavedStateHandle, budgetId: String?): EditBudgetViewModel {
        val budget = Budget(id = "b", categoryId = "food", amount = BigDecimal("300.00"), currency = "USD")
        val status = BudgetStatus(
            budget = budget, category = food, limit = budget.amount, spent = BigDecimal.ZERO, start = 0L, end = 1L, daysLeft = 1
        )
        val budgets = GetBudgetStatusUseCase.Budgets("USD", MoneyUnit("$"), if (budgetId == null) emptyList() else listOf(status))
        return EditBudgetViewModel(
            getBudgetStatus = mockk { coEvery { this@mockk(any()) } returns Result.success(budgets) },
            getCategories = getCategories,
            getPeriods = GetPeriodsUseCase(FakePeriodSettings()),
            saveBudget = mockk { coEvery { this@mockk(any(), any()) } returns Result.success(Unit) },
            deleteBudget = mockk(),
            savedEntries = SavedEntries(),
            savedState = handle
        ).apply { start(budgetId) }
    }

    @Test
    fun `the form for a new budget`() = check(
        open = { openBudget(it, budgetId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(isForAllSpending, amount, period, carriesOver) } },
        change = {
            onForAllSelected(true)
            onAmountChanged("150")
            onPeriodSelected(BudgetPeriod.WEEK)
            onCarriesOverChanged(true)
        },
        takeBack = {
            onForAllSelected(false)
            onAmountChanged("")
            onPeriodSelected(BudgetPeriod.MONTH)
            onCarriesOverChanged(false)
        },
        save = { save() }
    )

    @Test
    fun `the form for a budget that exists`() = check(
        open = { openBudget(it, budgetId = "b") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(category, amount, period, carriesOver) } },
        change = { onAmountChanged("350") },
        takeBack = { onAmountChanged("300.00") },
        save = { save() }
    )

    private val goals = GoalTestData().apply {
        everyday("cash", "100")
        everyday("bank", "1000")
        goal("Trip", saved = "200", target = "1200")
    }

    private fun openGoal(handle: SavedStateHandle, goalId: String?) = GoalFormViewModel(
        goals.store.walletRepository, goals.store.transactionRepository, goals.store.currencyRepository, goals.goals, goals.addCurrency,
        mockk(), goals.getPeriods, handle
    ).apply { start(goalId) }

    @Test
    fun `the form for a new goal`() = check(
        open = { openGoal(it, goalId = null) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(symbol, name, target, currencyCode, date, alreadySaved) } },
        change = {
            onSymbolChosen("🚲")
            onNameChanged("Bicycle")
            onTargetChanged("800")
            onDatePicked(4_000_000_000_000L)
        },
        takeBack = {
            onSymbolChosen(GoalLabel.DEFAULT_SYMBOL)
            onNameChanged("")
            onTargetChanged("")
            onDatePicked(null)
        },
        save = { save() }
    )

    @Test
    fun `the form for a goal that exists`() = check(
        open = { openGoal(it, goalId = "Trip") },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(symbol, name, target, currencyCode, date, alreadySaved) } },
        change = { onTargetChanged("1500") },
        takeBack = { onTargetChanged("1200.00") },
        save = { save() }
    )

    private fun openMoney(handle: SavedStateHandle, mode: GoalMoneyMode) = GoalMoneyViewModel(
        goals.observe, goals.store.walletRepository, goals.store.transactionRepository, goals.store.currencyRepository, goals.goals,
        goals.saveRecurring, goals.addDue, SavedEntries(), handle
    ).apply { start("Trip", mode) }

    @Test
    fun `the form that takes money out of a goal`() = check(
        open = { openMoney(it, GoalMoneyMode.TAKE_OUT) },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(wallet?.id, transfer.receivedInput, frequency) } },
        change = { onWalletSelected(goals.store.wallets.getValue("bank")) },
        takeBack = { onWalletSelected(goals.store.wallets.getValue("cash")) },
        save = {
            onAmountChanged("50")
            save()
        }
    )

    /** The amount is a suggestion of the app until the user types another one. */
    @Test
    fun `an amount that was typed for a goal comes back, a suggested one asks nothing`() {
        goals.goal("Trip", saved = "200", target = "1200", date = System.currentTimeMillis() + 200 * GoalTestData.DAY)
        val handle = SavedStateHandle()
        val form = openMoney(handle, GoalMoneyMode.PUT_ASIDE)
        assertThat(form.uiState.value.transfer.amount).isNotEmpty()
        assertThat(runBlocking { form.hasChanges.first() }).isFalse()

        form.onAmountChanged("75")
        val back = openMoney(handle.afterProcessDeath(), GoalMoneyMode.PUT_ASIDE)
        assertThat(back.uiState.value.transfer.amount).isEqualTo("75")
        assertThat(back.uiState.value.isSuggested).isFalse()
        assertThat(runBlocking { back.hasChanges.first() }).isTrue()
    }

    private fun openGoalPage(handle: SavedStateHandle) = GoalViewModel(
        goals.observe, goals.store.walletRepository, goals.list, goals.store.recurringRepository, goals.store.currencyRepository,
        goals.goals, SavedEntries(), handle
    ).apply { refresh("Trip") }

    @Test
    fun `the question where the money of a goal goes`() {
        goals.everyday("euros", "500", "EUR")
        val handle = SavedStateHandle()
        val page = openGoalPage(handle)
        page.startFinishing()
        assertThat(page.uiState.value.closing!!.hasChanges).isFalse()
        page.onClosingWalletSelected(goals.store.wallets.getValue("euros"))
        page.onClosingReceivedChanged("95")

        val second = handle.afterProcessDeath()
        val back = openGoalPage(second)
        val closing = back.uiState.value.closing!!
        assertThat(closing.isDeletion).isFalse()
        assertThat(closing.transfer.toWallet?.id).isEqualTo("euros")
        assertThat(closing.transfer.received).isEqualTo("95")
        assertThat(closing.hasChanges).isTrue()

        // Once it is answered it does not come back
        back.stopClosing()
        assertThat(openGoalPage(second.afterProcessDeath()).uiState.value.closing).isNull()
    }

    private fun openBill(handle: SavedStateHandle): BillViewModel {
        val rules: RecurringTransactionRepository = mockk { coEvery { getById("r") } answers { storedRule } }
        return BillViewModel(
            recurringRepository = rules,
            categoryRepository = mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food)) },
            walletRepository = mockk { coEvery { getAllWallets() } returns flowOf(listOf(cash, bank)) },
            debitCards = mockk { coEvery { usable() } returns emptyList() },
            answerBill = mockk { coEvery { add(any(), any(), any(), any(), any(), any()) } returns Result.success(true) },
            undoAddedBill = mockk(),
            reminderNotifier = mockk(relaxed = true),
            savedEntries = SavedEntries(),
            savedState = handle
        ).apply { start("r") }
    }

    @Test
    fun `the page of a bill`() {
        storedRule = rent.copy(asksFirst = true)
        check(
            open = ::openBill,
            hasChanges = { hasChanges },
            held = { uiState.value.run { listOf(amount, date) } },
            change = { onAmountChanged("512.40") },
            takeBack = { onAmountChanged("500.00") },
            save = { add() }
        )
    }

    @Test
    fun `what was typed for a bill is not put on the next one`() {
        storedRule = rent.copy(asksFirst = true)
        val handle = SavedStateHandle()
        openBill(handle).onAmountChanged("512.40")
        // Answered in its notification while the app was closed
        storedRule = storedRule.copy(nextIndex = 1)
        val next = openBill(handle.afterProcessDeath())
        assertThat(next.uiState.value.amount).isEqualTo("500.00")
        assertThat(runBlocking { next.hasChanges.first() }).isFalse()
    }

    // Transactions

    private val lunch = Transaction(
        id = "tx", amount = BigDecimal("12.50"), type = TransactionType.EXPENSE, description = "Lunch", categoryId = "food",
        fromWalletId = "bank", toWalletId = null, timestamp = 1_000L
    )

    private fun openEntry(
        handle: SavedStateHandle,
        transactionId: String? = null,
        repeatId: String? = null,
        wallets: List<Wallet> = listOf(cash, bank),
        open: AddTransactionViewModel.() -> Unit = { start(transactionId = transactionId, repeatId = repeatId) }
    ) = AddTransactionViewModel(
        addTransactionUseCase = mockk { coEvery { this@mockk(any(), any()) } returns Result.success(Unit) },
        getCategoriesUseCase = getCategories,
        getAllWalletsUseCase = mockk { coEvery { this@mockk() } returns flowOf(wallets) },
        getTransactionByIdUseCase = mockk { coEvery { this@mockk(any()) } returns lunch },
        updateTransactionUseCase = mockk { coEvery { this@mockk(any(), any()) } returns Result.success(Unit) },
        getCategoryByIdUseCase = mockk { coEvery { evenIfDeleted(any()) } returns food },
        getEntryHabitsUseCase = mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
        findDescriptionsUseCase = mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
        currencyRepository = currencies,
        savedEntries = SavedEntries(),
        instalmentsUseCase = mockk(),
        debitCardRepository = FakeDebitCards(),
        sharedExpense = noSharing(),
        savedState = handle
    ).apply(open)

    private fun AddTransactionUiState.fields() = listOf(type, amount, description, categoryId, sourceWallet, destinationWallet)

    @Test
    fun `the form for a new transaction`() = check(
        open = { openEntry(it) },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() },
        change = {
            onAmountChanged("4.20")
            onDescriptionChanged("Tea")
            onWalletSelected(bank)
        },
        takeBack = {
            onAmountChanged("")
            onDescriptionChanged("")
            onWalletSelected(cash)
        },
        save = { save() }
    )

    @Test
    fun `a sentence that has not filled in the form yet`() = check(
        open = { openEntry(it) },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() + uiState.value.sentence },
        change = {
            sentence.onOpen()
            sentence.onChanged("tea 4.20 yester")
        },
        takeBack = { sentence.onClose() },
        save = {
            sentence.onClose()
            onAmountChanged("4.20")
            save()
        }
    )

    @Test
    fun `a transaction that became a transfer and is an expense again`() = check(
        open = { openEntry(it) },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() },
        change = {
            onTypeSelected(TransactionType.TRANSFER)
            onAmountChanged("20")
            onWalletSelected(bank)
            onDestinationSelected(cash)
        },
        takeBack = {
            onTypeSelected(TransactionType.EXPENSE)
            onAmountChanged("")
            onWalletSelected(cash)
        },
        save = { save() }
    )

    @Test
    fun `the form for a transaction that exists`() = check(
        open = { openEntry(it, transactionId = "tx") },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() + uiState.value.timestamp },
        change = { onAmountChanged("13") },
        takeBack = { onAmountChanged("12.50") },
        save = { save() }
    )

    @Test
    fun `the form for a copy of a transaction`() = check(
        open = { openEntry(it, repeatId = "tx") },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() },
        change = { onDescriptionChanged("Lunch with Sam") },
        takeBack = { onDescriptionChanged("Lunch") },
        save = { save() }
    )

    @Test
    fun `photos of a new transaction would be lost, those of a stored one are safe`() {
        val new = openEntry(SavedStateHandle())
        new.onHasPhotosChanged(true)
        assertThat(runBlocking { new.hasChanges.first() }).isTrue()

        val stored = openEntry(SavedStateHandle(), transactionId = "tx")
        stored.onHasPhotosChanged(true)
        assertThat(runBlocking { stored.hasChanges.first() }).isFalse()
    }

    /** The camera takes the place of the app, which is when Android likes to close it. The photo is for this very form. */
    @Test
    fun `a form without anything on it keeps its id`() {
        val handle = SavedStateHandle()
        val form = openEntry(handle)
        val back = openEntry(handle.afterProcessDeath())
        assertThat(back.uiState.value.recordId).isEqualTo(form.uiState.value.recordId)
        assertThat(runBlocking { back.hasChanges.first() }).isFalse()
    }

    @Test
    fun `what 'Repeat' has made of a stored transaction is new, and asked about`() {
        val handle = SavedStateHandle()
        openEntry(handle, transactionId = "tx").repeat()
        val back = openEntry(handle.afterProcessDeath(), transactionId = "tx")
        assertThat(back.uiState.value.isEditMode).isFalse()
        assertThat(back.uiState.value.amount).isEqualTo("12.50")
        assertThat(runBlocking { back.hasChanges.first() }).isTrue()
    }

    // Debts with one person

    private fun withLent(): PersonDebtRepository = mockk { coEvery { getAll() } returns flowOf(listOf(lent)) }

    @Test
    fun `the form for a payment that can go to several debts`() = check(
        open = { handle ->
            PersonPaymentViewModel(
                debtRepository = withLent(),
                currencyRepository = currencies,
                getAllWalletsUseCase = getWallets,
                personDebtUseCase = mockk { coEvery { addPayments(any(), any(), any()) } returns Result.success(emptyList()) },
                savedEntries = SavedEntries(),
                savedState = handle
            ).apply { start("Sam", settlesUp = false) }
        },
        hasChanges = { hasChanges },
        held = { uiState.value.run { listOf(side, amount, wallet) } },
        change = {
            onAmountChanged("20")
            onWalletSelected(bank)
        },
        takeBack = {
            onAmountChanged("60.00")
            onWalletSelected(null)
        },
        save = { save() }
    )

    @Test
    fun `the payment on the page of a debt`() = check(
        open = { handle ->
            PersonDebtViewModel(
                debtRepository = withLent(),
                currencyRepository = currencies,
                getAllWalletsUseCase = getWallets,
                personDebtUseCase = mockk { coEvery { addPayment(any(), any(), any(), any()) } returns Result.success(DebtPayment("p", "d", BigDecimal.TEN, date = 1)) },
                sharedExpense = noSharing(),
                savedEntries = SavedEntries(),
                savedState = handle
            ).apply {
                start("d")
                // After a break it is open already
                if (uiState.value.payment == null) startPayment()
            }
        },
        hasChanges = { hasPaymentChanges },
        held = { uiState.value.payment!!.run { listOf(amount, walletId) } },
        change = {
            onPaymentAmountChanged("20")
            onPaymentWalletSelected(cash)
        },
        takeBack = {
            onPaymentAmountChanged("60.00")
            onPaymentWalletSelected(null)
        },
        save = { savePayment() }
    )

    @Test
    fun `the name of a person`() = check(
        open = { handle ->
            PersonViewModel(
                debtRepository = withLent(),
                currencyRepository = currencies,
                attachmentRepository = mockk { every { observeRecordsWithPhotos() } returns flowOf(emptySet()) },
                personDebtUseCase = mockk { coEvery { rename(any(), any()) } returns Result.success(Unit) },
                savedState = handle
            ).apply {
                start("Sam")
                if (uiState.value.rename == null) startRenaming()
            }
        },
        hasChanges = { hasNewName },
        held = { listOf(uiState.value.rename?.text) },
        change = { onNewNameChanged("Samuel") },
        takeBack = { onNewNameChanged("Sam") },
        save = { saveName() }
    )

    @Test
    fun `the parts of a transaction in several categories`() = check(
        open = { openEntry(it) },
        hasChanges = { hasChanges },
        held = { uiState.value.fields() + uiState.value.parts },
        change = {
            split.onSplit()
            onAmountChanged("20")
            split.onAmountChanged(0, "12")
            split.onCategorySelected(0, food)
            split.onCategorySelected(1, food)
            split.onNoteChanged(1, "Bread")
        },
        takeBack = {
            split.onUseOneCategory()
            split.onSplit()
            split.onRemove(0)
            onAmountChanged("")
        },
        save = { save() }
    )
}
