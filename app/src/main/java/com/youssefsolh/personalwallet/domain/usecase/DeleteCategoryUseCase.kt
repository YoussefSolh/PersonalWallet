package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject

/**
 * Deletes a category. Transactions that use it go on showing its name, and what belonged to it
 * becomes main categories.
 */
class DeleteCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(categoryId: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            categoryRepository.makeSubcategoriesMain(categoryId)
            categoryRepository.deleteCategory(categoryId)
        }
    }
}
