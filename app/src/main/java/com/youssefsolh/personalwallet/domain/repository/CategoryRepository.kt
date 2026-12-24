package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import kotlinx.coroutines.flow.Flow

interface CategoryRepository {
    /** Every category ever used, deleted ones included, so past transactions keep their category's name. */
    suspend fun getAllCategoriesIncludingDeleted(): Flow<List<Category>>

    suspend fun getCategoriesByType(type: TransactionType): Flow<List<Category>>
    suspend fun getCategoryById(id: String): Category?

    /** Also when it was deleted, to show the category of a past transaction. */
    suspend fun getCategoryEvenIfDeleted(id: String): Category?
    suspend fun insertCategory(category: Category)
    suspend fun updateCategory(category: Category)
    suspend fun deleteCategory(id: String)

    /** Takes back [deleteCategory]. */
    suspend fun restoreCategory(id: String)

    /** The categories that belong to [parentId] stand on their own from now on. */
    suspend fun makeSubcategoriesMain(parentId: String)
    suspend fun getDefaultCategories(): List<Category>
}