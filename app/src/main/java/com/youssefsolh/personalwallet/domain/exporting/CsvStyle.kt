package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.util.MoneyStyle
import java.util.Locale

/**
 * What stands between two columns, and in front of the decimals.
 *
 * Spreadsheets take a CSV file the way it is usual in the region of the computer. Where people write
 * 12,50 the comma can't separate the columns as well, so there it is a semicolon. With the wrong
 * one the whole table lands in the first column, and "12.50" is taken for a text, a date or 1250.
 * The computer is mostly from the same region as the phone, so that is what counts.
 */
data class CsvStyle(val separator: Char, val decimalSign: Char) {
    companion object {
        val WITH_POINT = CsvStyle(separator = ',', decimalSign = '.')

        /** Also separate the columns by a semicolon although they write 12.50. */
        private val SEMICOLON_LANGUAGES = setOf("ar")
        private val SEMICOLON_COUNTRIES = setOf("CH", "LI")

        fun of(locale: Locale): CsvStyle = when {
            MoneyStyle.of(locale).decimalSeparator == ',' -> CsvStyle(separator = ';', decimalSign = ',')
            // Arabic has a decimal sign of its own, which goes with its own digits and not with the ones in the file
            locale.language in SEMICOLON_LANGUAGES || locale.country in SEMICOLON_COUNTRIES -> CsvStyle(separator = ';', decimalSign = '.')
            else -> WITH_POINT
        }
    }
}
