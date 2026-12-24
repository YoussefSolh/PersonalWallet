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
        val where = conditions.joinToString(" AND ")
        val walletId = filter.walletId
            ?: return SimpleSQLiteQuery("SELECT $columns FROM transactions WHERE $where$end", arguments.toTypedArray())
        return ofWallet(walletId, columns, where, arguments, end)
    }

    /**
     * What left the wallet and what came into it are looked up one after the other. Each has an index in the order of
     * the time, so no more is read than the limit says, in a wallet with ten entries as in one with ten thousand. For
     * both in one condition, SQLite would go through everything there is.
     */
    private fun ofWallet(walletId: String, columns: String, where: String, arguments: List<Any>, end: String): SupportSQLiteQuery {
        fun half(index: String, condition: String) = "SELECT $columns FROM transactions INDEXED BY $index WHERE $where AND $condition$end"
        val out = half("index_transactions_fromWalletId_timestamp", "fromWalletId = ?")
        val into = half("index_transactions_toWalletId_timestamp", "toWalletId = ? AND fromWalletId IS NOT ?")
        return SimpleSQLiteQuery(
            "SELECT * FROM ($out) UNION ALL SELECT * FROM ($into)$end",
            (arguments + walletId + arguments + walletId + walletId).toTypedArray()
        )
    }

    private fun isOneOf(ids: Set<String>): String = "categoryId IN (${ids.joinToString(",") { "?" }})"

    /**
     * Upper and lower case are the same to someone who searches. LIKE knows that only of the letters
     * A to Z, so each letter is written with its other form: "*[cC][aA][fF][éÉ]*". In brackets, the
     * signs that stand for something else in a pattern are meant as they are, too.
     */
    private fun patternFor(text: String): String = text.toList().joinToString("", prefix = "*", postfix = "*") { char ->
        val forms = setOf(char, char.lowercaseChar(), char.uppercaseChar())
        if (forms.size > 1 || char in "*?[") forms.joinToString("", prefix = "[", postfix = "]") else char.toString()
    }

    private companion object {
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
