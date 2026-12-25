package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.TagChange
import com.youssefsolh.personalwallet.domain.model.UsedTag
import kotlinx.coroutines.flow.Flow

/** The tags of transactions. They live in the transactions themselves. */
interface TagRepository {
    /** Every tag that is in use, the one that was used last first. */
    suspend fun observeTags(): Flow<List<UsedTag>>

    /** The tags of each transaction that has any, by its id. With the deleted ones, which may come back. */
    suspend fun getTagsOfTransactions(): Map<String, List<String>>

    /** Makes these changes. A transaction that has other tags by now than those from before keeps them. */
    suspend fun change(changes: List<TagChange>)
}
