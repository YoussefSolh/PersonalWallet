package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.*
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE userId = :userId AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getAllTransactions(userId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND (fromWalletId = :walletId OR toWalletId = :walletId) AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getTransactionsByWallet(userId: String, walletId: String): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions
        WHERE userId = :userId
        AND (fromWalletId = :walletId OR toWalletId = :walletId)
        AND isDeleted = 0
        AND (:type IS NULL OR type = :type)
        AND (:categoryId IS NULL OR categoryId = :categoryId)
        AND (:startDate IS NULL OR timestamp >= :startDate)
        AND (:endDate IS NULL OR timestamp <= :endDate)
        AND (:searchPattern IS NULL OR description LIKE :searchPattern ESCAPE '\')
        ORDER BY timestamp DESC
        LIMIT :limit
    """)
    fun getTransactionsByWalletFiltered(
        userId: String,
        walletId: String,
        type: String? = null,
        categoryId: String? = null,
        startDate: Long? = null,
        endDate: Long? = null,
        searchPattern: String? = null,
        limit: Int = NO_LIMIT
    ): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND (:type IS NULL OR type = :type)
        AND (:startDate IS NULL OR timestamp >= :startDate)
        AND (:searchPattern IS NULL OR description LIKE :searchPattern ESCAPE '\')
        ORDER BY timestamp DESC
        LIMIT :limit
    """)
    fun search(
        userId: String,
        type: String?,
        startDate: Long?,
        searchPattern: String?,
        limit: Int
    ): Flow<List<TransactionEntity>>

    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM transactions WHERE userId = :userId
            AND (fromWalletId = :walletId OR toWalletId = :walletId) AND isDeleted = 0
        )
    """)
    suspend fun hasTransactions(userId: String, walletId: String): Boolean

    @Query("SELECT * FROM transactions WHERE userId = :userId AND id = :id AND isDeleted = 0")
    suspend fun getTransactionById(userId: String, id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE userId = :userId AND isDebt = 1 AND debtSettled = 0 AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getDebtTransactions(userId: String): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(transaction: TransactionEntity)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Query("UPDATE transactions SET isDeleted = 1, updatedAt = :timestamp WHERE id = :id AND userId = :userId")
    suspend fun deleteTransaction(id: String, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE transactions SET debtSettled = 1, relatedTransactionId = :settlementId, updatedAt = :timestamp WHERE id = :debtId AND userId = :userId")
    suspend fun settleDebt(debtId: String, settlementId: String, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE transactions SET debtSettled = 0, relatedTransactionId = NULL, updatedAt = :timestamp WHERE id = :debtId AND userId = :userId")
    suspend fun reopenDebt(debtId: String, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("SELECT * FROM transactions WHERE userId = :userId AND relatedTransactionId = :settlementId AND isDebt = 1 AND isDeleted = 0 LIMIT 1")
    suspend fun findDebtSettledBy(userId: String, settlementId: String): TransactionEntity?

    @Query("UPDATE transactions SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    @Query("""
        SELECT * FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND type IN ('INCOME', 'EXPENSE')
        AND timestamp BETWEEN :startDate AND :endDate
    """)
    suspend fun getIncomeAndExpensesBetween(userId: String, startDate: Long, endDate: Long): List<TransactionEntity>

    @Query("""
        SELECT * FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND (timestamp BETWEEN :startDate AND :endDate OR createdAt BETWEEN :startDate AND :endDate)
    """)
    suspend fun getEnteredBetween(userId: String, startDate: Long, endDate: Long): List<TransactionEntity>

    /** Of every owner: rows that were marked as deleted before [deletedBefore]. */
    @Query("DELETE FROM transactions WHERE isDeleted = 1 AND updatedAt < :deletedBefore")
    suspend fun deleteForGood(deletedBefore: Long): Int

    @Query("DELETE FROM transactions WHERE userId = :userId")
    suspend fun deleteAllTransactionsForUser(userId: String)

    @Query("""
        UPDATE transactions SET isDeleted = 1, updatedAt = :timestamp
        WHERE userId = :userId AND isDeleted = 0
        AND type IN ('INCOME', 'EXPENSE')
        AND (fromWalletId = :walletId OR toWalletId = :walletId)
    """)
    suspend fun deleteIncomeAndExpensesForWallet(walletId: String, userId: String, timestamp: Long = System.currentTimeMillis())

    companion object {
        /** SQLite reads a negative limit as no limit. */
        const val NO_LIMIT = -1
    }
}
