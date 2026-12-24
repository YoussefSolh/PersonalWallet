package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.*
import com.youssefsolh.personalwallet.data.local.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE (userId = :userId OR userId = 'default') AND isDeleted = 0 ORDER BY isDefault DESC, name ASC")
    fun getAllCategories(userId: String): Flow<List<CategoryEntity>>

    /** For naming the category of past transactions, whose category may have been deleted since. */
    @Query("SELECT * FROM categories WHERE userId = :userId OR userId = 'default' ORDER BY isDefault DESC, name ASC")
    fun getAllCategoriesIncludingDeleted(userId: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE (userId = :userId OR userId = 'default') AND type = :type AND isDeleted = 0 ORDER BY isDefault DESC, name ASC")
    fun getCategoriesByType(userId: String, type: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE (userId = :userId OR userId = 'default') AND id = :id AND isDeleted = 0")
    suspend fun getCategoryById(userId: String, id: String): CategoryEntity?

    @Query("SELECT * FROM categories WHERE (userId = :userId OR userId = 'default') AND id = :id")
    suspend fun getCategoryEvenIfDeleted(userId: String, id: String): CategoryEntity?

    @Query("SELECT * FROM categories WHERE (userId = :userId OR userId = 'default') AND isDefault = 1 AND isDeleted = 0")
    suspend fun getDefaultCategories(userId: String): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(category: CategoryEntity)

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    // Only the user's own categories can be deleted, never the shared defaults
    @Query("UPDATE categories SET isDeleted = 1, updatedAt = :timestamp WHERE id = :id AND userId = :userId")
    suspend fun deleteCategory(id: String, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE categories SET isDeleted = 0, updatedAt = :timestamp WHERE id = :id AND userId = :userId")
    suspend fun restoreCategory(id: String, userId: String, timestamp: Long = System.currentTimeMillis())

    /** Of every owner: those that were deleted before [deletedBefore] and that nothing needs the name of any more. */
    @Query("""
        DELETE FROM categories WHERE isDeleted = 1 AND isDefault = 0 AND updatedAt < :deletedBefore
        AND id NOT IN (SELECT categoryId FROM transactions)
        AND id NOT IN (SELECT categoryId FROM recurring_transactions)
        AND id NOT IN (SELECT categoryId FROM budgets)
        AND id NOT IN (SELECT parentId FROM categories WHERE parentId IS NOT NULL)
    """)
    suspend fun deleteForGood(deletedBefore: Long): Int

    @Query("UPDATE categories SET parentId = NULL, updatedAt = :timestamp WHERE parentId = :parentId AND userId = :userId")
    suspend fun makeSubcategoriesMain(parentId: String, userId: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE categories SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    // Never matches the shared 'default' categories
    @Query("DELETE FROM categories WHERE userId = :userId")
    suspend fun deleteAllCategoriesForUser(userId: String)
}