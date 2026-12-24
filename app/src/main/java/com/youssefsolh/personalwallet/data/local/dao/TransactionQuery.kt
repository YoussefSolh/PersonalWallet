package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.ColumnInfo
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.util.sameInSearch

/**
 * Writes the query for a [TransactionFilter]. It has only the conditions that are set, so that
 * the database finds the quickest way for each of them.
 */
internal class TransactionQuery(private val userId: String, private val filter: TransactionFilter) {

    /** Whole transactions, the newest first. */
    fun rows(limit: Int?): SupportSQLiteQuery =
        build("*", end = " ORDER BY timestamp DESC, createdAt DESC, id" + if (limit != null) " LIMIT $limit" else "")

    /** Only the columns of [TransactionAmountRow]. */
    fun amounts(): SupportSQLiteQuery = build(AMOUNT_COLUMNS, end = "")

    private fun build(columns: String, end: String): SupportSQLiteQuery {
        val conditions = mutableListOf("userId = ?", "isDeleted = 0")
        val arguments = mutableListOf<Any>(userId)
        fun add(condition: String, vararg values: Any) {
            conditions += condition
            arguments.addAll(values)
        }

        filter.type?.let { add("type = ?", it.name) }
        filter.walletId?.let { add("(fromWalletId = ? OR toWalletId = ?)", it, it) }
        if (filter.categoryIds.isNotEmpty()) add(isOneOf(filter.categoryIds), *filter.categoryIds.toTypedArray())
        if (filter.onlyInReports) {
            add("NOT " + isOneOf(SystemCategories.notInReports), *SystemCategories.notInReports.toTypedArray())
        }
        filter.start?.let { add("timestamp >= ?", it) }
        filter.end?.let { add("timestamp <= ?", it) }
        if (filter.text.isNotEmpty()) {
            val names = filter.textCategoryIds
            val orCategory = if (names.isEmpty()) "" else " OR " + isOneOf(names)
            add("(description GLOB ?$orCategory)", patternFor(filter.text), *names.toTypedArray())
        }
        return SimpleSQLiteQuery(
            "SELECT $columns FROM transactions WHERE ${conditions.joinToString(" AND ")}$end",
            arguments.toTypedArray()
        )
    }

    private fun isOneOf(ids: Set<String>): String = "categoryId IN (${ids.joinToString(",") { "?" }})"

    /**
     * Upper and lower case, accents and the ways to write some Arabic letters are the same to someone
     * who searches, as everywhere in the app, see forSearch. The database knows nothing of that, so each
     * letter is written with its other forms: "*[cC...][aAàÀ...]*". In brackets, the signs that stand
     * for something else in a pattern are meant as they are, too.
     */
    private fun patternFor(text: String): String =
        text.take(MAX_SEARCH_LENGTH).toList().joinToString("", prefix = "*", postfix = "*") { char ->
            val forms = setOf(char, char.lowercaseChar(), char.uppercaseChar())
            if (forms.size > 1 || char in "*?[") forms.joinToString("", prefix = "[", postfix = "]") else char.toString()
        }

    private companion object {
        /** The rest of a longer text makes no difference, and SQLite refuses patterns that are very long. */
        const val MAX_SEARCH_LENGTH = 100

        const val AMOUNT_COLUMNS =
            "type, amount, fromWalletId, toWalletId, original_currency, destination_amount"
    }
}

/** What is read of a transaction for a sum. */
data class TransactionAmountRow(
    val type: String,
    val amount: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    @ColumnInfo(name = "original_currency")
    val originalCurrency: String,
    @ColumnInfo(name = "destination_amount")
    val destinationAmount: String?
)
