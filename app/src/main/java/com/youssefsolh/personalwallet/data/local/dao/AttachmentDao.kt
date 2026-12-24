package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.youssefsolh.personalwallet.data.local.entity.AttachmentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE userId = :userId ORDER BY createdAt")
    fun getAll(userId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE userId = :userId AND recordId = :recordId ORDER BY createdAt")
    fun getForRecord(userId: String, recordId: String): Flow<List<AttachmentEntity>>

    /** Of every owner, to find files that nothing refers to any more. */
    @Query("SELECT DISTINCT fileName FROM attachments")
    suspend fun getAllFileNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attachment: AttachmentEntity)

    @Query("DELETE FROM attachments WHERE id = :id AND userId = :userId")
    suspend fun delete(id: String, userId: String)

    @Query("UPDATE attachments SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    /** Photos of records that were deleted for good. */
    @Query("""
        DELETE FROM attachments
        WHERE recordId NOT IN (SELECT id FROM transactions) AND recordId NOT IN (SELECT id FROM person_debts)
    """)
    suspend fun deleteWithoutRecord()

    @Query("DELETE FROM attachments WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
