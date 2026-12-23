package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import kotlinx.coroutines.flow.Flow

interface RecurringTransactionRepository {
    suspend fun getAll(): Flow<List<RecurringTransaction>>
    suspend fun getById(id: String): RecurringTransaction?
    suspend fun insert(rule: RecurringTransaction)
    suspend fun update(rule: RecurringTransaction)
    suspend fun delete(id: String)
}
