package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.CircleWithDetails
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.model.RecordOwner
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Tells which transactions belong to a loan or a savings circle, by the id of the transaction. */
fun interface TransactionOwners {
    fun of(transactions: List<Transaction>): Flow<Map<String, RecordOwner>>

    companion object {
        val NONE = TransactionOwners { flowOf(emptyMap()) }
    }
}

/** Reads loans and circles only when one of the transactions can be from there. */
class StoredTransactionOwners @Inject constructor(
    private val loans: LoanRepository,
    private val circles: CircleRepository
) : TransactionOwners {

    override fun of(transactions: List<Transaction>): Flow<Map<String, RecordOwner>> = combine(
        if (transactions.any { it.canBeOfLoan }) loans.observeAll().map { it.flatMap { item -> ofLoan(item) } } else flowOf(emptyList()),
        if (transactions.any { it.categoryId in SystemCategories.circleIds }) circles.observeAll().map { it.flatMap { item -> ofCircle(item) } } else flowOf(emptyList())
    ) { ofLoans, ofCircles -> (ofLoans + ofCircles).toMap() }

    private fun ofLoan(item: LoanWithPayments): List<Pair<String, RecordOwner>> {
        val owner = RecordOwner.Loan(item.loan.id)
        val ids = item.payments.flatMap { listOf(it.transactionId, it.interestTransactionId) } + item.loan.receivedTransactionId
        return ids.filterNotNull().map { it to owner }
    }

    private fun ofCircle(item: CircleWithDetails): List<Pair<String, RecordOwner>> {
        val owner = RecordOwner.Circle(item.circle.id)
        return item.payments.mapNotNull { payment -> payment.transactionId?.let { it to owner } }
    }

    /** The interest is an expense like any other, but for this category. */
    private val Transaction.canBeOfLoan: Boolean
        get() = categoryId in SystemCategories.loanIds || type == TransactionType.EXPENSE && categoryId == DefaultCategories.LOANS
}
