package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

class FakeLoanRepository : LoanRepository {
    private val loans = MutableStateFlow(emptyMap<String, Loan>())
    private val payments = MutableStateFlow(emptyList<LoanPayment>())

    /** Also those of a deleted loan. */
    val stored: List<LoanPayment> get() = payments.value

    private fun all() = loans.value.values.filterNot { it.isDeleted }
        .map { loan -> LoanWithPayments(loan, payments.value.filter { it.loanId == loan.id }.sortedWith(compareBy({ it.day }, { it.createdAt }, { it.id }))) }

    override fun observeAll(): Flow<List<LoanWithPayments>> = combine(loans, payments) { _, _ -> all() }
    override suspend fun getById(id: String) = all().find { it.loan.id == id }
    override suspend fun findByRule(ruleId: String) = all().find { it.loan.recurringId == ruleId }
    override suspend fun findByTransaction(transactionId: String) = all().find { item ->
        item.loan.receivedTransactionId == transactionId || item.payments.any { it.transactionId == transactionId || it.interestTransactionId == transactionId }
    }
    override suspend fun insert(loan: Loan) = update(loan)
    override suspend fun update(loan: Loan) { loans.value += loan.id to loan }
    override suspend fun insertPayment(payment: LoanPayment) { payments.value += payment }
    override suspend fun deletePayment(payment: LoanPayment) { payments.value = payments.value.filterNot { it.id == payment.id } }
}
