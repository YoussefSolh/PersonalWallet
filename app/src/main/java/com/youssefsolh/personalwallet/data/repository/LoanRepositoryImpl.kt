package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.LoanDao
import com.youssefsolh.personalwallet.data.local.entity.LoanEntity
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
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
class LoanRepositoryImpl @Inject constructor(
    private val dao: LoanDao,
    private val owner: DataOwner,
    private val transactionRunner: TransactionRunner
) : LoanRepository {
    override fun observeAll(): Flow<List<LoanWithPayments>> = flow {
        val userId = owner.id()
        emitAll(combine(dao.getLoans(userId), dao.getPayments(userId)) { loans, payments ->
            val byLoan = payments.map { it.toDomain() }.groupBy { it.loanId }
            loans.map { LoanWithPayments(it.toDomain(), byLoan[it.id].orEmpty()) }
        })
    }

    override suspend fun getById(id: String): LoanWithPayments? = dao.getLoan(id, owner.id())?.withPayments()

    override suspend fun findByRule(ruleId: String): LoanWithPayments? = dao.getLoanOfRule(ruleId, owner.id())?.withPayments()

    override suspend fun findByTransaction(transactionId: String): LoanWithPayments? =
        dao.getLoanWith(transactionId, owner.id())?.withPayments()

    private suspend fun LoanEntity.withPayments() =
        LoanWithPayments(toDomain(), dao.getPaymentsOf(id, userId).map { it.toDomain() })

    override suspend fun insert(loan: Loan) = dao.insertLoan(loan.sound().toEntity(owner.id()))

    override suspend fun update(loan: Loan) = dao.updateLoan(loan.sound().toEntity(owner.id()))

    override suspend fun insertPayment(payment: LoanPayment) =
        change(payment.loanId) {
        payment.requireWithinLimits()
        dao.insertPayments(listOf(payment.toEntity(it)))
    }

    override suspend fun deletePayment(payment: LoanPayment) = change(payment.loanId) { dao.deletePayment(payment.id, it) }

    private suspend fun change(loanId: String, write: suspend (userId: String) -> Unit) {
        val userId = owner.id()
        transactionRunner.runInTransaction {
            write(userId)
            dao.markChanged(loanId, userId, System.currentTimeMillis())
        }
    }
}
