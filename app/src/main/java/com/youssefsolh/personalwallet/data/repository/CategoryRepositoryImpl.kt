package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CategoryRepositoryImpl @Inject constructor(
    private val categoryDao: CategoryDao,
    private val currentUserProvider: CurrentUserProvider
) : CategoryRepository {

    override suspend fun getAllCategoriesIncludingDeleted(): Flow<List<Category>> {
        val userId = currentUserProvider.getCurrentUserId()
        return categoryDao.getAllCategoriesIncludingDeleted(userId).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getCategoriesByType(type: TransactionType): Flow<List<Category>> {
        val userId = currentUserProvider.getCurrentUserId()
        return categoryDao.getCategoriesByType(userId, type.name).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getCategoryById(id: String): Category? {
        val userId = currentUserProvider.getCurrentUserId()
        return categoryDao.getCategoryById(userId, id)?.toDomain()
    }

    override suspend fun getCategoryEvenIfDeleted(id: String): Category? =
        categoryDao.getCategoryEvenIfDeleted(currentUserProvider.getCurrentUserId(), id)?.toDomain()

    override suspend fun insertCategory(category: Category) {
        val userId = currentUserProvider.getCurrentUserId()
        categoryDao.insertCategory(category.toEntity(userId))
    }

    override suspend fun updateCategory(category: Category) {
        val userId = currentUserProvider.getCurrentUserId()
        // Built-in categories are shared by every account; saving one here would take it from the others
        if (categoryDao.getCategoryById(userId, category.id)?.userId != userId) {
            throw DomainException(DomainError.CATEGORY_NOT_FOUND, "Not a category of this user")
        }
        categoryDao.updateCategory(category.toEntity(userId))
    }

    override suspend fun deleteCategory(id: String) {
        categoryDao.deleteCategory(id, currentUserProvider.getCurrentUserId())
    }

    override suspend fun makeSubcategoriesMain(parentId: String) {
        categoryDao.makeSubcategoriesMain(parentId, currentUserProvider.getCurrentUserId())
    }

    override suspend fun getDefaultCategories(): List<Category> {
        val userId = currentUserProvider.getCurrentUserId()
        return categoryDao.getDefaultCategories(userId).map { it.toDomain() }
    }
}