package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * The tags of transactions, as the rows hold them: see tagsToText. The index on them is what makes this quick, because
 * few transactions have any, and "tags > ''" leads to those.
 */
@Dao
interface TagDao {

    @Query("""
        SELECT tags, COUNT(*) AS uses, MAX(timestamp) AS lastUse FROM transactions INDEXED BY index_transactions_tags
        WHERE userId = :userId AND isDeleted = 0 AND tags > '' GROUP BY tags
    """)
    fun observeTags(userId: String): Flow<List<TagsRow>>

    @Query("SELECT id, tags FROM transactions INDEXED BY index_transactions_tags WHERE userId = :userId AND tags > ''")
    suspend fun getTagsOfTransactions(userId: String): List<TaggedRow>

    /**
     * Only where the tags still are [before]. The time of the last change of a deleted transaction is that of its
     * deletion, and stays.
     */
    @Query("""
        UPDATE transactions SET tags = :after, updatedAt = CASE WHEN isDeleted = 0 THEN :now ELSE updatedAt END
        WHERE userId = :userId AND id IN (:ids) AND tags IS :before
    """)
    suspend fun changeTags(ids: List<String>, before: String?, after: String?, userId: String, now: Long)
}

data class TagsRow(val tags: String, val uses: Int, val lastUse: Long)

data class TaggedRow(val id: String, val tags: String)
