package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Budget
import kotlinx.coroutines.flow.Flow

interface BudgetRepository {
    suspend fun getBudgets(): Flow<List<Budget>>

    /** Saves the budget. A category has one budget, so an earlier one for it is replaced. */
    suspend fun setBudget(budget: Budget)
    suspend fun deleteBudget(id: String)
}
