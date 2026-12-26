package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.youssefsolh.personalwallet.data.local.entity.AttachmentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AttachmentDao {
    /**
     * The photos that belong into a backup, because their records do. Left out are those of deleted
     * entries, and those of a form that has not been saved yet.
     */
    @Query("""
        SELECT * FROM attachments WHERE userId = :userId AND (
            EXISTS (SELECT 1 FROM transactions WHERE id = attachments.recordId AND isDeleted = 0 AND +userId = :userId)
            OR EXISTS (SELECT 1 FROM person_debts WHERE id = attachments.recordId AND isDeleted = 0 AND +userId = :userId)
        )
        ORDER BY createdAt
    """)
    fun getAll(userId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE userId = :userId AND recordId = :recordId ORDER BY createdAt LIMIT :limit")
    fun getForRecord(userId: String, recordId: String, limit: Int): Flow<List<AttachmentEntity>>

    @Query("SELECT COUNT(*) FROM attachments WHERE userId = :userId AND recordId = :recordId")
    suspend fun countForRecord(userId: String, recordId: String): Int

    /** The records that have a photo. */
    @Query("SELECT DISTINCT recordId FROM attachments WHERE userId = :userId")
    fun getRecordIds(userId: String): Flow<List<String>>

    @Query("SELECT * FROM attachments WHERE id = :id")
    suspend fun getById(id: String): AttachmentEntity?

    /** Of every owner, to find files that nothing refers to any more. */
    @Query("SELECT DISTINCT fileName FROM attachments")
    suspend fun getAllFileNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attachment: AttachmentEntity)

    /** The file has come back under another name, because there was a different one under its own. */
    @Query("UPDATE attachments SET fileName = :fileName WHERE id = :id")
    suspend fun setFileName(id: String, fileName: String)

    @Query("DELETE FROM attachments WHERE id = :id AND userId = :userId")
    suspend fun delete(id: String, userId: String)

    @Query("UPDATE attachments SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    /**
     * Photos of records that were deleted for good, and of forms that were never saved. A form can
     * still be open, or come back after Android closed the app: what was added since [addedBefore] stays.
     */
    @Query("""
        DELETE FROM attachments
        WHERE recordId NOT IN (SELECT id FROM transactions) AND recordId NOT IN (SELECT id FROM person_debts)
        AND createdAt < :addedBefore
    """)
    suspend fun deleteWithoutRecord(addedBefore: Long)

    /** The photos of one form that was left without saving. Does nothing if the record exists. */
    @Query("""
        DELETE FROM attachments WHERE recordId = :recordId
        AND recordId NOT IN (SELECT id FROM transactions) AND recordId NOT IN (SELECT id FROM person_debts)
    """)
    suspend fun deleteUnsaved(recordId: String)

    @Query("DELETE FROM attachments WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
