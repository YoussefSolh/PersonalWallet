package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteQuery
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

/**
 * All transactions belong to one owner, so an index that begins with the owner finds everything and not the few rows
 * that are wanted. SQLite does not know that: left alone it takes this index wherever it can. Where there is a better
 * one, the query says so. "+userId" can't be looked up in an index, and INDEXED BY names the one to use.
 * QueryPlansTest watches over it.
 */
@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE userId = :userId AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getAllTransactions(userId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE +userId = :userId AND (fromWalletId = :walletId OR toWalletId = :walletId) AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getTransactionsByWallet(userId: String, walletId: String): Flow<List<TransactionEntity>>

    /** The transactions a [TransactionQuery] asks for. */
    @RawQuery(observedEntities = [TransactionEntity::class])
    fun search(query: SupportSQLiteQuery): Flow<List<TransactionEntity>>

    /** The split transactions that have a note at one of their parts, deleted ones too. Hardly any have parts at all. */
    @Query("""
        SELECT id, parts FROM transactions INDEXED BY index_transactions_parts
        WHERE parts > '' AND +userId = :userId AND instr(parts, '"description"') > 0
    """)
    fun getNotes(userId: String): Flow<List<NotesRow>>

    @RawQuery(observedEntities = [TransactionEntity::class])
    fun amounts(query: SupportSQLiteQuery): Flow<List<TransactionAmountRow>>

    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM transactions WHERE +userId = :userId
            AND (fromWalletId = :walletId OR toWalletId = :walletId) AND isDeleted = 0
        )
    """)
    suspend fun hasTransactions(userId: String, walletId: String): Boolean

    @Query("SELECT * FROM transactions WHERE userId = :userId AND id = :id AND isDeleted = 0")
    suspend fun getTransactionById(userId: String, id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE userId = :userId AND id = :id AND isDeleted = 1")
    suspend fun getDeletedTransactionById(userId: String, id: String): TransactionEntity?

    @Query("""
        SELECT * FROM transactions INDEXED BY index_transactions_isDebt
        WHERE userId = :userId AND isDebt = 1 AND debtSettled = 0 AND isDeleted = 0 ORDER BY timestamp DESC
    """)
    fun getDebtTransactions(userId: String): Flow<List<TransactionEntity>>

    /** Whether a loan that is still there names it as the interest of a payment. */
    @Query("""
        SELECT EXISTS (
            SELECT 1 FROM loan_payments JOIN loans ON loans.id = loan_payments.loanId
            WHERE interestTransactionId = :id AND loan_payments.userId = :userId AND loans.isDeleted = 0
        )
    """)
    suspend fun isInterestOfLoan(userId: String, id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(transaction: TransactionEntity)

    /** Many at once are several times as quick as one after the other. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Query("UPDATE transactions SET isChecked = :isChecked, updatedAt = :timestamp WHERE userId = :userId AND isDeleted = 0 AND id IN (:ids)")
    suspend fun setChecked(ids: List<String>, isChecked: Boolean, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE transactions SET debtSettled = 1, relatedTransactionId = :settlementId, updatedAt = :timestamp WHERE id = :debtId AND userId = :userId")
    suspend fun settleDebt(debtId: String, settlementId: String, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE transactions SET debtSettled = 0, relatedTransactionId = NULL, updatedAt = :timestamp WHERE id = :debtId AND userId = :userId")
    suspend fun reopenDebt(debtId: String, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("""
        SELECT * FROM transactions INDEXED BY index_transactions_relatedTransactionId
        WHERE userId = :userId AND relatedTransactionId = :settlementId AND isDebt = 1 AND isDeleted = 0 LIMIT 1
    """)
    suspend fun findDebtSettledBy(userId: String, settlementId: String): TransactionEntity?

    /** An expense that names a transfer is its fee. What settles a debt names it as well, but is a transfer. */
    @Query("""
        SELECT * FROM transactions INDEXED BY index_transactions_relatedTransactionId
        WHERE userId = :userId AND relatedTransactionId = :transferId AND type = 'EXPENSE' AND isDeleted = 0 LIMIT 1
    """)
    suspend fun findFeeOf(userId: String, transferId: String): TransactionEntity?

    @Query("UPDATE transactions SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    /** Only what a report needs: with all their columns, the transactions of some years take several times as long. */
    @Query("""
        SELECT type, amount, categoryId, fromWalletId, toWalletId, timestamp, original_currency, parts FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND type IN ('INCOME', 'EXPENSE')
        AND timestamp BETWEEN :startDate AND :endDate
    """)
    suspend fun getIncomeAndExpensesBetween(userId: String, startDate: Long, endDate: Long): List<ReportEntryRow>

    /** The same for some categories, and everything that is split: only its parts tell which categories it is in. */
    @Query("""
        SELECT type, amount, categoryId, fromWalletId, toWalletId, timestamp, original_currency, parts FROM transactions
        WHERE userId = :userId AND isDeleted = 0
        AND type IN ('INCOME', 'EXPENSE')
        AND timestamp BETWEEN :startDate AND :endDate
        AND (categoryId IN (:categoryIds) OR parts IS NOT NULL)
    """)
    suspend fun getIncomeAndExpensesOf(categoryIds: Collection<String>, userId: String, startDate: Long, endDate: Long): List<ReportEntryRow>

    /** By the date they have, or by when they were typed in. What was made on a day was also changed on it or later. */
    @Query("""
        SELECT * FROM transactions
        WHERE userId = :userId AND isDeleted = 0 AND timestamp BETWEEN :startDate AND :endDate
        UNION
        SELECT * FROM transactions INDEXED BY index_transactions_updatedAt
        WHERE userId = :userId AND isDeleted = 0 AND updatedAt >= :startDate AND createdAt BETWEEN :startDate AND :endDate
    """)
    suspend fun getEnteredBetween(userId: String, startDate: Long, endDate: Long): List<TransactionEntity>

    /** Of every owner: rows that were marked as deleted before [deletedBefore]. */
    @Query("DELETE FROM transactions WHERE isDeleted = 1 AND updatedAt < :deletedBefore")
    suspend fun deleteForGood(deletedBefore: Long): Int

    /** Only transfers that are marked as deleted. */
    @Query("""
        UPDATE transactions SET toWalletId = :newWalletId
        WHERE userId = :userId AND isDeleted = 1 AND type = 'TRANSFER' AND toWalletId = :walletId
    """)
    suspend fun sendDeletedElsewhere(walletId: String, newWalletId: String, userId: String)

    @Query("DELETE FROM transactions WHERE userId = :userId AND isDeleted = 1 AND id IN (:ids)")
    suspend fun removeDeleted(ids: List<String>, userId: String)

    @Query("DELETE FROM transactions WHERE userId = :userId")
    suspend fun deleteAllTransactionsForUser(userId: String)

    @Query("""
        UPDATE transactions SET isDeleted = 1, updatedAt = :timestamp
        WHERE +userId = :userId AND isDeleted = 0
        AND type IN ('INCOME', 'EXPENSE')
        AND (fromWalletId = :walletId OR toWalletId = :walletId)
    """)
    suspend fun deleteIncomeAndExpensesForWallet(walletId: String, userId: String, timestamp: Long = System.currentTimeMillis())
}

data class NotesRow(val id: String, val parts: String)

/** What is read of a transaction for a report. */
data class ReportEntryRow(
    val type: String,
    val amount: String,
    val categoryId: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    val timestamp: Long,
    @ColumnInfo(name = "original_currency")
    val originalCurrency: String,
    val parts: String?
)
