package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.youssefsolh.personalwallet.data.local.entity.BudgetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets WHERE userId = :userId ORDER BY createdAt")
    fun getBudgets(userId: String): Flow<List<BudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBudget(budget: BudgetEntity)

    @Query("DELETE FROM budgets WHERE id = :id AND userId = :userId")
    suspend fun deleteBudget(id: String, userId: String)

    @Query("DELETE FROM budgets WHERE userId = :userId AND categoryId = :categoryId")
    suspend fun deleteBudgetsForCategory(userId: String, categoryId: String)

    /** Before moving budgets: where both accounts have one for a category, the one moved to keeps its own. */
    @Query("""
        DELETE FROM budgets WHERE userId IN (:fromUserIds)
        AND categoryId IN (SELECT categoryId FROM budgets WHERE userId = :toUserId)
    """)
    suspend fun deleteBudgetsAlreadySetBy(toUserId: String, fromUserIds: List<String>)

    @Query("UPDATE budgets SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM budgets WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
