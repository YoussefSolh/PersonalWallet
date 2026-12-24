package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import java.math.BigDecimal
import java.math.RoundingMode

/** What all wallets hold together. Home and the home-screen widget show the same number. */
object TotalBalance {
    /** The sum in the default currency at the saved rates, or as it stands when there is no default. */
    fun of(wallets: List<Wallet>, currencies: List<Currency>, defaultCurrency: Currency?): BigDecimal {
        if (defaultCurrency == null) return wallets.sumOf { it.balance }

        val byCode = currencies.associateBy { it.code }
        return wallets.sumOf { wallet ->
            val currency = byCode[wallet.currency]
            if (currency == null || currency.code == defaultCurrency.code || currency.exchangeRateToDefault.signum() <= 0) {
                // Already in the default currency, or there is no usable rate to convert with
                wallet.balance
            } else {
                // exchangeRateToDefault is how much of this currency equals 1 default unit,
                // so converting to the default currency divides by it
                wallet.balance.divide(currency.exchangeRateToDefault, 2, RoundingMode.HALF_UP)
            }
        }
    }
}
