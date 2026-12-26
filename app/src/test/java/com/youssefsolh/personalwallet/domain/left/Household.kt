package com.youssefsolh.personalwallet.domain.left

import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.planned.PlannedItem
import com.youssefsolh.personalwallet.domain.planned.PlannedItems
import com.youssefsolh.personalwallet.domain.planned.PlannedSource
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.shortfall.ObserveShortfallsUseCase
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallOutlook
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveForecastUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FakeForecastSettings
import com.youssefsolh.personalwallet.testutil.FakePayDaySettings
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import java.math.BigDecimal

/**
 * The money and the plans of somebody, for the tests of what is left until pay day. The month starts on
 * the 25th, which is pay day, unless a test says something else. Amounts are in dollars.
 */
class Household(private val time: FixedTime, monthStart: Int = 25) {

    val store = InMemoryWalletStore().apply {
        addCurrency("USD", "1", isDefault = true)
        // One dollar is half a euro
        addCurrency("EUR", "0.5")
        addCurrency("XXX", "0")
    }
    val budgets = linkedMapOf<String, Budget>()
    val periodSettings = FakePeriodSettings(monthStart, isChosen = true)
    val payDaySettings = FakePayDaySettings()

    private val budgetRepository = object : BudgetRepository {
        override suspend fun getBudgets(): Flow<List<Budget>> = flowOf(budgets.values.toList())
        override suspend fun setBudget(budget: Budget) { budgets[budget.id] = budget }
        override suspend fun deleteBudget(id: String) { budgets.remove(id) }
    }
    private val categoryRepository: CategoryRepository = mockk {
        coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(
            listOf(
                category("food"), category("fruit", "food"), category("bread", "food"), category("fuel"), category("rent"),
                category("salary", type = TransactionType.INCOME)
            )
        )
    }

    private fun category(id: String, parent: String? = null, type: TransactionType = TransactionType.EXPENSE) =
        Category(id = id, name = id, icon = "🍎", color = "#000000", type = type, parentId = parent)

    private val getPeriods = GetPeriodsUseCase(periodSettings)
    val observe = ObserveLeftUseCase(
        store.walletRepository, store.currencyRepository, categoryRepository, store.recurringRepository,
        store.personDebtRepository, budgetRepository, store.transactionRepository,
        GetBudgetStatusUseCase(
            budgetRepository, categoryRepository, store.currencyRepository,
            ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository), getPeriods
        ),
        getPeriods, periodSettings, payDaySettings, PlannedItems(setOf(Plans()))
    )

    /** What another part of the app has planned. */
    var items = emptyList<PlannedItem>()

    private inner class Plans : PlannedSource {
        override fun observe(now: () -> Long, until: Long): Flow<List<PlannedItem>> = flow { emit(items) }
    }

    val dailyWork = FakeDailyWork()
    val observeShortfalls = ObserveShortfallsUseCase(
        store.walletRepository, store.currencyRepository, categoryRepository, store.recurringRepository, store.personDebtRepository,
        store.transactionRepository, dailyWork, PlannedItems(setOf(Plans()))
    )

    suspend fun outlook(now: String): ShortfallOutlook = observeShortfalls.outlook { time.at(now) }.first()

    suspend fun shortfalls(now: String): List<Shortfall> = observeShortfalls { time.at(now) }.first()

    val forecastSettings = FakeForecastSettings()
    val observeForecast = ObserveForecastUseCase(
        store.walletRepository, store.currencyRepository, store.recurringRepository, store.personDebtRepository,
        store.transactionRepository, getPeriods, forecastSettings, PlannedItems(setOf(Plans()))
    )

    suspend fun forecast(now: String): Forecast = observeForecast { time.at(now) }.first()

    suspend fun overview(now: String): LeftOverview = observe { time.at(now) }.first()

    suspend fun left(now: String): LeftUntilPayDay = overview(now).left!!

    fun day(date: String): Long = LocalDays.number(time.at(date))

    fun wallet(id: String, balance: String, currency: String = "USD", isInTotal: Boolean = true) {
        store.addWallet(id, balance, currency)
        store.wallets[id] = store.wallets.getValue(id).copy(isInTotal = isInTotal)
    }

    fun goal(id: String, saved: String) {
        store.addWallet(id, saved)
        store.wallets[id] = store.wallets.getValue(id).copy(kind = WalletKind.SAVINGS, goalAmount = BigDecimal("5000"))
    }

    /** A credit card on which nothing is owed yet. */
    fun card(id: String, statement: Int?, due: Int?, currency: String = "USD") {
        store.addWallet(id, "0", currency)
        store.wallets[id] = store.wallets.getValue(id).copy(kind = WalletKind.CARD, statementDay = statement, dueDay = due)
    }

    fun change(id: String, change: (Wallet) -> Wallet) {
        store.wallets[id] = change(store.wallets.getValue(id))
    }

    /** Something that repeats. It takes money out of the bank unless something else is said. */
    fun rule(
        id: String,
        amount: String,
        on: String,
        type: TransactionType = TransactionType.EXPENSE,
        from: String? = "bank",
        to: String? = null,
        every: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
        category: String = "rent",
        until: String? = null,
        asksFirst: Boolean = false,
        change: RecurringTransaction.() -> RecurringTransaction = { this }
    ) {
        store.recurring[id] = RecurringTransaction(
            id = id, amount = BigDecimal(amount), type = type, description = id, categoryId = category,
            fromWalletId = from.takeIf { type != TransactionType.INCOME }, toWalletId = to, frequency = every,
            startDate = time.at(on), endDate = until?.let { time.at(it) }, asksFirst = asksFirst
        ).change()
    }

    fun transfer(id: String, amount: String, on: String, from: String, to: String) =
        rule(id, amount, on, TransactionType.TRANSFER, from, to, category = SystemCategories.TRANSFER)

    fun income(
        id: String,
        amount: String,
        on: String,
        to: String = "bank",
        every: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
        asksFirst: Boolean = false,
        change: RecurringTransaction.() -> RecurringTransaction = { this }
    ) = rule(id, amount, on, TransactionType.INCOME, from = null, to, every, category = "salary", asksFirst = asksFirst, change = change)

    fun debt(person: String, amount: String, due: String?, direction: DebtDirection = DebtDirection.BORROWED, currency: String = "USD") {
        store.personDebts[person] = PersonDebt(
            id = person, person = person, direction = direction, amount = BigDecimal(amount), currency = currency,
            date = time.at("2026-01-02"), dueDate = due?.let { time.at(it) }
        )
    }

    fun budget(
        amount: String,
        category: String = "food",
        period: BudgetPeriod = BudgetPeriod.MONTH,
        countedFrom: String? = null,
        carriesOver: Boolean = false,
        since: String = "2026-03-01T12:00",
        currency: String = "USD"
    ) {
        budgets[category] = Budget(
            id = category, categoryId = category, amount = BigDecimal(amount), currency = currency, createdAt = time.at(since),
            updatedAt = time.at(since), period = period, startDate = countedFrom?.let { time.at(it) }, carriesOver = carriesOver
        )
    }

    /** Something that was bought, or is written down for a later day. The money has left the balance either way. */
    fun spend(amount: String, on: String, category: String = "food", from: String = "bank") =
        book(amount, on, TransactionType.EXPENSE, category, from, to = null)

    fun earn(amount: String, on: String, to: String = "bank") = book(amount, on, TransactionType.INCOME, "salary", from = null, to)

    fun move(amount: String, on: String, from: String, to: String, arrived: String = amount) =
        book(amount, on, TransactionType.TRANSFER, SystemCategories.TRANSFER, from, to, BigDecimal(arrived))

    private var count = 0

    private fun book(
        amount: String, on: String, type: TransactionType, category: String, from: String?, to: String?, arrived: BigDecimal? = null
    ) {
        val id = "t${count++}"
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = id, categoryId = category, fromWalletId = from,
            toWalletId = to, timestamp = time.at(on), destinationAmount = arrived
        )
        from?.let { change(it) { wallet -> wallet.copy(balance = wallet.balance - BigDecimal(amount)) } }
        to?.let { change(it) { wallet -> wallet.copy(balance = wallet.balance + (arrived ?: BigDecimal(amount))) } }
    }
}
