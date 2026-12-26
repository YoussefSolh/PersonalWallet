package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.SavingsCircleDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CircleWithDetails
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import com.youssefsolh.personalwallet.domain.util.sound

@Singleton
class CircleRepositoryImpl @Inject constructor(
    private val dao: SavingsCircleDao,
    private val owner: DataOwner,
    private val transactionRunner: TransactionRunner
) : CircleRepository {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAll(): Flow<List<CircleWithDetails>> = flow {
        val userId = owner.id()
        emitAll(dao.getCircles(userId).flatMapLatest { circles ->
            // Most people have none, and Home asks for them each time it is opened
            if (circles.isEmpty()) return@flatMapLatest flowOf(emptyList())
            combine(dao.getMembers(userId), dao.getPayments(userId)) { members, payments ->
                val membersByCircle = members.map { it.toDomain() }.groupBy { it.circleId }
                val paymentsByCircle = payments.map { it.toDomain() }.groupBy { it.circleId }
                circles.map { CircleWithDetails(it.toDomain(), membersByCircle[it.id].orEmpty(), paymentsByCircle[it.id].orEmpty()) }
            }
        })
    }

    override suspend fun getById(id: String): CircleWithDetails? {
        val userId = owner.id()
        val circle = dao.getCircle(id, userId) ?: return null
        return CircleWithDetails(
            circle.toDomain(), dao.getMembersOf(id, userId).map { it.toDomain() }, dao.getPaymentsOf(id, userId).map { it.toDomain() }
        )
    }

    override suspend fun findByTransaction(transactionId: String): List<CirclePayment> =
        dao.getPaymentsWith(transactionId, owner.id()).map { it.toDomain() }

    override suspend fun insert(circle: SavingsCircle, members: List<CircleMember>) {
        val userId = owner.id()
        transactionRunner.runInTransaction {
            dao.insertCircle(circle.sound().toEntity(userId))
            dao.insertMembers(members.map { it.sound().toEntity(userId) })
        }
    }

    override suspend fun update(circle: SavingsCircle) = dao.updateCircle(circle.sound().toEntity(owner.id()))

    override suspend fun insertMembers(members: List<CircleMember>) =
        change(members.map { it.circleId }) { userId -> dao.insertMembers(members.map { it.sound().toEntity(userId) }) }

    override suspend fun updateMembers(members: List<CircleMember>) =
        change(members.map { it.circleId }) { userId -> dao.updateMembers(members.map { it.sound().toEntity(userId) }) }

    override suspend fun deleteMember(member: CircleMember) = change(listOf(member.circleId)) { dao.deleteMember(member.id, it) }

    override suspend fun insertPayments(payments: List<CirclePayment>) =
        change(payments.map { it.circleId }) { userId -> dao.insertPayments(payments.map { it.sound().toEntity(userId) }) }

    override suspend fun deletePayment(payment: CirclePayment) = change(listOf(payment.circleId)) { dao.deletePayment(payment.id, it) }

    private suspend fun change(circleIds: List<String>, write: suspend (userId: String) -> Unit) {
        val userId = owner.id()
        transactionRunner.runInTransaction {
            write(userId)
            circleIds.distinct().forEach { dao.markChanged(it, userId, System.currentTimeMillis()) }
        }
    }
}
