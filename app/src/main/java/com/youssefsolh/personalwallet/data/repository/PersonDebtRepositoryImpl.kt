package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits

@Singleton
class PersonDebtRepositoryImpl @Inject constructor(
    private val dao: PersonDebtDao,
    private val owner: DataOwner,
    private val transactionRunner: TransactionRunner
) : PersonDebtRepository {

    override suspend fun getAll(): Flow<List<PersonDebtWithPayments>> {
        val userId = owner.id()
        return combine(dao.getDebts(userId), dao.getPayments(userId)) { debts, payments ->
            val byDebt = payments.map { it.toDomain() }.groupBy { it.debtId }
            debts.map { PersonDebtWithPayments(it.toDomain(), byDebt[it.id].orEmpty()) }
        }
    }

    override suspend fun getById(id: String): PersonDebtWithPayments? {
        val userId = owner.id()
        val debt = dao.getDebt(id, userId) ?: return null
        return PersonDebtWithPayments(debt.toDomain(), dao.getPaymentsOf(id, userId).map { it.toDomain() })
    }

    override suspend fun getOfExpense(expenseId: String, deleted: Boolean): List<PersonDebtWithPayments> {
        val userId = owner.id()
        return dao.getDebtsOfExpense(expenseId, userId, deleted)
            .map { debt -> PersonDebtWithPayments(debt.toDomain(), dao.getPaymentsOf(debt.id, userId).map { it.toDomain() }) }
    }

    override suspend fun markOfExpense(expenseId: String, isDeleted: Boolean, time: Long) =
        dao.markDebtsOfExpense(expenseId, owner.id(), isDeleted, time)

    override suspend fun insertDebt(debt: PersonDebt) {
        debt.requireWithinLimits()
        dao.insertDebt(debt.toEntity(owner.id()))
    }

    override suspend fun updateDebt(debt: PersonDebt) {
        debt.requireWithinLimits()
        dao.updateDebt(debt.toEntity(owner.id()))
    }

    override suspend fun deleteDebt(id: String) {
        val userId = owner.id()
        transactionRunner.runInTransaction {
            dao.deleteSetOffsOf(id, userId)
            dao.deletePaymentsOf(id, userId)
            dao.deletePhotosOf(id, userId)
            dao.deleteDebt(id, userId)
        }
    }

    override suspend fun insertPayment(payment: DebtPayment) {
        payment.requireWithinLimits()
        dao.insertPayment(payment.toEntity(owner.id()))
    }

    override suspend fun getOtherHalf(payment: DebtPayment): DebtPayment? =
        payment.setOffId?.let { dao.getOtherHalf(it, payment.id, owner.id()) }?.toDomain()

    override suspend fun deletePayment(id: String) =
        dao.deletePayment(id, owner.id())
}
