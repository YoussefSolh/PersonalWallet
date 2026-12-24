package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject

class CreateCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(category: Category) = transactionRunner.runInTransaction {
        categoryRepository.requireParentFits(category)
        categoryRepository.insertCategory(category)
    }
}
