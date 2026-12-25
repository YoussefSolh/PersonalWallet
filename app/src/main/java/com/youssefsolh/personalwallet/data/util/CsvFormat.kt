package com.youssefsolh.personalwallet.data.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** What all exported CSV files have in common. The rows are written by CsvTableWriter. */
object CsvFormat {
    const val MIME_TYPE = "text/csv"

    /** Lets Excel recognise the file as UTF-8, so names with accents or emoji are not garbled. */
    const val BYTE_ORDER_MARK = "\uFEFF"

    private const val MAX_NAME_IN_FILE_NAME = 40

    /** "transactions_Everyday_account_20260315_103000.csv" */
    fun fileName(walletName: String, detailed: Boolean, now: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val safeName = walletName
            .map { if (it.isLetterOrDigit()) it else '_' }
            .joinToString("")
            .trim('_')
            .take(MAX_NAME_IN_FILE_NAME)
            .ifEmpty { "wallet" }
        val prefix = if (detailed) "transactions_detailed" else "transactions"
        return "${prefix}_${safeName}_${formatter("yyyyMMdd_HHmmss", timeZone).format(Date(now))}.csv"
    }

    /** A text field, safe to open in a spreadsheet, and quoted when it has to be. */
    fun text(value: String): String {
        val guarded = guardFormulas(value)
        val needsQuotes = guarded.any { it in NEEDS_QUOTES }
        return if (needsQuotes) "\"" + guarded.replace("\"", "\"\"") + "\"" else guarded
    }

    /**
     * A spreadsheet runs a cell as a formula when it starts with "=", "+", "-" or "@", also in
     * the wide form of Chinese and Japanese keyboards. Such a sign gets an apostrophe in front,
     * which spreadsheets read as "this is text".
     *
     * A cell does not only start where the text does. Excel in many languages ends one at every
     * ";", within quotes too, and other programs at a tab or a "|". A comma cannot end a cell,
     * because it puts the text into quotes. After one only what nobody writes is guarded:
     * "Lunch,+1" and "Lunch, =1", but not "Lunch, -5 coupon".
     */
    private fun guardFormulas(text: String): String = buildString(text.length) {
        var position = Position.CELL_START
        for (char in text) {
            val startsFormula = char in FORMULA_SIGNS && when (position) {
                Position.CELL_START, Position.AFTER_COMMA -> true
                Position.AFTER_COMMA_AND_SPACE -> char in EQUALS_SIGNS
                Position.INSIDE -> false
            }
            if (startsFormula) append('\'')
            append(char)
            position = when {
                char in CELL_ENDS -> Position.CELL_START
                char == ',' -> Position.AFTER_COMMA
                !isSkipped(char) -> Position.INSIDE
                position == Position.AFTER_COMMA -> Position.AFTER_COMMA_AND_SPACE
                else -> position
            }
        }
    }

    private enum class Position { CELL_START, AFTER_COMMA, AFTER_COMMA_AND_SPACE, INSIDE }

    /** What spreadsheets drop in front of a formula: spaces, invisible characters and quotation marks. */
    private fun isSkipped(char: Char): Boolean =
        char.isWhitespace() || char.isISOControl() || char.category == CharCategory.FORMAT || char == '"'

    private fun formatter(pattern: String, timeZone: TimeZone) =
        SimpleDateFormat(pattern, Locale.US).apply { this.timeZone = timeZone }

    private const val EQUALS_SIGNS = "=\uFF1D"
    private const val FORMULA_SIGNS = "$EQUALS_SIGNS+-@\uFF0B\uFF0D\uFF20"
    private const val CELL_ENDS = ";|\t\r\n"
    private const val NEEDS_QUOTES = ",;\"\t\r\n"
}
