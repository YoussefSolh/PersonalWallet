package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.ColumnInfo
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.youssefsolh.personalwallet.data.local.entity.TAG_BOUNDARY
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
        val conditions = mutableListOf("userId = ?", if (filter.deletedSince == null) "isDeleted = 0" else "isDeleted = 1")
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
        // Nothing changes a deleted transaction, so its last change is when it was deleted
        filter.deletedSince?.let { add("updatedAt >= ?", it) }
        filter.isChecked?.let { add("isChecked = ?", if (it) 1L else 0L) }
        filter.uncheckedSince?.let { add("(isChecked = 0 OR updatedAt >= ?)", it) }
        if (filter.text.isNotEmpty()) {
            val names = filter.textCategoryIds
            val orCategory = if (names.isEmpty()) "" else " OR " + isOneOf(names)
            val orFee = if (filter.textNamesFees) " OR $IS_FEE" else ""
            // Lists show a tag as "#holiday"
            val tag = patternFor(filter.text.removePrefix("#"))
            add("(description GLOB ? OR tags GLOB ?$orCategory$orFee)", patternFor(filter.text), tag, *names.toTypedArray())
        }
        if (filter.tagSpellings.isNotEmpty()) return withTag(columns, conditions, arguments, end)
        val where = conditions.joinToString(" AND ")
        val walletId = filter.walletId
            ?: return SimpleSQLiteQuery("SELECT $columns FROM transactions WHERE $where$end", arguments.toTypedArray())
        return ofWallet(walletId, columns, where, arguments, end)
    }

    /**
     * Few transactions have a tag, so all of those are looked at, in every wallet and at any time. "tags > ''" is what
     * leads into the index: it has them at its end, behind the many that have none.
     */
    private fun withTag(columns: String, conditions: List<String>, arguments: List<Any>, end: String): SupportSQLiteQuery {
        val spellings = filter.tagSpellings.map { TAG_BOUNDARY + it + TAG_BOUNDARY }
        val hasTag = spellings.joinToString(" OR ", prefix = "(", postfix = ")") { "instr(tags, ?) > 0" }
        val inWallet = if (filter.walletId == null) "" else " AND (fromWalletId = ? OR toWalletId = ?)"
        return SimpleSQLiteQuery(
            "SELECT $columns FROM transactions INDEXED BY index_transactions_tags " +
                "WHERE ${conditions.joinToString(" AND ")} AND tags > '' AND $hasTag$inWallet$end",
            (arguments + spellings + List(2) { filter.walletId }.filterNotNull()).toTypedArray()
        )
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
     * Upper and lower case, accents and the ways to write some Arabic letters are the same to someone
     * who searches, as everywhere in the app, see forSearch. The database knows nothing of that, so each
     * letter is written with its other forms: "*[cC...][aAàÀ...]*". In brackets, the signs that stand
     * for something else in a pattern are meant as they are, too.
     */
    private fun patternFor(text: String): String =
        text.take(MAX_SEARCH_LENGTH).toList().joinToString("", prefix = "*", postfix = "*") { char ->
            val forms = char.sameInSearch()
            if (forms.size > 1 || char in "*?[") forms.joinToString("", prefix = "[", postfix = "]") else char.toString()
        }

    private companion object {
        /** The same as [com.youssefsolh.personalwallet.domain.model.isTransferFee]. */
        const val IS_FEE = "(type = 'EXPENSE' AND relatedTransactionId IS NOT NULL)"
        /** The rest of a longer text makes no difference, and SQLite refuses patterns that are very long. */
        const val MAX_SEARCH_LENGTH = 100

        const val AMOUNT_COLUMNS =
            "type, amount, fromWalletId, toWalletId, original_currency, destination_amount, timestamp, isChecked"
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
    val destinationAmount: String?,
    val timestamp: Long,
    val isChecked: Boolean
)
