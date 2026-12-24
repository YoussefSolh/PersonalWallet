package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.ColumnInfo
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionFilter

/**
 * Writes the query for a [TransactionFilter]. It has only the conditions that are set, so that
 * the database finds the quickest way for each of them.
 */
internal class TransactionQuery(private val userId: String, private val filter: TransactionFilter) {

    /**
     * The database ignores upper and lower case only for the letters A to Z. For text with others
     * ("кофе", "épicerie") the query leaves the text out, and whoever runs it has to look through
     * the result with [TransactionFilter.matchesText].
     */
    val findsText: Boolean = filter.text.all { it.code < 128 }

    /** Whole transactions, the newest first. */
    fun rows(limit: Int?): SupportSQLiteQuery =
        build("*", end = " ORDER BY timestamp DESC, createdAt DESC, id" + if (limit != null && findsText) " LIMIT $limit" else "")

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
        if (filter.text.isNotEmpty() && findsText) {
            val names = filter.textCategoryIds
            val orCategory = if (names.isEmpty()) "" else " OR " + isOneOf(names)
            add("(description LIKE ? ESCAPE '\\'$orCategory)", likePattern(filter.text), *names.toTypedArray())
        }
        return SimpleSQLiteQuery(
            "SELECT $columns FROM transactions WHERE ${conditions.joinToString(" AND ")}$end",
            arguments.toTypedArray()
        )
    }

    private fun isOneOf(ids: Set<String>): String = "categoryId IN (${ids.joinToString(",") { "?" }})"

    /** % and _ stand for other characters in a LIKE pattern; here they are meant as they are. */
    private fun likePattern(text: String): String = "%" + text.replace(Regex("[\\\\%_]")) { "\\" + it.value } + "%"

    private companion object {
        const val AMOUNT_COLUMNS =
            "type, amount, fromWalletId, toWalletId, original_currency, destination_amount, description, categoryId"
    }
}

/** What is read of a transaction for a sum, and to look for text in it. */
data class TransactionAmountRow(
    val type: String,
    val amount: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    @ColumnInfo(name = "original_currency")
    val originalCurrency: String,
    @ColumnInfo(name = "destination_amount")
    val destinationAmount: String?,
    val description: String,
    val categoryId: String
)
