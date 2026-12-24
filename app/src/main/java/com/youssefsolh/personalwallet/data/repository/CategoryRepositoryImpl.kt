package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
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
    private val owner: DataOwner
) : CategoryRepository {

    override suspend fun getAllCategoriesIncludingDeleted(): Flow<List<Category>> {
        val userId = owner.id()
        return categoryDao.getAllCategoriesIncludingDeleted(userId).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getCategoriesByType(type: TransactionType): Flow<List<Category>> {
        val userId = owner.id()
        return categoryDao.getCategoriesByType(userId, type.name).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getCategoryById(id: String): Category? {
        val userId = owner.id()
        return categoryDao.getCategoryById(userId, id)?.toDomain()
    }

    override suspend fun getCategoryEvenIfDeleted(id: String): Category? =
        categoryDao.getCategoryEvenIfDeleted(owner.id(), id)?.toDomain()

    override suspend fun insertCategory(category: Category) {
        val userId = owner.id()
        categoryDao.insertCategory(category.toEntity(userId))
    }

    override suspend fun updateCategory(category: Category) {
        val userId = owner.id()
        // Built-in categories belong to nobody. Saved here, one would become the user's own
        if (categoryDao.getCategoryById(userId, category.id)?.userId != userId) {
            throw DomainException(DomainError.CATEGORY_NOT_FOUND, "Not a category of the user's own")
        }
        categoryDao.updateCategory(category.toEntity(userId))
    }

    override suspend fun deleteCategory(id: String) {
        categoryDao.deleteCategory(id, owner.id())
    }

    override suspend fun restoreCategory(id: String) {
        categoryDao.restoreCategory(id, owner.id())
    }

    override suspend fun makeSubcategoriesMain(parentId: String) {
        categoryDao.makeSubcategoriesMain(parentId, owner.id())
    }

    override suspend fun getDefaultCategories(): List<Category> {
        val userId = owner.id()
        return categoryDao.getDefaultCategories(userId).map { it.toDomain() }
    }
}