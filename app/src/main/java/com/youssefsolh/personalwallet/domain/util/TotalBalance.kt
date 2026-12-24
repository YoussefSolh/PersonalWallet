package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import java.math.BigDecimal

/**
 * What all wallets hold together, in the default currency at the saved rates. Home and the
 * home-screen widget show the same number.
 */
data class TotalBalance(
    val amount: BigDecimal,
    /** How much of [amount] is put aside in savings goals. */
    val putAside: BigDecimal = BigDecimal.ZERO,
    /**
     * The wallets whose currency has no exchange rate. Nobody knows what they are worth, so they
     * are not in [amount], and whoever shows it says so.
     */
    val leftOut: List<Wallet> = emptyList(),
    /** The wallets the user does not count, see [Wallet.isInTotal]. They are in none of the numbers. */
    val notCounted: List<Wallet> = emptyList()
) {
    companion object {
        fun of(wallets: List<Wallet>, currencies: List<Currency>, defaultCurrency: Currency?): TotalBalance {
            val byCode = currencies.associateBy { it.code }
            var amount = BigDecimal.ZERO
            var putAside = BigDecimal.ZERO
            val leftOut = mutableListOf<Wallet>()
            val (counted, notCounted) = wallets.partition { it.isInTotal }
            for (wallet in counted) {
                val converted = defaultCurrency?.let { byCode[wallet.currency]?.convert(wallet.balance, it) }
                if (converted == null) {
                    leftOut += wallet
                } else {
                    amount += converted
                    if (wallet.kind == WalletKind.SAVINGS) putAside += converted
                }
            }
            return TotalBalance(amount, putAside, leftOut, notCounted)
        }
    }
}
