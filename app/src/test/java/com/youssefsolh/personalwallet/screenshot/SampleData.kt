package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.presentation.viewmodel.EditPersonDebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtRow
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.presentation.viewmodel.RateInput
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AllTransactionsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AllTransactionsRow
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupUiState
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportBucket
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtRow
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.TransferUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletListUiState
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.viewmodel.CategoryListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.CurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.SettingsUiState
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone

/** Fixed data for the screenshot tests. Nothing here depends on the clock or the machine. */
object SampleData {

    /** 15 March 2026, 10:30 UTC. Every date in the screenshots is derived from this. */
    const val NOW = 1_773_570_600_000L

    val usd = Currency(
        code = "USD",
        name = "US Dollar",
        symbol = "$",
        isDefault = true,
        isSystemCurrency = true,
        createdAt = NOW,
        updatedAt = NOW
    )

    val eur = Currency(
        code = "EUR",
        name = "Euro",
        symbol = "€",
        exchangeRateToDefault = BigDecimal("0.92"),
        isSystemCurrency = true,
        createdAt = NOW,
        updatedAt = NOW,
        lastRateUpdate = NOW - 60_000L
    )

    val wallets = listOf(
        wallet("w1", "Everyday account", "2450.75"),
        wallet("w2", "Savings", "12800.00"),
        wallet("w3", "Travel fund", "640.20", currency = eur),
        wallet("w4", "Cash", "85.00")
    )

    val dashboard = WalletListUiState(
        wallets = wallets,
        totalBalance = TotalBalance(BigDecimal("16031.62")),
        isLoading = false,
        defaultCurrency = usd
    )

    val dashboardEmpty = WalletListUiState(
        wallets = emptyList(),
        totalBalance = TotalBalance(BigDecimal.ZERO),
        isLoading = false,
        defaultCurrency = usd
    )

    private const val HOUR = 60L * 60 * 1000
    private const val DAY = 24 * HOUR

    private val groceries = category("expense_groceries", "Groceries", "🛒", "#43A047", TransactionType.EXPENSE)
    private val restaurants = category("expense_restaurants", "Restaurants", "🍽️", "#FB8C00", TransactionType.EXPENSE)
    private val transport = category("expense_transport", "Transport", "🚌", "#1E88E5", TransactionType.EXPENSE)
    private val salary = category("income_salary", "Salary", "💼", "#2E7D32", TransactionType.INCOME)
    private val systemCategories = SystemCategories.all().associateBy { it.id }

    val expenseCategories = listOf(groceries, restaurants, transport)

    /** The everyday account with one of each kind of row the list can show. */
    val walletDetail = WalletDetailUiState(
        wallet = wallets[0],
        transactions = listOf(
            row(
                transaction("t1", "84.30", TransactionType.EXPENSE, "Weekly shop", groceries.id, from = "w1", at = NOW - 2 * HOUR),
                groceries
            ),
            row(
                transaction("t2", "23.50", TransactionType.EXPENSE, "", restaurants.id, from = "w1", at = NOW - DAY),
                restaurants
            ),
            row(
                transaction("t3", "3200.00", TransactionType.INCOME, "March salary", salary.id, to = "w1", at = NOW - 3 * DAY),
                salary
            ),
            row(
                transaction("t4", "500.00", TransactionType.TRANSFER, "", SystemCategories.TRANSFER, from = "w1", to = "w2", at = NOW - 4 * DAY),
                systemCategories[SystemCategories.TRANSFER],
                otherWalletName = "Savings"
            ),
            row(
                transaction(
                    "t5", "100.00", TransactionType.TRANSFER, "Unused holiday money", SystemCategories.TRANSFER,
                    from = "w3", to = "w1", at = NOW - 6 * DAY, destinationAmount = "108.70"
                ),
                systemCategories[SystemCategories.TRANSFER],
                otherWalletName = "Travel fund"
            ),
            row(
                transaction(
                    "t6", "60.00", TransactionType.TRANSFER, "Lent to Sam", SystemCategories.TRANSFER,
                    from = "w1", to = "w4", at = NOW - 9 * DAY, isDebt = true
                ),
                systemCategories[SystemCategories.TRANSFER],
                otherWalletName = "Cash"
            ),
            row(
                transaction("t7", "12.45", TransactionType.EXPENSE, "", SystemCategories.ADJUSTMENT_EXPENSE, from = "w1", at = NOW - 12 * DAY),
                systemCategories[SystemCategories.ADJUSTMENT_EXPENSE]
            )
        ),
        categories = expenseCategories + salary,
        isLoading = false
    )

    /** A half-filled expense, as the form looks while someone is using it. */
    val addTransaction = AddTransactionUiState(
        type = TransactionType.EXPENSE,
        amount = "84.30",
        description = "Weekly shop",
        categoryId = groceries.id,
        timestamp = NOW,
        categories = expenseCategories,
        allWallets = wallets,
        sourceWalletId = "w1"
    )

    /** A transfer between currencies, which shows the amount that will arrive. */
    val transfer = TransferUiState(
        wallets = wallets,
        currencies = listOf(usd, eur),
        fromWalletId = "w1",
        toWalletId = "w3",
        amount = "200",
        description = "",
        isLoading = false
    )

    private val rent = category("expense_rent", "Rent", "🏠", "#8E24AA", TransactionType.EXPENSE)
    private val utilities = category("expense_utilities", "Utilities", "💡", "#F9A825", TransactionType.EXPENSE)
    private val travel = category("expense_travel", "Travel", "✈️", "#00ACC1", TransactionType.EXPENSE)
    private val health = category("expense_health", "Health", "💊", "#E53935", TransactionType.EXPENSE)

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    /** March 2026 so far, by week: the weeks still to come are empty. */
    private val previousMonth = PeriodTotals(BigDecimal("3650.00"), BigDecimal("1980.10"), isPartial = true)

    val reports: ReportsUiState = run {
        val month = ReportBuckets.unitContaining(NOW, ReportGranularity.MONTH, utc, Calendar.SUNDAY)
        reportState(
            period = ReportPeriod.MONTH,
            range = month,
            granularity = ReportGranularity.WEEK,
            amounts = listOf(
                "0.00" to "1486.20",
                "3200.00" to "392.75",
                "450.00" to "305.45",
                "0.00" to "0.00",
                "0.00" to "0.00"
            ),
            spending = listOf(
                Triple(rent, "1200.00", 1),
                Triple(groceries, "412.35", 9),
                Triple(restaurants, "268.90", 7),
                Triple(utilities, "160.00", 2),
                Triple(transport, "143.15", 12)
            ),
            canGoForward = false
        ).copy(previous = previousMonth)
    }

    /** All of 2025 by month, with amounts large enough for the axis to count in thousands. */
    val reportsYear: ReportsUiState = run {
        val year = ReportBuckets.unitContaining(NOW - 365 * DAY, ReportGranularity.YEAR, utc, Calendar.SUNDAY)
        reportState(
            period = ReportPeriod.YEAR,
            range = year,
            granularity = ReportGranularity.MONTH,
            amounts = listOf(
                "3200.00" to "2710.40",
                "3200.00" to "2385.15",
                "3650.00" to "2590.80",
                "3200.00" to "2444.25",
                "3200.00" to "3120.60",
                "12400.00" to "2876.90",
                "3200.00" to "4310.75",
                "3350.00" to "2695.30",
                "3200.00" to "2512.45",
                "3200.00" to "2630.10",
                "3200.00" to "2988.65",
                "4100.00" to "3905.20"
            ),
            spending = listOf(
                Triple(rent, "14400.00", 12),
                Triple(groceries, "6120.45", 118),
                Triple(travel, "4980.30", 9),
                Triple(restaurants, "3890.75", 86),
                Triple(utilities, "2140.60", 24),
                Triple(transport, "1986.20", 141),
                Triple(health, "1652.25", 31)
            ),
            canGoForward = true
        )
    }

    /** One plain debt, one between currencies, and one whose other wallet has been deleted. */
    val debts = DebtUiState(
        debts = listOf(
            DebtRow(
                debt = transaction(
                    "d1", "60.00", TransactionType.TRANSFER, "Lent to Sam", SystemCategories.TRANSFER,
                    from = "w1", to = "w4", at = NOW - 9 * DAY, isDebt = true
                ),
                fromWallet = wallets[0],
                toWallet = wallets[3]
            ),
            DebtRow(
                debt = transaction(
                    "d2", "250.00", TransactionType.TRANSFER, "Flight deposit, to pay back after the trip", SystemCategories.TRANSFER,
                    from = "w2", to = "w3", at = NOW - 20 * DAY, isDebt = true, destinationAmount = "230.00"
                ),
                fromWallet = wallets[1],
                toWallet = wallets[2]
            ),
            DebtRow(
                debt = transaction(
                    "d3", "40.00", TransactionType.TRANSFER, "Float for the market stall", SystemCategories.TRANSFER,
                    from = "w4", to = "gone", at = NOW - 41 * DAY, isDebt = true
                ),
                fromWallet = wallets[3],
                toWallet = null
            )
        ),
        isLoading = false
    )

    /**
     * A report over [range] cut into steps of [granularity], with one pair of income and
     * spending per step in [amounts]. The totals are added up from them.
     */
    private fun reportState(
        period: ReportPeriod,
        range: ReportBuckets.Range,
        granularity: ReportGranularity,
        amounts: List<Pair<String, String>>,
        spending: List<Triple<Category, String, Int>>,
        canGoForward: Boolean
    ): ReportsUiState {
        val steps = ReportBuckets.split(range.start, range.end, granularity, utc, Calendar.SUNDAY)
        check(steps.size == amounts.size) { "${steps.size} steps but ${amounts.size} amounts" }
        val buckets = steps.zip(amounts) { step, (income, expense) ->
            ReportBucket(start = step.start, end = step.end, income = BigDecimal(income), expense = BigDecimal(expense))
        }
        val totalExpense = buckets.fold(BigDecimal.ZERO) { sum, bucket -> sum + bucket.expense }
        return ReportsUiState(
            period = period,
            startDate = range.start,
            endDate = range.end,
            hasPeriod = true,
            canGoForward = canGoForward,
            isLoading = false,
            report = Report(
                startDate = range.start,
                endDate = range.end,
                currencyCode = usd.code,
                unit = usd.unit,
                totalIncome = buckets.fold(BigDecimal.ZERO) { sum, bucket -> sum + bucket.income },
                totalExpense = totalExpense,
                categories = spending.map { (category, amount, count) ->
                    CategorySpending(
                        categoryId = category.id,
                        category = category,
                        totalAmount = BigDecimal(amount),
                        transactionCount = count,
                        share = BigDecimal(amount).divide(totalExpense, 4, RoundingMode.HALF_UP).toDouble()
                    )
                },
                buckets = buckets,
                granularity = granularity,
                hasConvertedAmounts = true,
                transactionCount = spending.sumOf { it.third } + amounts.count { BigDecimal(it.first).signum() > 0 }
            )
        )
    }

    private fun category(id: String, name: String, icon: String, color: String, type: TransactionType) = Category(
        id = id,
        name = name,
        icon = icon,
        color = color,
        type = type,
        isDefault = true,
        createdAt = NOW,
        updatedAt = NOW
    )

    private fun transaction(
        id: String,
        amount: String,
        type: TransactionType,
        description: String,
        categoryId: String,
        from: String? = null,
        to: String? = null,
        at: Long,
        isDebt: Boolean = false,
        destinationAmount: String? = null
    ) = Transaction(
        id = id,
        amount = BigDecimal(amount),
        type = type,
        description = description,
        categoryId = categoryId,
        fromWalletId = from,
        toWalletId = to,
        isDebt = isDebt,
        timestamp = at,
        createdAt = at,
        updatedAt = at,
        destinationAmount = destinationAmount?.let { BigDecimal(it) }
    )

    private fun row(transaction: Transaction, category: Category?, otherWalletName: String? = null) =
        TransactionWithCategory(
            transaction = transaction,
            category = category,
            currentWalletId = "w1",
            unit = usd.unit,
            otherWalletName = otherWalletName
        )

    private fun wallet(id: String, name: String, balance: String, currency: Currency = usd) = Wallet(
        id = id,
        name = name,
        balance = BigDecimal(balance),
        currency = currency.code,
        currencySymbol = currency.shownSymbol,
        currencyDecimals = currency.decimals,
        createdAt = NOW,
        updatedAt = NOW
    )

    private val categories = listOf(
        Category(id = "c-hobbies", name = "Hobbies", icon = "🎨", color = "#009688", type = TransactionType.EXPENSE, isCustom = true),
        Category(id = "expense_groceries", name = "Groceries", icon = "🛒", color = "#43A047", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = "expense_travel", name = "Travel", icon = "✈️", color = "#00ACC1", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = "c-market", name = "Market stall", icon = "🛍️", color = "#FFC107", type = TransactionType.INCOME, isCustom = true),
        Category(id = "income_salary", name = "Salary", icon = "💼", color = "#2E7D32", type = TransactionType.INCOME, isDefault = true)
    )

    val categoryList = CategoryListUiState(
        expense = categories.filter { it.type == TransactionType.EXPENSE },
        income = categories.filter { it.type == TransactionType.INCOME },
        isLoading = false
    )

    val currencyList = CurrencyUiState(
        currencies = listOf(
            usd,
            eur,
            Currency(code = "LBP", name = "Lebanese Pound", symbol = "ل.ل", exchangeRateToDefault = BigDecimal("89500")),
            Currency(code = "KWD", name = "Kuwaiti Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal("0.30712345"), isManualRate = true)
        ),
        autoRates = true,
        ratesUpdatedAt = NOW,
        isLoading = false
    )

    /** The pound was saved long ago, so its online rate looks like a mistake. */
    val currencyListWithRateToCheck = currencyList.copy(
        currencies = currencyList.currencies.map {
            if (it.code == "LBP") it.copy(exchangeRateToDefault = BigDecimal("1507.5")) else it
        },
        skippedRates = listOf(SkippedRate(code = "LBP", baseCode = "USD", rate = BigDecimal("89500")))
    )

    val addCurrency = AddCurrencyUiState(
        inApp = listOf(usd, eur),
        isOwn = true,
        code = "PTS",
        name = "Bonus points",
        decimals = 0,
        rate = RateInput("250"),
        symbolError = UiText.Resource(R.string.error_currency_symbol_required),
        isLoading = false
    )

    val settings = SettingsUiState(
        lastBackupTimestamp = NOW,
        defaultCurrency = "USD",
        versionName = "1.0",
        versionCode = 1
    )

    val backupNotConnected = BackupUiState()

    val backupNotConnectedAnyMore = BackupUiState(
        autoBackup = AutoBackupSettings(AutoBackupInterval.WEEKLY, lastFailed = true),
        otherAccounts = listOf(OtherAccount("someone-else", walletCount = 3, lastChange = NOW - 400 * DAY))
    )

    val backup = BackupUiState(
        driveAccount = "alex@example.com",
        lastBackup = NOW,
        undoableRestore = NOW - DAY,
        autoBackup = AutoBackupSettings(AutoBackupInterval.WEEKLY),
        backups = listOf(
            DriveBackupInfo(id = "b2", name = "b2.json", timestamp = NOW, size = 48_000),
            DriveBackupInfo(id = "b1", name = "b1.json", timestamp = NOW - 7 * DAY, size = 45_000)
        )
    )

    val budgets = BudgetsUiState(
        month = ReportBuckets.unitContaining(NOW, ReportGranularity.MONTH, utc, Calendar.SUNDAY).let { month ->
            GetBudgetStatusUseCase.Month(
                start = month.start,
                end = month.end,
                currencyCode = "USD",
                unit = usd.unit,
                budgets = listOf(
                    budget(restaurants, limit = "150.00", spent = "182.40"),
                    budget(groceries, limit = "400.00", spent = "312.75"),
                    budget(categories.first(), limit = "80.00", spent = "0.00")
                )
            )
        },
        isLoading = false
    )

    private fun budget(category: Category, limit: String, spent: String) = BudgetStatus(
        budget = Budget(id = "b-${category.id}", categoryId = category.id, amount = BigDecimal(limit), currency = "USD"),
        category = category,
        limit = BigDecimal(limit),
        spent = BigDecimal(spent)
    )

    val recurring = RecurringListUiState(
        rows = listOf(
            recurringRow("r1", "Rent", "1200.00", TransactionType.EXPENSE, RecurrenceFrequency.MONTHLY),
            recurringRow("r2", "", "3200.00", TransactionType.INCOME, RecurrenceFrequency.EVERY_TWO_WEEKS),
            recurringRow("r3", "Gym", "35.00", TransactionType.EXPENSE, RecurrenceFrequency.MONTHLY, isPaused = true)
        ),
        isLoading = false
    )

    private fun recurringRow(
        id: String,
        description: String,
        amount: String,
        type: TransactionType,
        frequency: RecurrenceFrequency,
        isPaused: Boolean = false
    ): RecurringRow {
        val isIncome = type == TransactionType.INCOME
        val wallet = dashboard.wallets.first()
        val category = if (isIncome) salary else groceries
        return RecurringRow(
            rule = RecurringTransaction(
                id = id,
                amount = BigDecimal(amount),
                type = type,
                description = description,
                categoryId = category.id,
                fromWalletId = if (isIncome) null else wallet.id,
                toWalletId = if (isIncome) wallet.id else null,
                frequency = frequency,
                startDate = NOW + 5 * DAY,
                isPaused = isPaused
            ),
            category = category,
            fromWallet = wallet.takeIf { !isIncome },
            toWallet = wallet.takeIf { isIncome }
        )
    }

    val editRecurring = EditRecurringUiState(
        amount = "1200.00",
        description = "Rent",
        categoryId = groceries.id,
        walletId = dashboard.wallets.first().id,
        nextDate = NOW + 5 * DAY,
        categories = listOf(groceries),
        wallets = dashboard.wallets,
        isEditMode = true,
        isLoading = false
    )

    val allTransactions = AllTransactionsUiState(
        rows = walletDetail.transactions.map { AllTransactionsRow(item = it, walletName = walletDetail.wallet?.name) },
        isLoading = false
    )

    private fun personDebt(
        person: String,
        direction: DebtDirection,
        amount: String,
        paid: String? = null,
        description: String = "",
        dueDate: Long? = null
    ) = PersonDebtRow(
        item = PersonDebtWithPayments(
            debt = PersonDebt(
                id = person,
                person = person,
                direction = direction,
                amount = BigDecimal(amount),
                currency = "USD",
                description = description,
                date = NOW - 30 * DAY,
                dueDate = dueDate,
                transactionId = "t-$person"
            ),
            payments = listOfNotNull(
                paid?.let {
                    DebtPayment(id = "p-$person", debtId = person, amount = BigDecimal(it), date = NOW - 5 * DAY, transactionId = "t")
                }
            )
        ),
        unit = usd.unit,
        isOverdue = dueDate != null && dueDate < NOW
    )

    private val samsDebt = personDebt(
        "Sam", DebtDirection.LENT, "120.00", paid = "45.00", description = "Concert tickets", dueDate = NOW - 2 * DAY
    )

    val personDebts = PersonDebtsUiState(
        open = listOf(
            samsDebt,
            personDebt("Maya", DebtDirection.BORROWED, "300.00", dueDate = NOW + 20 * DAY),
            personDebt("Omar", DebtDirection.LENT, "15.50", description = "Lunch")
        ),
        settled = listOf(personDebt("Lena", DebtDirection.LENT, "40.00", paid = "40.00")),
        owedToUser = BigDecimal("90.50"),
        owedByUser = BigDecimal("300.00"),
        totalsUnit = usd.unit,
        isLoading = false
    )

    val personDebt = PersonDebtUiState(row = samsDebt, wallets = dashboard.wallets, isLoading = false)

    val editPersonDebt = EditPersonDebtUiState(
        person = "Sam",
        amount = "120.00",
        wallets = dashboard.wallets,
        walletId = dashboard.wallets.first().id,
        description = "Concert tickets",
        date = NOW,
        dueDate = NOW + 20 * DAY,
        isLoading = false
    )
}
