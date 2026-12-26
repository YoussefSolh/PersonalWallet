package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import java.math.BigDecimal

@Entity(tableName = "loans", indices = [Index("userId")])
data class LoanEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val name: String,
    val lender: String,
    val currency: String,
    val note: String,
    val borrowed: String?,
    val owedAtStart: String,
    val startedOn: Long,
    val firstDueDay: Long,
    val kind: String,
    val ratePerYear: String,
    val isRateEstimated: Boolean,
    val payment: String,
    val numberOfPayments: Int?,
    val walletId: String?,
    val recurringId: String?,
    val receivedTransactionId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean
)

fun LoanEntity.toDomain() = Loan(
    id = id,
    name = name,
    lender = lender,
    currency = currency,
    note = note,
    borrowed = borrowed?.let { BigDecimal(it) },
    owedAtStart = BigDecimal(owedAtStart),
    startedOn = startedOn,
    firstDueDay = firstDueDay,
    kind = LoanKind.valueOf(kind),
    ratePerYear = BigDecimal(ratePerYear),
    isRateEstimated = isRateEstimated,
    payment = BigDecimal(payment),
    numberOfPayments = numberOfPayments,
    walletId = walletId,
    recurringId = recurringId,
    receivedTransactionId = receivedTransactionId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun Loan.toEntity(userId: String) = LoanEntity(
    id = id,
    userId = userId,
    name = name,
    lender = lender,
    currency = currency,
    note = note,
    borrowed = borrowed?.toPlainString(),
    owedAtStart = owedAtStart.toPlainString(),
    startedOn = startedOn,
    firstDueDay = firstDueDay,
    kind = kind.name,
    ratePerYear = ratePerYear.toPlainString(),
    isRateEstimated = isRateEstimated,
    payment = payment.toPlainString(),
    numberOfPayments = numberOfPayments,
    walletId = walletId,
    recurringId = recurringId,
    receivedTransactionId = receivedTransactionId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

@Entity(tableName = "loan_payments", indices = [Index("userId"), Index("loanId"), Index("transactionId"), Index("interestTransactionId")])
data class LoanPaymentEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val loanId: String,
    val day: Long,
    val dueDay: Long?,
    val principal: String,
    val interest: String,
    val extra: String,
    val transactionId: String?,
    val interestTransactionId: String?,
    val isCorrection: Boolean,
    val createdAt: Long
)

fun LoanPaymentEntity.toDomain() = LoanPayment(
    id = id,
    loanId = loanId,
    day = day,
    dueDay = dueDay,
    principal = BigDecimal(principal),
    interest = BigDecimal(interest),
    extra = BigDecimal(extra),
    transactionId = transactionId,
    interestTransactionId = interestTransactionId,
    isCorrection = isCorrection,
    createdAt = createdAt
)

fun LoanPayment.toEntity(userId: String) = LoanPaymentEntity(
    id = id,
    userId = userId,
    loanId = loanId,
    day = day,
    dueDay = dueDay,
    principal = principal.toPlainString(),
    interest = interest.toPlainString(),
    extra = extra.toPlainString(),
    transactionId = transactionId,
    interestTransactionId = interestTransactionId,
    isCorrection = isCorrection,
    createdAt = createdAt
)
