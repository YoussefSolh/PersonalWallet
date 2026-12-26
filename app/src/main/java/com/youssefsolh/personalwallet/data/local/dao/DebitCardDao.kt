package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.youssefsolh.personalwallet.data.local.entity.DebitCardEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DebitCardDao {
    /** With the deleted ones, which past transactions still name. */
    @Query("SELECT * FROM debit_cards WHERE userId = :userId ORDER BY createdAt, id")
    fun getAllIncludingDeleted(userId: String): Flow<List<DebitCardEntity>>

    @Query("SELECT * FROM debit_cards WHERE id = :id AND userId = :userId")
    suspend fun getEvenIfDeleted(id: String, userId: String): DebitCardEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(card: DebitCardEntity)

    @Update
    suspend fun update(card: DebitCardEntity)

    @Query("UPDATE debit_cards SET isDeleted = 1, updatedAt = :timestamp WHERE walletId = :walletId AND userId = :userId AND isDeleted = 0")
    suspend fun deleteOf(walletId: String, userId: String, timestamp: Long = System.currentTimeMillis())

    /** Of every owner: those that were deleted before [deletedBefore] and that no transaction names any more, a recurring one either. */
    @Query("""
        DELETE FROM debit_cards WHERE isDeleted = 1 AND updatedAt < :deletedBefore
        AND NOT EXISTS (SELECT 1 FROM transactions WHERE debitCardId = debit_cards.id)
        AND NOT EXISTS (SELECT 1 FROM recurring_transactions WHERE debitCardId = debit_cards.id)
    """)
    suspend fun deleteForGood(deletedBefore: Long): Int

    @Query("UPDATE debit_cards SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM debit_cards WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
