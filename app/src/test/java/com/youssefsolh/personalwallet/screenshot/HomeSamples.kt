package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionList
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.BalanceMismatch
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.MonthSpending
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpcomingEntry
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckRoute
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckUiState
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeUiState
import com.youssefsolh.personalwallet.presentation.home.ListFilters
import com.youssefsolh.personalwallet.presentation.home.TransactionPeriod
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.util.TimeZone

/**
 * The middle of a month in one household, for the pictures of Home, of the lists and of what opens
 * from them. The app's own code puts the lists together, so that the pictures show what it makes
 * of the data.
 */
object HomeSamples {
    private const val NOW = SampleData.NOW
    private const val HOUR = 60L * 60 * 1000
    private const val DAY = 24 * HOUR
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private const val FOOD = "expense_food"
    private const val GROCERIES = "expense_groceries"
    private const val RESTAURANTS = "expense_restaurants"
    private const val COFFEE = "expense_coffee"
    private const val TRANSPORT = "expense_transport"
    private const val RENT = "expense_rent"

    /** The app's own categories, three of them below "Food & Dining". */
    val categories: List<Category> = DefaultCategories.getDefaultCategories().map {
        if (it.id in setOf(GROCERIES, RESTAURANTS, COFFEE)) it.copy(parentId = FOOD) else it
    } + SystemCategories.all()

    private val byId = categories.associateBy { it.id }

    private val lira = Currency(
        code = "LBP", name = "Lebanese Pound", symbol = "ل.ل", exchangeRateToDefault = BigDecimal.ZERO, decimals = 0
    )
    private val currencies = listOf(SampleData.usd, SampleData.eur, lira)

    private val transactions = listOf(
        spent("shop", "84.30", GROCERIES, NOW - HOUR, "Weekly shop"),
        spent("coffee", "4.80", COFFEE, NOW - 2 * HOUR, wallet = "w4"),
        spent("dinner", "23.50", RESTAURANTS, NOW - DAY),
        spent("bus", "45.00", TRANSPORT, NOW - DAY - 3 * HOUR, "Bus pass"),
        Transaction(
            id = "salary", amount = BigDecimal("3200.00"), type = TransactionType.INCOME, description = "March salary",
            categoryId = "income_salary", fromWalletId = null, toWalletId = "w1", timestamp = NOW - 3 * DAY
        ),
        moved("saved", "500.00", "w1", "w2", NOW - 3 * DAY - HOUR),
        spent("milk", "31.15", GROCERIES, NOW - 4 * DAY),
        moved("rest", "100.00", "w3", "w1", NOW - 4 * DAY - 2 * HOUR, "Unused holiday money", arrived = "108.70"),
        spent("train", "54.00", "expense_travel", NOW - 6 * DAY, "Train to Bergen", wallet = "w3"),
        moved("sam", "60.00", "w1", "w4", NOW - 9 * DAY, "For the market stall").copy(isDebt = true),
        spent("correction", "12.45", SystemCategories.ADJUSTMENT_EXPENSE, NOW - 12 * DAY),
        spent("rent", "1200.00", RENT, NOW - 14 * DAY, "Rent"),
        spent("power", "64.90", "expense_utilities", NOW - 14 * DAY - HOUR, "Electricity"),
        spent("concert", "90.00", "expense_entertainment", NOW - 23 * DAY, "Concert")
    )

    private val store = InMemoryWalletStore().apply {
        this@HomeSamples.currencies.forEach { currencies[it.code] = it }
        SampleData.wallets.forEach { wallets[it.id] = it }
        this@HomeSamples.transactions.forEach { transactions[it.id] = it }
    }

    private val categoryRepository: CategoryRepository = mockk {
        coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(this@HomeSamples.categories)
    }

    private fun list(filter: TransactionFilter = TransactionFilter(), limit: Int? = null): TransactionList = runBlocking {
        val listTransactions = ListTransactionsUseCase(
            store.transactionRepository, categoryRepository, store.walletRepository, store.currencyRepository, photosOf("shop"), store.personDebtRepository
        )
        listTransactions(filter, limit, utc).first()
    }

    /** One of the transactions as it is in a list. */
    fun listed(id: String): ListedTransaction = list().rows.first { it.id == id }

    // Home

    val home = HomeUiState(
        total = TotalBalance.of(SampleData.wallets, currencies, SampleData.usd),
        unit = SampleData.usd.unit,
        currencyCode = SampleData.usd.code,
        isTotalConverted = true,
        spending = MonthSpending(BigDecimal("1512.35"), spentBefore = BigDecimal("1354.40"), unit = SampleData.usd.unit),
        latest = list(limit = 5).rows,
        wallets = SampleData.wallets,
        today = NOW,
        isLoading = false
    )

    /** The app was opened for the first time: no wallet yet. */
    val homeWithoutWallet = HomeUiState(
        unit = SampleData.usd.unit,
        currencyCode = SampleData.usd.code,
        today = NOW,
        isLoading = false
    )

    /** The first wallet is there, and nothing in it. */
    val homeNew = SampleData.wallets.last().copy(balance = BigDecimal.ZERO).let { cash ->
        homeWithoutWallet.copy(total = TotalBalance.of(listOf(cash), currencies, SampleData.usd), wallets = listOf(cash))
    }

    private val goal = Wallet(
        id = "g1", name = "Summer in Norway", balance = BigDecimal("1250.00"), currency = "USD", currencySymbol = "$",
        kind = WalletKind.SAVINGS
    )
    private val stall = Wallet(
        id = "w5", name = "Market stall", balance = BigDecimal("312.40"), currency = "USD", currencySymbol = "$", isInTotal = false
    )
    private val oldAccount = Wallet(
        id = "w6", name = "Old account", balance = BigDecimal("1500000"), currency = "LBP", currencySymbol = "ل.ل", currencyDecimals = 0
    )

    /** Everything Home can have to say, at once. */
    val homeFull = home.copy(
        total = TotalBalance.of(SampleData.wallets + goal + stall + oldAccount, currencies, SampleData.usd),
        notice = HomeNotice(
            importance = HomeNotice.Importance.DATA_AT_RISK,
            title = uiText(R.string.notice_balances_title),
            text = uiText(R.string.notice_balances_text),
            actionLabel = uiText(R.string.notice_balances_action),
            destination = BalanceCheckRoute
        ),
        spending = home.spending?.copy(withoutRate = listOf("LBP")),
        budgets = listOf(
            budget(RESTAURANTS, limit = "150.00", spent = "182.40"),
            budget(FOOD, limit = "600.00", spent = "541.25"),
            budget(TRANSPORT, limit = "120.00", spent = "98.00")
        ),
        upcoming = listOf(
            upcoming("u1", "Rent", "1200.00", RENT, NOW - DAY, isWaiting = true),
            upcoming("u2", "", "35.00", "expense_fitness", NOW + 2 * DAY),
            upcoming("u3", "Salary", "3200.00", "income_salary", NOW + 5 * DAY, type = TransactionType.INCOME)
        ),
        wallets = SampleData.wallets + stall + oldAccount
    )

    // Lists

    private val allTransactions = list().let { all ->
        TransactionSearchState(
            days = all.days, unit = all.unit, categories = categories, wallets = SampleData.wallets, today = NOW, isLoading = false
        )
    }

    val transactionsTab = allTransactions

    /** What was spent on food this month, subcategories included. */
    val found = run {
        val filters = ListFilters(categoryId = FOOD, period = TransactionPeriod.THIS_MONTH)
        val filter = TransactionFilter(categoryIds = CategoryTree(categories).withChildren(FOOD), start = NOW - 15 * DAY)
        val rows = list(filter)
        val sums = runBlocking {
            SumTransactionsUseCase(store.transactionRepository, store.walletRepository, store.currencyRepository)(filter).first()
        }
        allTransactions.copy(filters = filters, days = rows.days, sums = sums)
    }

    val nothingFound = allTransactions.copy(text = "Aquarium", days = emptyList())

    /** The filters of a list of days the user has picked. */
    val pickedDays = allTransactions.copy(
        filters = ListFilters(
            type = TransactionType.EXPENSE,
            period = TransactionPeriod.CUSTOM,
            days = ReportBuckets.Range(NOW - 6 * DAY, NOW),
            walletId = "w1",
            categoryId = FOOD
        )
    )

    /** What was paid with one of two cards. */
    val paidWithCard = run {
        val visa = DebitCard("visa", "w1", "Visa debit")
        val rows = list(TransactionFilter(type = TransactionType.EXPENSE, walletId = "w1"))
        allTransactions.copy(days = rows.days, filters = ListFilters(debitCardId = visa.id), debitCards = listOf(visa, DebitCard("master", "w1", "Travel card")))
    }

    val walletDetail = list(TransactionFilter(walletId = "w1")).let { all ->
        WalletDetailUiState(
            wallet = SampleData.wallets.first(),
            list = allTransactions.copy(days = all.days, unit = all.unit)
        )
    }

    val balanceCheck = BalanceCheckUiState(
        wallets = listOf(
            BalanceMismatch(SampleData.wallets[0], calculated = BigDecimal("2366.45")),
            BalanceMismatch(SampleData.wallets[2], calculated = BigDecimal("694.20"))
        ),
        isLoading = false
    )

    /** The month in Reports, with "Food & Dining" opened up. */
    val reports = SampleData.reports.let { state ->
        val food = CategorySpending(
            categoryId = FOOD, category = byId[FOOD], totalAmount = BigDecimal("681.25"), transactionCount = 16, share = 0.3118,
            parts = listOf(
                part(GROCERIES, "412.35", 9, 0.1887),
                part(RESTAURANTS, "210.90", 5, 0.0965),
                part(FOOD, "58.00", 2, 0.0265)
            )
        )
        val others = state.report?.categories.orEmpty().filterNot { it.categoryId == GROCERIES || it.categoryId == RESTAURANTS }
        state.copy(
            report = state.report?.copy(
                categories = (others + food).sortedByDescending { it.totalAmount },
                withoutRate = listOf("LBP")
            ),
            openCategories = setOf(FOOD)
        )
    }

    private fun part(category: String, amount: String, count: Int, share: Double) =
        CategorySpending(category, byId[category], BigDecimal(amount), transactionCount = count, share = share)

    private fun spent(id: String, amount: String, category: String, time: Long, description: String = "", wallet: String = "w1") =
        Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = description,
            categoryId = category, fromWalletId = wallet, toWalletId = null, timestamp = time
        )

    private fun moved(
        id: String, amount: String, from: String, to: String, time: Long, description: String = "", arrived: String? = null
    ) = Transaction(
        id = id, amount = BigDecimal(amount), type = TransactionType.TRANSFER, description = description,
        categoryId = SystemCategories.TRANSFER, fromWalletId = from, toWalletId = to, timestamp = time,
        destinationAmount = arrived?.let { BigDecimal(it) }
    )

    private fun budget(category: String, limit: String, spent: String) = BudgetStatus(
        budget = Budget(id = "b-$category", categoryId = category, amount = BigDecimal(limit), currency = "USD"),
        category = byId[category],
        limit = BigDecimal(limit),
        spent = BigDecimal(spent),
        start = NOW - 15 * DAY,
        end = NOW + 16 * DAY
    )

    private fun upcoming(
        id: String,
        description: String,
        amount: String,
        category: String,
        date: Long,
        isWaiting: Boolean = false,
        type: TransactionType = TransactionType.EXPENSE
    ): UpcomingEntry {
        val wallet = SampleData.wallets.first()
        val isIncome = type == TransactionType.INCOME
        return UpcomingEntry(
            rule = RecurringTransaction(
                id = id, amount = BigDecimal(amount), type = type, description = description, categoryId = category,
                fromWalletId = wallet.id.takeUnless { isIncome }, toWalletId = wallet.id.takeIf { isIncome },
                frequency = RecurrenceFrequency.MONTHLY, startDate = date, asksFirst = isWaiting
            ),
            category = byId[category],
            fromWallet = wallet.takeUnless { isIncome },
            toWallet = wallet.takeIf { isIncome },
            date = date,
            isWaiting = isWaiting
        )
    }
}
