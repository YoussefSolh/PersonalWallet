package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
data class Wallet(
    val id: String,
    val name: String,
    val balance: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val currency: String = "USD",
    val currencySymbol: String = "$",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
) {
    /** The balance with the wallet's currency symbol, e.g. "$1,234.50". */
    fun getFormattedBalance(): String {
        return formatAmountWithCurrency(balance, currencySymbol)
    }

    companion object {
        /** The amount with its currency symbol, written the way the device's locale writes money. */
        fun formatAmountWithCurrency(amount: BigDecimal, symbol: String): String =
            com.youssefsolh.personalwallet.domain.util.MoneyFormatter.format(amount, symbol)
    }
}