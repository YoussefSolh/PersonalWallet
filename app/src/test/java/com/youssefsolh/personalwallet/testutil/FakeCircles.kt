package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CircleWithDetails
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Savings circles in memory, deleted ones included. */
class FakeCircles : CircleRepository {
    private val stored = MutableStateFlow<Map<String, CircleWithDetails>>(emptyMap())

    override fun observeAll(): Flow<List<CircleWithDetails>> = stored.map { all -> all.values.filterNot { it.circle.isDeleted } }

    override suspend fun getById(id: String): CircleWithDetails? = stored.value[id]?.takeUnless { it.circle.isDeleted }

    override suspend fun findByTransaction(transactionId: String): List<CirclePayment> =
        stored.value.values.flatMap { it.payments }.filter { it.transactionId == transactionId }

    override suspend fun insert(circle: SavingsCircle, members: List<CircleMember>) =
        stored.update { it + (circle.id to CircleWithDetails(circle, members)) }

    override suspend fun update(circle: SavingsCircle) = change(circle.id) { it.copy(circle = circle) }

    override suspend fun insertMembers(members: List<CircleMember>) =
        members.forEach { member -> change(member.circleId) { it.copy(members = it.members + member) } }

    override suspend fun updateMembers(members: List<CircleMember>) = members.forEach { member ->
        change(member.circleId) { of -> of.copy(members = of.members.map { if (it.id == member.id) member else it }) }
    }

    override suspend fun deleteMember(member: CircleMember) =
        change(member.circleId) { of -> of.copy(members = of.members.filterNot { it.id == member.id }) }

    override suspend fun insertPayments(payments: List<CirclePayment>) =
        payments.forEach { payment -> change(payment.circleId) { it.copy(payments = it.payments + payment) } }

    override suspend fun deletePayment(payment: CirclePayment) =
        change(payment.circleId) { of -> of.copy(payments = of.payments.filterNot { it.id == payment.id }) }

    private fun change(id: String, change: (CircleWithDetails) -> CircleWithDetails) =
        stored.update { all -> all[id]?.let { all + (id to change(it)) } ?: all }
}
