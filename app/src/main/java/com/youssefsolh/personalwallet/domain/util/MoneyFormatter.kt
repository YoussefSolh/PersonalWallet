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

    private val RIGHT_TO_LEFT = setOf("ar", "fa", "he", "iw", "ur")
    private const val ISOLATE_START = '\u2066'
    private const val ISOLATE_END = '\u2069'

    /** Invisible characters some locales put into numbers, for text without isolation. */
    private val DIRECTION_MARKS = setOf('\u200E', '\u200F', '\u061C')

    fun format(
        amount: BigDecimal,
        symbol: String,
        locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
    ): String {
        return inOneDirection(write(amount, symbol, locale), locale)
    }

    private fun write(amount: BigDecimal, symbol: String, locale: Locale): String {
        val format = NumberFormat.getCurrencyInstance(locale)
        if (format is DecimalFormat) {
            format.decimalFormatSymbols = format.decimalFormatSymbols.apply { currencySymbol = symbol }
        }
        format.minimumFractionDigits = FRACTION_DIGITS
        format.maximumFractionDigits = FRACTION_DIGITS
        format.roundingMode = RoundingMode.HALF_UP
        // An empty symbol would otherwise leave the locale's spacing behind
        return format.format(amount).filterNot { it in DIRECTION_MARKS }.trim()
    }

    /**
     * In a right-to-left sentence the sign, the symbol and the number of an amount would
     * each find a place of their own: "-$84.30" becomes "$84.30-". This keeps them together,
     * written from left to right as numbers are in every language.
     */
    private fun inOneDirection(text: String, locale: Locale): String =
        if (locale.language in RIGHT_TO_LEFT) "$ISOLATE_START$text$ISOLATE_END" else text

    /** "+" for money coming in and "-" for money going out, in front of the absolute amount. */
    fun formatSigned(
        amount: BigDecimal,
        symbol: String,
        incoming: Boolean,
        locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
    ): String = inOneDirection((if (incoming) "+" else "-") + write(amount.abs(), symbol, locale), locale)
}
