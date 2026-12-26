package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits

@Singleton
class BudgetRepositoryImpl @Inject constructor(
    private val budgetDao: BudgetDao,
    private val owner: DataOwner,
    private val transactionRunner: TransactionRunner
) : BudgetRepository {

    override suspend fun getBudgets(): Flow<List<Budget>> =
        budgetDao.getBudgets(owner.id()).map { rows -> rows.map { it.toDomain() } }

    override suspend fun setBudget(budget: Budget) {
        val userId = owner.id()
        transactionRunner.runInTransaction {
            // By id as well, for a budget that was moved to another category
            budgetDao.deleteBudget(budget.id, userId)
            budgetDao.deleteBudgetsForCategory(userId, budget.categoryId)
            budget.requireWithinLimits()
            budgetDao.insertBudget(budget.toEntity(userId))
        }
    }

    override suspend fun deleteBudget(id: String) =
        budgetDao.deleteBudget(id, owner.id())
}
