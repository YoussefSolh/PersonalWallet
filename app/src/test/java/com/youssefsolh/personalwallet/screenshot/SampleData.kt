package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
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
