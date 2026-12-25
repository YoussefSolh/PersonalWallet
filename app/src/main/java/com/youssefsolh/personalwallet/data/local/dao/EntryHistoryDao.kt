package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.youssefsolh.personalwallet.data.local.entity.partsFromText
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal

/**
 * Reads the few columns of earlier transactions that suggestions are made of. The fee of a transfer,
 * which names that, is entered with it and not by itself.
 */
@Dao
interface EntryHistoryDao {

    /** Follows the index on the owner and the time, so it is as quick with a long history as with a short one. */
    @Query("""
        SELECT type, description, categoryId, fromWalletId, toWalletId, amount, timestamp, createdAt, 1 AS uses, parts, debitCardId
        FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND type IN ('INCOME', 'EXPENSE')
        AND relatedTransactionId IS NULL
        AND categoryId NOT IN (:notCategories)
        ORDER BY timestamp DESC
        LIMIT :limit
    """)
    suspend fun getLatest(userId: String, notCategories: Collection<String>, limit: Int): List<PastEntryRow>

    /** With MAX in the query, SQLite takes the columns that are not grouped from the row with the latest time. */
    @Query("""
        SELECT type, description, categoryId, fromWalletId, toWalletId, amount, MAX(timestamp) AS timestamp, createdAt, COUNT(*) AS uses, parts, debitCardId
        FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND type = :type
        AND categoryId NOT IN (:notCategories)
        AND description <> ''
        GROUP BY description
    """)
    suspend fun getDescriptions(userId: String, type: String, notCategories: Collection<String>): List<PastEntryRow>
}

data class PastEntryRow(
    val type: String,
    val description: String,
    val categoryId: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    val amount: String,
    val timestamp: Long,
    val createdAt: Long,
    val uses: Int,
    val parts: String?,
    val debitCardId: String?
)

/** Null for a row without its wallet, which only a damaged file can have. */
fun PastEntryRow.toDomain(): PastEntry? {
    val type = TransactionType.valueOf(type)
    return PastEntry(
        type = type,
        description = description,
        categoryId = categoryId,
        walletId = (if (type == TransactionType.INCOME) toWalletId else fromWalletId) ?: return null,
        amount = BigDecimal(amount),
        timestamp = timestamp,
        createdAt = createdAt,
        uses = uses,
        categoryIds = partsFromText(parts).map { it.categoryId }.toSet().ifEmpty { setOf(categoryId) },
        debitCardId = debitCardId
    )
}
