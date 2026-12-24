package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Query

/** When an owner's records changed last. */
data class OwnerChange(val owner: String, val lastChange: Long)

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
        ) GROUP BY userId
    """)
    suspend fun lastChanges(): List<OwnerChange>
}
