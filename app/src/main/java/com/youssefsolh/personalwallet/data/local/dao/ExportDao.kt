package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.WalletWithCurrencySymbol

data class TransactionWalletRow(val id: String, val walletId: String?)

/** Reading everything for the export. */
@Dao
interface ExportDao {
    /** With the wallets the user has deleted. */
    @Query("""
        SELECT w.*, c.symbol AS currencySymbol, c.decimals AS currencyDecimals
        FROM wallets w LEFT JOIN currencies c ON w.currency = c.code
        WHERE w.userId = :userId
        ORDER BY w.createdAt
    """)
    suspend fun getWalletsEvenIfDeleted(userId: String): List<WalletWithCurrencySymbol>

    @Query("SELECT COUNT(*) FROM transactions WHERE userId = :userId AND isDeleted = 0 AND timestamp >= :start")
    suspend fun countTransactions(userId: String, start: Long): Int

    /**
     * The first [limit] transactions that come after the one with this time and id. Going on from the
     * last row, and not skipping a number of them, makes the end of a long history as quick to
     * reach as its beginning.
     */
    @Query("""
        SELECT * FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND timestamp >= :time AND (timestamp > :time OR id > :id)
        ORDER BY timestamp, id
        LIMIT :limit
    """)
    suspend fun getTransactionsAfter(userId: String, time: Long, id: String, limit: Int): List<TransactionEntity>

    @Query("SELECT id, COALESCE(fromWalletId, toWalletId) AS walletId FROM transactions WHERE userId = :userId AND isDeleted = 0 AND id IN (:ids)")
    suspend fun getWalletsOf(userId: String, ids: List<String>): List<TransactionWalletRow>
}
