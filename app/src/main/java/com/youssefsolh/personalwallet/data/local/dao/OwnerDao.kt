package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** When an owner's records changed last. */
data class OwnerChange(val owner: String, val lastChange: Long)

/** How much an owner has written down. [since] is when the first wallet was made. */
data class OwnerUse(val entries: Int, val since: Long?, val holdsData: Boolean)

/** What concerns all owners at once. The other queries only ever see the records of one. */
@Dao
interface OwnerDao {
    /** Everyone who owns something. The built-in categories belong to nobody. */
    @Query("""
        SELECT userId AS owner, MAX(changedAt) AS lastChange FROM (
            SELECT userId, updatedAt AS changedAt FROM wallets
            UNION ALL SELECT userId, updatedAt FROM transactions
            UNION ALL SELECT userId, updatedAt FROM categories WHERE userId <> 'default'
            UNION ALL SELECT userId, updatedAt FROM budgets
            UNION ALL SELECT userId, updatedAt FROM recurring_transactions
            UNION ALL SELECT userId, updatedAt FROM person_debts
            UNION ALL SELECT userId, createdAt FROM debt_payments
            UNION ALL SELECT userId, createdAt FROM attachments
            UNION ALL SELECT userId, updatedAt FROM debit_cards
            UNION ALL SELECT userId, updatedAt FROM savings_circles
            UNION ALL SELECT userId, createdAt FROM circle_members
            UNION ALL SELECT userId, createdAt FROM circle_payments
            UNION ALL SELECT userId, updatedAt FROM loans
            UNION ALL SELECT userId, createdAt FROM loan_payments
            UNION ALL SELECT userId, updatedAt FROM belongings
            UNION ALL SELECT userId, createdAt FROM belonging_values
        ) GROUP BY userId
    """)
    suspend fun lastChanges(): List<OwnerChange>

    /** Counts up to [enough] transactions, and debts, circles, loans and belongings. The empty wallet that every new app begins with holds no data. */
    @Query("""
        SELECT
            (SELECT COUNT(*) FROM (SELECT 1 FROM transactions WHERE userId = :owner AND isDeleted = 0 LIMIT :enough))
                + (SELECT COUNT(*) FROM person_debts WHERE userId = :owner AND isDeleted = 0)
                + (SELECT COUNT(*) FROM savings_circles WHERE userId = :owner AND isDeleted = 0)
                + (SELECT COUNT(*) FROM loans WHERE userId = :owner AND isDeleted = 0)
                + (SELECT COUNT(*) FROM belongings WHERE userId = :owner AND isDeleted = 0) AS entries,
            (SELECT MIN(createdAt) FROM wallets WHERE userId = :owner) AS since,
            (SELECT COUNT(*) FROM wallets WHERE userId = :owner AND isDeleted = 0) > 1
                OR EXISTS (SELECT 1 FROM wallets WHERE userId = :owner AND isDeleted = 0 AND CAST(balance AS REAL) <> 0)
                OR EXISTS (SELECT 1 FROM transactions WHERE userId = :owner AND isDeleted = 0)
                OR EXISTS (SELECT 1 FROM person_debts WHERE userId = :owner AND isDeleted = 0)
                OR EXISTS (SELECT 1 FROM savings_circles WHERE userId = :owner AND isDeleted = 0)
                OR EXISTS (SELECT 1 FROM loans WHERE userId = :owner AND isDeleted = 0)
                OR EXISTS (SELECT 1 FROM belongings WHERE userId = :owner AND isDeleted = 0) AS holdsData
    """)
    fun observeUse(owner: String, enough: Int): Flow<OwnerUse>

    /** Whether there is a debt, a savings circle, a loan or a belonging. They can be there without any wallet. */
    @Query("""
        SELECT EXISTS (SELECT 1 FROM person_debts WHERE userId = :owner AND isDeleted = 0)
            OR EXISTS (SELECT 1 FROM savings_circles WHERE userId = :owner AND isDeleted = 0)
            OR EXISTS (SELECT 1 FROM loans WHERE userId = :owner AND isDeleted = 0)
            OR EXISTS (SELECT 1 FROM belongings WHERE userId = :owner AND isDeleted = 0)
    """)
    suspend fun hasRecordsWithoutWallet(owner: String): Boolean

    /**
     * What is below a circle, a loan or a belonging moves its time as well, so only those are asked.
     * Wallets first: they change with nearly everything else, and there are few of them to look at. The plus sign keeps
     * SQLite from looking up the owner of the transactions in an index: that would find all of them.
     */
    @Query("""
        SELECT EXISTS (SELECT 1 FROM wallets WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM transactions WHERE +userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM categories WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM budgets WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM recurring_transactions WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM person_debts WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM debt_payments WHERE userId = :owner AND createdAt > :time)
            OR EXISTS (SELECT 1 FROM attachments WHERE userId = :owner AND createdAt > :time)
            OR EXISTS (SELECT 1 FROM debit_cards WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM savings_circles WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM loans WHERE userId = :owner AND updatedAt > :time)
            OR EXISTS (SELECT 1 FROM belongings WHERE userId = :owner AND updatedAt > :time)
    """)
    suspend fun wasChangedAfter(owner: String, time: Long): Boolean

    /** Everyone who owns something and whose id begins with [prefix]. Usually that is nobody, which an index tells at once. */
    @Query("""
        SELECT userId FROM transactions WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM wallets WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM categories WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM budgets WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM recurring_transactions WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM person_debts WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM debt_payments WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM attachments WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM debit_cards WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM savings_circles WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM circle_members WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM circle_payments WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM loans WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM loan_payments WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM belongings WHERE userId >= :prefix AND userId < :prefix || '~'
        UNION SELECT userId FROM belonging_values WHERE userId >= :prefix AND userId < :prefix || '~'
    """)
    suspend fun ownersWith(prefix: String): List<String>
}
