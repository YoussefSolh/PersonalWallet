package com.youssefsolh.personalwallet.domain.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Locale

/**
 * Formats amounts the way the device's locale writes money: grouping and decimal
 * separators, and whether the symbol goes before or after the number. The symbol is
 * the wallet's own, not the locale's, because a wallet can be in any currency.
 *
 * Amounts always show [FRACTION_DIGITS] decimal places.
 */
object MoneyFormatter {
    const val FRACTION_DIGITS = 2

    fun format(
        amount: BigDecimal,
        symbol: String,
        locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
    ): String {
        val format = NumberFormat.getCurrencyInstance(locale)
        if (format is DecimalFormat) {
            format.decimalFormatSymbols = format.decimalFormatSymbols.apply { currencySymbol = symbol }
        }
        format.minimumFractionDigits = FRACTION_DIGITS
        format.maximumFractionDigits = FRACTION_DIGITS
        format.roundingMode = RoundingMode.HALF_UP
        // An empty symbol would otherwise leave the locale's spacing behind
        return format.format(amount).trim()
    }

    /** "+" for money coming in and "-" for money going out, in front of the absolute amount. */
    fun formatSigned(
        amount: BigDecimal,
        symbol: String,
        incoming: Boolean,
        locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
    ): String = (if (incoming) "+" else "-") + format(amount.abs(), symbol, locale)
}
