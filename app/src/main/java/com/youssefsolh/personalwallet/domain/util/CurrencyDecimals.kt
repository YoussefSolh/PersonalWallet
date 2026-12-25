package com.youssefsolh.personalwallet.domain.util

import java.util.Currency

/** How many decimals people write amounts of a currency with. */
object CurrencyDecimals {

    const val DEFAULT = 2

    /** What the user can choose for a currency. No currency in use has more than four. */
    val CHOICES = 0..4

    /**
     * Where everyday use differs from the ISO list that Java knows. These currencies have had no
     * coins below one unit for years, and prices are written without decimals.
     */
    private val WHOLE_UNITS = setOf(
        "AFN", "ALL", "IDR", "IQD", "IRR", "KPW", "LAK", "LBP", "MGA", "MMK", "RSD", "SOS", "SYP", "YER"
    )

    /** For a currency code that is not in the ISO list, because the user made it up: [DEFAULT]. */
    fun of(code: String): Int = when (code) {
        in WHOLE_UNITS -> 0
        else -> runCatching { Currency.getInstance(code).defaultFractionDigits }
            .getOrDefault(DEFAULT)
            .takeIf { it >= 0 } ?: DEFAULT
    }
}
