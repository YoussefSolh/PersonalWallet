package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** A category that was just deleted, with what it takes to undo that. */
data class DeletedCategory(
    val category: Category,
    /** What belonged to it. */
    val subcategoryIds: List<String>
)

/**
 * Deletes a category. Transactions that use it go on showing its name, and what belonged to it
 * becomes main categories.
 */
class DeleteCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(categoryId: String): Result<DeletedCategory> = resultOf {
        transactionRunner.runInTransaction {
            val category = categoryRepository.getCategoryById(categoryId)
                ?: throw DomainException(DomainError.CATEGORY_NOT_FOUND, "This category no longer exists")
            val subcategories = categoryRepository.getCategoriesByType(category.type).first().filter { it.parentId == categoryId }
            categoryRepository.makeSubcategoriesMain(categoryId)
            categoryRepository.deleteCategory(categoryId)
            DeletedCategory(category, subcategories.map { it.id })
        }
    }

    /** Brings it back, with what belonged to it. What has found another place since stays there. */
    suspend fun undo(deleted: DeletedCategory): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val id = deleted.category.id
            categoryRepository.restoreCategory(id)
            // What was deleted is cleared away for good after a while
            if (categoryRepository.getCategoryById(id) == null) categoryRepository.insertCategory(deleted.category)
            val all = categoryRepository.getCategoriesByType(deleted.category.type).first()
            val possibleParents = all.possibleParents(ownId = null).map { it.id }
            all.filter { it.id == id && it.parentId != null && it.parentId !in possibleParents }
                .forEach { categoryRepository.updateCategory(it.copy(parentId = null)) }
            all.filter { it.id in deleted.subcategoryIds && it.parentId == null && all.none { other -> other.parentId == it.id } }
                .forEach { categoryRepository.updateCategory(it.copy(parentId = id)) }
        }
    }
}
