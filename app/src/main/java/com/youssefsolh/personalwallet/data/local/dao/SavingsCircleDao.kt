package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.youssefsolh.personalwallet.data.local.entity.CircleMemberEntity
import com.youssefsolh.personalwallet.data.local.entity.CirclePaymentEntity
import com.youssefsolh.personalwallet.data.local.entity.SavingsCircleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavingsCircleDao {
    @Query("SELECT * FROM savings_circles WHERE userId = :userId AND isDeleted = 0 ORDER BY createdAt, id")
    fun getCircles(userId: String): Flow<List<SavingsCircleEntity>>

    /** Of deleted circles too, as with the payments. */
    @Query("SELECT * FROM circle_members WHERE userId = :userId ORDER BY place IS NULL, place, createdAt, id")
    fun getMembers(userId: String): Flow<List<CircleMemberEntity>>

    @Query("SELECT * FROM circle_payments WHERE userId = :userId ORDER BY day, createdAt, id")
    fun getPayments(userId: String): Flow<List<CirclePaymentEntity>>

    @Query("SELECT * FROM savings_circles WHERE id = :id AND userId = :userId AND isDeleted = 0")
    suspend fun getCircle(id: String, userId: String): SavingsCircleEntity?

    @Query("SELECT * FROM circle_members WHERE circleId = :circleId AND userId = :userId ORDER BY place IS NULL, place, createdAt, id")
    suspend fun getMembersOf(circleId: String, userId: String): List<CircleMemberEntity>

    @Query("SELECT * FROM circle_payments WHERE circleId = :circleId AND userId = :userId ORDER BY day, createdAt, id")
    suspend fun getPaymentsOf(circleId: String, userId: String): List<CirclePaymentEntity>

    @Query("SELECT * FROM circle_payments WHERE transactionId = :transactionId AND userId = :userId ORDER BY day, createdAt, id")
    suspend fun getPaymentsWith(transactionId: String, userId: String): List<CirclePaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCircle(circle: SavingsCircleEntity)

    @Update
    suspend fun updateCircle(circle: SavingsCircleEntity)

    /** So that a copy notices what has changed below a circle, and what is gone. */
    @Query("UPDATE savings_circles SET updatedAt = :time WHERE id = :id AND userId = :userId")
    suspend fun markChanged(id: String, userId: String, time: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMembers(members: List<CircleMemberEntity>)

    @Update
    suspend fun updateMembers(members: List<CircleMemberEntity>)

    @Query("DELETE FROM circle_members WHERE id = :id AND userId = :userId")
    suspend fun deleteMember(id: String, userId: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayments(payments: List<CirclePaymentEntity>)

    @Query("DELETE FROM circle_payments WHERE id = :id AND userId = :userId")
    suspend fun deletePayment(id: String, userId: String)

    /** Of every owner: those that were deleted before [deletedBefore]. What was below them is left to the next two. */
    @Query("DELETE FROM savings_circles WHERE isDeleted = 1 AND updatedAt < :deletedBefore")
    suspend fun deleteForGood(deletedBefore: Long): Int

    @Query("DELETE FROM circle_members WHERE circleId NOT IN (SELECT id FROM savings_circles)")
    suspend fun deleteMembersWithoutCircle()

    @Query("DELETE FROM circle_payments WHERE circleId NOT IN (SELECT id FROM savings_circles)")
    suspend fun deletePaymentsWithoutCircle()

    @Query("UPDATE savings_circles SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignCircles(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM savings_circles WHERE userId = :userId")
    suspend fun deleteAllCirclesForUser(userId: String)

    @Query("UPDATE circle_members SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignMembers(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM circle_members WHERE userId = :userId")
    suspend fun deleteAllMembersForUser(userId: String)

    @Query("UPDATE circle_payments SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignPayments(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM circle_payments WHERE userId = :userId")
    suspend fun deleteAllPaymentsForUser(userId: String)
}
