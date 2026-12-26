package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import kotlinx.coroutines.flow.Flow

/** Loans with their payments. Their transactions are up to the caller. */
interface LoanRepository {
    /** The oldest first, without the deleted ones. */
    fun observeAll(): Flow<List<LoanWithPayments>>

    /** Null when it was deleted. */
    suspend fun getById(id: String): LoanWithPayments?

    /** The loan that this recurring transaction asks for the payments of. */
    suspend fun findByRule(ruleId: String): LoanWithPayments?

    /** The loan that this transaction belongs to: the money that came in, a payment, or its interest. */
    suspend fun findByTransaction(transactionId: String): LoanWithPayments?
    suspend fun insert(loan: Loan)

    /** Also deletes a loan, with [Loan.isDeleted], and puts it back. Its payments stay with it until it is deleted for good. */
    suspend fun update(loan: Loan)
    suspend fun insertPayment(payment: LoanPayment)

    /** For good. Inserting the same one again is the way back. */
    suspend fun deletePayment(payment: LoanPayment)
}
