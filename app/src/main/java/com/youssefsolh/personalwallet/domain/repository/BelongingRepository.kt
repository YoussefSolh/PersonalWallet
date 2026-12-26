package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import kotlinx.coroutines.flow.Flow

interface BelongingRepository {
    /** The oldest first, without the deleted ones. */
    fun observeAll(): Flow<List<BelongingWithValues>>

    /** Null when it was deleted. */
    suspend fun getById(id: String): BelongingWithValues?
    suspend fun insert(belonging: Belonging)

    /** Also deletes a belonging, with [Belonging.isDeleted], and puts it back. Its values stay with it until it is deleted for good. */
    suspend fun update(belonging: Belonging)

    /** Takes the place of the value that the day had before. */
    suspend fun putValue(value: BelongingValue)

    /** For good. Putting the same one again is the way back. */
    suspend fun deleteValue(value: BelongingValue)
}
