package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CircleWithDetails
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import kotlinx.coroutines.flow.Flow

/** Savings circles with their shares and payments. The transactions of the user's own money are up to the caller. */
interface CircleRepository {
    /** The oldest first, without the deleted ones. */
    fun observeAll(): Flow<List<CircleWithDetails>>

    /** Null when it was deleted. */
    suspend fun getById(id: String): CircleWithDetails?

    /** The payments that were made with this transaction. */
    suspend fun findByTransaction(transactionId: String): List<CirclePayment>
    suspend fun insert(circle: SavingsCircle, members: List<CircleMember> = emptyList())

    /**
     * Also deletes a circle, with [SavingsCircle.isDeleted], and puts it back. Its shares and payments stay with it until it
     * is deleted for good.
     */
    suspend fun update(circle: SavingsCircle)
    suspend fun insertMembers(members: List<CircleMember>)
    suspend fun updateMembers(members: List<CircleMember>)
    suspend fun deleteMember(member: CircleMember)
    suspend fun insertPayments(payments: List<CirclePayment>)

    /** For good. Inserting the same one again is the way back. */
    suspend fun deletePayment(payment: CirclePayment)
}
