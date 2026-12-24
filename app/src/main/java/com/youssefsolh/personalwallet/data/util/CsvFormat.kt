package com.youssefsolh.personalwallet.data.util

import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The text of an exported CSV file.
 *
 * The file is meant to be read by spreadsheets and scripts, so it does not follow the
 * device's language: column names are English, dates are written yyyy-MM-dd with
 * Western digits, and amounts use "." as the decimal separator.
 */
object CsvFormat {
    const val MIME_TYPE = "text/csv"

    /** Lets Excel recognise the file as UTF-8, so names with accents or emoji are not garbled. */
    const val BYTE_ORDER_MARK = "\uFEFF"

    private const val BASIC_HEADER = "Date,Type,Amount,Category,Description,Wallet"
    private const val DETAILED_HEADER =
        "Date,Time,Type,Amount,Currency,Category,Category Color,Description,Wallet,Transaction ID"
    private const val NO_CATEGORY = "Uncategorized"
    private const val MAX_NAME_IN_FILE_NAME = 40

    fun write(
        out: Appendable,
        rows: List<TransactionWithCategory>,
        walletName: String,
        walletCurrency: String,
        detailed: Boolean,
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        val date = formatter("yyyy-MM-dd", timeZone)
        val time = formatter("HH:mm:ss", timeZone)
        out.append(BYTE_ORDER_MARK)
        out.append(if (detailed) DETAILED_HEADER else BASIC_HEADER).append('\n')
        rows.forEach { row ->
            val transaction = row.transaction
            val moment = Date(transaction.timestamp)
            val fields = if (detailed) {
                listOf(
                    date.format(moment),
                    time.format(moment),
                    transaction.type.name,
                    signedAmount(row),
                    text(walletCurrency),
                    text(row.category?.name ?: NO_CATEGORY),
                    text(row.category?.color.orEmpty()),
                    text(transaction.description),
                    text(walletName),
                    text(transaction.id)
                )
            } else {
                listOf(
                    date.format(moment) + " " + time.format(moment),
                    transaction.type.name,
                    signedAmount(row),
                    text(row.category?.name ?: NO_CATEGORY),
                    text(transaction.description),
                    text(walletName)
                )
            }
            out.append(fields.joinToString(",")).append('\n')
        }
    }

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

    /**
     * A text field, quoted when it has to be.
     *
     * Text that starts with "=", "+", "-" or "@" would be run as a formula by a
     * spreadsheet, so it gets a leading apostrophe, which spreadsheets read as
     * "this is text".
     */
    fun text(value: String): String {
        val guarded = if (value.isNotEmpty() && value[0] in FORMULA_STARTS) "'$value" else value
        val needsQuotes = guarded.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + guarded.replace("\"", "\"\"") + "\"" else guarded
    }

    /** Amount in the exported wallet's currency, negative when money left the wallet. */
    private fun signedAmount(row: TransactionWithCategory): String {
        val amount = row.amountInWallet.abs().setScale(2, RoundingMode.HALF_UP).toPlainString()
        return if (row.isIncoming) amount else "-$amount"
    }

    private fun formatter(pattern: String, timeZone: TimeZone) =
        SimpleDateFormat(pattern, Locale.US).apply { this.timeZone = timeZone }

    private val FORMULA_STARTS = charArrayOf('=', '+', '-', '@', '\t', '\r')
}
