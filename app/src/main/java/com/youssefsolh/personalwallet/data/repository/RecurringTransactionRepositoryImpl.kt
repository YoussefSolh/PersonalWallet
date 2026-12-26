package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import com.youssefsolh.personalwallet.domain.util.sound

@Singleton
class RecurringTransactionRepositoryImpl @Inject constructor(
    private val dao: RecurringTransactionDao,
    private val owner: DataOwner
) : RecurringTransactionRepository {

    override suspend fun getAll(): Flow<List<RecurringTransaction>> =
        dao.getAll(owner.id()).map { rows -> rows.map { it.toDomain() } }

    override suspend fun getById(id: String): RecurringTransaction? =
        dao.getById(id, owner.id())?.toDomain()

    override suspend fun insert(rule: RecurringTransaction) =
        dao.insert(rule.sound().toEntity(owner.id()))

    override suspend fun update(rule: RecurringTransaction) =
        dao.update(rule.sound().toEntity(owner.id()))

    override suspend fun delete(id: String) = dao.delete(id, owner.id())
}
