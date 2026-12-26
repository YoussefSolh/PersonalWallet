package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity

/** The few columns of a transaction that an import has to know, because there may be very many of them. */
data class SavedEntryRow(
    val id: String,
    val timestamp: Long,
    val type: String,
    val amount: String,
    @ColumnInfo(name = "destination_amount")
    val destinationAmount: String?,
    val fromWalletId: String?,
    val toWalletId: String?,
    val description: String,
    val parts: String?,
    val currency: String,
    /** Only set when [amount] is more than the user's own part, see [ImportDao.getEntriesBetween]. */
    val ownPart: String?
)

data class ImportCounts(
    /** With those the user has deleted since. */
    val written: Int,
    val existing: Int,
    val changed: Int
)

/** Importing files, and undoing it. Why some queries name their index is said in [TransactionDao]. */
@Dao
interface ImportDao {
    /** What was paid for friends as well is one line in the file of a bank, so such an expense counts with its whole amount here. */
    @Query("""
        SELECT id, timestamp, type, CASE WHEN fromWalletId IS NULL THEN amount ELSE COALESCE(sharedTotal, amount) END AS amount,
            destination_amount, fromWalletId, toWalletId, description, parts, original_currency AS currency,
            CASE WHEN fromWalletId IS NOT NULL AND sharedTotal IS NOT NULL THEN amount END AS ownPart
        FROM transactions
        WHERE userId = :userId AND isDeleted = 0 AND timestamp BETWEEN :start AND :end
    """)
    suspend fun getEntriesBetween(userId: String, start: Long, end: Long): List<SavedEntryRow>

    @Query("""
        SELECT id, timestamp, type, amount, destination_amount, fromWalletId, toWalletId, description, parts, original_currency AS currency, NULL AS ownPart
        FROM transactions INDEXED BY index_transactions_importId
        WHERE userId = :userId AND isDeleted = 0 AND importId = :importId
    """)
    suspend fun getEntriesOf(userId: String, importId: String): List<SavedEntryRow>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Query("""
        SELECT COUNT(*) AS written,
            COUNT(CASE WHEN isDeleted = 0 THEN 1 END) AS existing,
            COUNT(CASE WHEN isDeleted = 0 AND updatedAt != createdAt THEN 1 END) AS changed
        FROM transactions INDEXED BY index_transactions_importId WHERE userId = :userId AND importId = :importId
    """)
    suspend fun countEntriesOf(userId: String, importId: String): ImportCounts

    @Query("SELECT DISTINCT tags FROM transactions INDEXED BY index_transactions_tags WHERE userId = :userId AND isDeleted = 0 AND tags > ''")
    suspend fun getTags(userId: String): List<String>

    @Query("DELETE FROM transactions INDEXED BY index_transactions_importId WHERE userId = :userId AND importId = :importId")
    suspend fun deleteEntriesOf(userId: String, importId: String)

    /** Deleted ones count as well. */
    @Query("SELECT COUNT(*) FROM wallets WHERE userId = :userId AND id IN (:ids)")
    suspend fun countWallets(userId: String, ids: List<String>): Int

    /** Wallets with a transaction or a debit card, and wallets that a recurring transaction goes to or comes from, or a savings circle or a loan is paid from. */
    @Query("""
        SELECT fromWalletId FROM transactions WHERE userId = :userId AND isDeleted = 0 AND fromWalletId IS NOT NULL
        UNION SELECT toWalletId FROM transactions WHERE userId = :userId AND isDeleted = 0 AND toWalletId IS NOT NULL
        UNION SELECT fromWalletId FROM recurring_transactions WHERE userId = :userId AND fromWalletId IS NOT NULL
        UNION SELECT toWalletId FROM recurring_transactions WHERE userId = :userId AND toWalletId IS NOT NULL
        UNION SELECT walletId FROM debit_cards WHERE userId = :userId AND isDeleted = 0
        UNION SELECT walletId FROM savings_circles WHERE userId = :userId AND walletId IS NOT NULL
        UNION SELECT walletId FROM loans WHERE userId = :userId AND walletId IS NOT NULL
    """)
    suspend fun getUsedWalletIds(userId: String): List<String>

    /** Categories of transactions, of recurring ones and of budgets, and those with others below them. */
    @Query("""
        SELECT categoryId FROM transactions WHERE userId = :userId AND isDeleted = 0
        UNION SELECT categories.id FROM categories JOIN transactions
            ON transactions.parts IS NOT NULL AND instr(transactions.parts, '"' || categories.id || '"') > 0
            WHERE transactions.userId = :userId AND transactions.isDeleted = 0
        UNION SELECT categoryId FROM recurring_transactions WHERE userId = :userId
        UNION SELECT categoryId FROM budgets WHERE userId = :userId
        UNION SELECT parentId FROM categories WHERE userId = :userId AND isDeleted = 0 AND parentId IS NOT NULL
    """)
    suspend fun getUsedCategoryIds(userId: String): List<String>

    @Query("DELETE FROM wallets WHERE userId = :userId AND id IN (:ids)")
    suspend fun deleteWallets(userId: String, ids: List<String>)

    @Query("DELETE FROM categories WHERE userId = :userId AND id IN (:ids)")
    suspend fun deleteCategories(userId: String, ids: List<String>)

    /** Only one that nobody has changed since it was added, and that nothing is in. */
    @Query("""
        DELETE FROM currencies WHERE code = :code AND is_default = 0 AND is_system_currency = 0 AND updated_at = created_at
        AND NOT EXISTS (SELECT 1 FROM wallets WHERE currency = :code AND isDeleted = 0)
        AND NOT EXISTS (SELECT 1 FROM budgets WHERE currency = :code)
        AND NOT EXISTS (SELECT 1 FROM person_debts WHERE currency = :code AND isDeleted = 0)
        AND NOT EXISTS (SELECT 1 FROM savings_circles WHERE currency = :code AND isDeleted = 0)
        AND NOT EXISTS (SELECT 1 FROM loans WHERE currency = :code AND isDeleted = 0)
        AND NOT EXISTS (SELECT 1 FROM belongings WHERE currency = :code AND isDeleted = 0)
    """)
    suspend fun deleteUnusedCurrency(code: String)
}
