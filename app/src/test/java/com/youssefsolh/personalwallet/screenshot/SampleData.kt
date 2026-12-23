package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.TransferUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletListUiState
import java.math.BigDecimal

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
        updatedAt = NOW
    )

    val user = User(
        id = "user-1",
        email = "alex@example.com",
        displayName = "Alex Morgan",
        photoUrl = null
    )

    val wallets = listOf(
        wallet("w1", "Everyday account", "2450.75"),
        wallet("w2", "Savings", "12800.00"),
        wallet("w3", "Travel fund", "640.20", currency = eur),
        wallet("w4", "Cash", "85.00")
    )

    val dashboard = WalletListUiState(
        wallets = wallets,
        totalBalance = BigDecimal("16031.62"),
        isLoading = false,
        currentUser = user,
        defaultCurrency = usd
    )

    val dashboardEmpty = WalletListUiState(
        wallets = emptyList(),
        totalBalance = BigDecimal.ZERO,
        isLoading = false,
        currentUser = user.copy(displayName = null, isGuest = true),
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
            currencySymbol = "$",
            otherWalletName = otherWalletName
        )

    private fun wallet(id: String, name: String, balance: String, currency: Currency = usd) = Wallet(
        id = id,
        name = name,
        balance = BigDecimal(balance),
        currency = currency.code,
        currencySymbol = currency.symbol,
        createdAt = NOW,
        updatedAt = NOW
    )
}
