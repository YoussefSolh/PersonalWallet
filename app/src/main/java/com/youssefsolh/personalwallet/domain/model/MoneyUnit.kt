package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals

/** How amounts of a currency are written: with which symbol, and with how many decimals. */
data class MoneyUnit(val symbol: String, val decimals: Int = CurrencyDecimals.DEFAULT) {
    companion object {
        /** For a currency the app has no row for, such as one that was deleted since. */
        fun ofCode(code: String) = MoneyUnit(symbol = code, decimals = CurrencyDecimals.of(code))
    }
}
