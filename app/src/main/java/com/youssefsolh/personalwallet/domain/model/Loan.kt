package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal
import kotlinx.serialization.Serializable

enum class LoanKind {
    /** Every payment is the same, with less interest and more principal in each. */
    EQUAL_PAYMENTS,

    /** Every payment has the same principal, and the interest comes on top. */
    EQUAL_PRINCIPAL,
    NO_INTEREST
}

/**
 * Money borrowed from a bank or a shop, paid back by a plan. Between people there are [PersonDebt]s.
 *
 * Paying it back is not spending, because that much less is owed: its transactions are in [SystemCategories.loanIds], which
 * reports and budgets leave out. The interest is spending, and a transaction of its own in [DefaultCategories.LOANS].
 */
@Serializable
data class Loan(
    val id: String,
    val name: String,
    /** Empty when the user has not said who it is from. */
    val lender: String = "",
    val currency: String,
    val note: String = "",
    /** What was borrowed once. It is only shown, everything is worked out from [owedAtStart]. */
    val borrowed: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** What was owed on the day [startedOn], from which on the app knows the payments. */
    val owedAtStart: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** Days are numbers as in LocalDays. */
    val startedOn: Long,
    /** When the first payment after [startedOn] is due. The others follow every month. */
    val firstDueDay: Long,
    val kind: LoanKind,
    /** Percent a year, zero without interest. */
    val ratePerYear: @Serializable(with = BigDecimalSerializer::class) BigDecimal = BigDecimal.ZERO,
    /** True when the app has worked the rate out from the payments, and the user has not said it. */
    val isRateEstimated: Boolean = false,
    /** What is paid each time. For [LoanKind.EQUAL_PRINCIPAL] only the principal in it. */
    val payment: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** Null when the user knows only the payment. */
    val numberOfPayments: Int? = null,
    val walletId: String? = null,
    /** The [RecurringTransaction] that asks for the payments. */
    val recurringId: String? = null,
    /** The transaction with which the money came into a wallet, if it did. */
    val receivedTransactionId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

/** A payment as it was, which is not always as it was planned. */
@Serializable
data class LoanPayment(
    val id: String,
    val loanId: String,
    /** When it was paid, a number as in LocalDays. */
    val day: Long,
    /** The date of the plan that it answers. Null for an extra payment. A correction has one only when it says that the date was left out. */
    val dueDay: Long? = null,
    /** Below zero only in a correction, when more is owed than the app had thought. */
    val principal: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val interest: @Serializable(with = BigDecimalSerializer::class) BigDecimal = BigDecimal.ZERO,
    /** Paid on top of the plan. It also takes away from what is owed. */
    val extra: @Serializable(with = BigDecimalSerializer::class) BigDecimal = BigDecimal.ZERO,
    /** The transaction with [principal] and [extra]. Null when no wallet paid it. */
    val transactionId: String? = null,
    /** The transaction with [interest]. */
    val interestTransactionId: String? = null,
    /** True when no money was paid: what is owed was put right after a look at the bank's figures, or [dueDay] was left out. */
    val isCorrection: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    /** How much less is owed because of it. */
    val paidOff: BigDecimal get() = principal + extra
}

data class LoanWithPayments(
    val loan: Loan,
    /** The oldest first. */
    val payments: List<LoanPayment> = emptyList()
) {
    /** What is still owed, without interest since the last payment. */
    val owed: BigDecimal get() = payments.fold(loan.owedAtStart) { left, payment -> left - payment.paidOff }
}
