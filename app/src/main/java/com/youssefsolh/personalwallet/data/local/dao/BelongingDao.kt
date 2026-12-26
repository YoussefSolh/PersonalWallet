package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.youssefsolh.personalwallet.data.local.entity.BelongingEntity
import com.youssefsolh.personalwallet.data.local.entity.BelongingValueEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BelongingDao {
    @Query("SELECT * FROM belongings WHERE userId = :userId AND isDeleted = 0 ORDER BY createdAt, id")
    fun getBelongings(userId: String): Flow<List<BelongingEntity>>

    /** Of deleted belongings too. */
    @Query("SELECT * FROM belonging_values WHERE userId = :userId ORDER BY day")
    fun getValues(userId: String): Flow<List<BelongingValueEntity>>

    @Query("SELECT * FROM belongings WHERE id = :id AND userId = :userId AND isDeleted = 0")
    suspend fun getBelonging(id: String, userId: String): BelongingEntity?

    @Query("SELECT * FROM belonging_values WHERE belongingId = :belongingId AND userId = :userId ORDER BY day")
    suspend fun getValuesOf(belongingId: String, userId: String): List<BelongingValueEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBelonging(belonging: BelongingEntity)

    @Update
    suspend fun updateBelonging(belonging: BelongingEntity)

    /** So that a copy notices what has changed below a belonging, and what is gone. */
    @Query("UPDATE belongings SET updatedAt = :time WHERE id = :id AND userId = :userId")
    suspend fun markChanged(id: String, userId: String, time: Long)

    /** Takes the place of the value that the day had before. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putValues(values: List<BelongingValueEntity>)

    @Query("DELETE FROM belonging_values WHERE id = :id AND userId = :userId")
    suspend fun deleteValue(id: String, userId: String)

    /** Of every owner: those that were deleted before [deletedBefore]. Their values are left to [deleteValuesWithoutBelonging]. */
    @Query("DELETE FROM belongings WHERE isDeleted = 1 AND updatedAt < :deletedBefore")
    suspend fun deleteForGood(deletedBefore: Long): Int

    @Query("DELETE FROM belonging_values WHERE belongingId NOT IN (SELECT id FROM belongings)")
    suspend fun deleteValuesWithoutBelonging()

    @Query("UPDATE belongings SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignBelongings(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM belongings WHERE userId = :userId")
    suspend fun deleteAllBelongingsForUser(userId: String)

    @Query("UPDATE belonging_values SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignValues(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM belonging_values WHERE userId = :userId")
    suspend fun deleteAllValuesForUser(userId: String)
}
