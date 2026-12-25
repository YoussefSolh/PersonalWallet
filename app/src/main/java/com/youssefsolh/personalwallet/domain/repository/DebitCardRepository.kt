package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.DebitCard
import kotlinx.coroutines.flow.Flow

interface DebitCardRepository {
    /** The oldest first, with the deleted ones: past transactions still name them. */
    fun getAllIncludingDeleted(): Flow<List<DebitCard>>
    suspend fun getEvenIfDeleted(id: String): DebitCard?
    suspend fun insert(card: DebitCard)
    suspend fun update(card: DebitCard)

    /** Deletes the cards of an account, which goes itself. */
    suspend fun deleteOf(walletId: String)
}
