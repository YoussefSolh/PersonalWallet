package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.BelongingDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits
import com.youssefsolh.personalwallet.domain.util.sound

@Singleton
class BelongingRepositoryImpl @Inject constructor(
    private val dao: BelongingDao,
    private val owner: DataOwner,
    private val transactionRunner: TransactionRunner
) : BelongingRepository {
    override fun observeAll(): Flow<List<BelongingWithValues>> = flow {
        val userId = owner.id()
        emitAll(combine(dao.getBelongings(userId), dao.getValues(userId)) { belongings, values ->
            val byBelonging = values.map { it.toDomain() }.groupBy { it.belongingId }
            belongings.map { BelongingWithValues(it.toDomain(), byBelonging[it.id].orEmpty()) }
        })
    }

    override suspend fun getById(id: String): BelongingWithValues? {
        val userId = owner.id()
        val belonging = dao.getBelonging(id, userId) ?: return null
        return BelongingWithValues(belonging.toDomain(), dao.getValuesOf(id, userId).map { it.toDomain() })
    }

    override suspend fun insert(belonging: Belonging) = dao.insertBelonging(belonging.sound().toEntity(owner.id()))

    override suspend fun update(belonging: Belonging) = dao.updateBelonging(belonging.sound().toEntity(owner.id()))

    override suspend fun putValue(value: BelongingValue) = change(value.belongingId) {
        value.requireWithinLimits()
        dao.putValues(listOf(value.toEntity(it)))
    }

    override suspend fun deleteValue(value: BelongingValue) = change(value.belongingId) { dao.deleteValue(value.id, it) }

    private suspend fun change(belongingId: String, write: suspend (userId: String) -> Unit) {
        val userId = owner.id()
        transactionRunner.runInTransaction {
            write(userId)
            dao.markChanged(belongingId, userId, System.currentTimeMillis())
        }
    }
}
