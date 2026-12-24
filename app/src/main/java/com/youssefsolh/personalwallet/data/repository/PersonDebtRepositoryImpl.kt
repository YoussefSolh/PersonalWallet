package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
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

@Singleton
class PersonDebtRepositoryImpl @Inject constructor(
    private val dao: PersonDebtDao,
    private val currentUserProvider: CurrentUserProvider,
    private val transactionRunner: TransactionRunner
) : PersonDebtRepository {

    override suspend fun getAll(): Flow<List<PersonDebtWithPayments>> {
        val userId = currentUserProvider.getCurrentUserId()
        return combine(dao.getDebts(userId), dao.getPayments(userId)) { debts, payments ->
            val byDebt = payments.map { it.toDomain() }.groupBy { it.debtId }
            debts.map { PersonDebtWithPayments(it.toDomain(), byDebt[it.id].orEmpty()) }
        }
    }

    override suspend fun getById(id: String): PersonDebtWithPayments? {
        val userId = currentUserProvider.getCurrentUserId()
        val debt = dao.getDebt(id, userId) ?: return null
        return PersonDebtWithPayments(debt.toDomain(), dao.getPaymentsOf(id, userId).map { it.toDomain() })
    }

    override suspend fun insertDebt(debt: PersonDebt) =
        dao.insertDebt(debt.toEntity(currentUserProvider.getCurrentUserId()))

    override suspend fun updateDebt(debt: PersonDebt) =
        dao.updateDebt(debt.toEntity(currentUserProvider.getCurrentUserId()))

    override suspend fun deleteDebt(id: String) {
        val userId = currentUserProvider.getCurrentUserId()
        transactionRunner.runInTransaction {
            dao.deletePaymentsOf(id, userId)
            dao.deletePhotosOf(id, userId)
            dao.deleteDebt(id, userId)
        }
    }

    override suspend fun insertPayment(payment: DebtPayment) =
        dao.insertPayment(payment.toEntity(currentUserProvider.getCurrentUserId()))

    override suspend fun deletePayment(id: String) =
        dao.deletePayment(id, currentUserProvider.getCurrentUserId())
}
