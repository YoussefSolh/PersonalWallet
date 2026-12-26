package com.youssefsolh.personalwallet.domain.loans

import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import java.math.BigDecimal
import java.math.RoundingMode

/** How a loan stands today, and how it goes on. */
data class LoanStanding(
    val item: LoanWithPayments,
    /** The number of the next payment, counted from [Loan.firstDueDay]. */
    val nextIndex: Int,
    val decimals: Int
) {
    val loan: Loan get() = item.loan
    val owed: BigDecimal get() = item.owed.max(BigDecimal.ZERO)
    val isPaidOff: Boolean get() = item.owed.signum() <= 0
    val terms: LoanTerms get() = item.terms

    /** The day of the next date, also of a loan that is paid off. */
    val nextDueDay: Long get() = LoanPlanner.dueDay(loan.firstDueDay, nextIndex)

    /** Null when it would never end, which can be after a correction or another rate. */
    val plan: LoanPlan? by lazy { LoanPlanner.plan(owed, terms, loan.firstDueDay, nextIndex, decimals) }

    /** What is due next. Without a plan it is the usual payment, and all of it may be interest. */
    val next: LoanStep? by lazy {
        if (isPaidOff) return@lazy null
        plan?.steps?.firstOrNull() ?: LoanPlanner.interest(owed, loan.ratePerYear, decimals).let { interest ->
            val split = LoanPlanner.split(if (loan.kind == LoanKind.EQUAL_PRINCIPAL) loan.payment + interest else loan.payment, owed, loan.ratePerYear, decimals)
            LoanStep(LoanPlanner.dueDay(loan.firstDueDay, nextIndex), split.principal, split.interest, BigDecimal.ZERO, owed - split.principal)
        }
    }

    val interestPaid: BigDecimal get() = item.payments.fold(BigDecimal.ZERO) { sum, payment -> sum + payment.interest }

    /** How much of the debt is gone, from 0 to 1: of what was borrowed, if the user has said it, or of what was owed at the start. */
    val progress: Float
        get() {
            val whole = maxOf(loan.borrowed ?: loan.owedAtStart, loan.owedAtStart)
            if (whole.signum() <= 0) return 1f
            return (whole - owed).max(BigDecimal.ZERO).divide(whole, 4, RoundingMode.DOWN).toFloat()
        }

    fun effect(extraEach: BigDecimal, extraOnce: BigDecimal): ExtraEffect? =
        LoanPlanner.effect(owed, terms, loan.firstDueDay, nextIndex, decimals, extraEach, extraOnce)

    companion object {
        /** The [rule] counts the dates. Without one it goes on after the last date that was paid, or written down as left out. */
        fun of(item: LoanWithPayments, rule: RecurringTransaction?, decimals: Int) =
            LoanStanding(item, rule?.nextIndex ?: afterLastAnswered(item), decimals)

        private fun afterLastAnswered(item: LoanWithPayments): Int {
            val first = item.loan.firstDueDay
            val last = item.payments.mapNotNull { it.dueDay }.filter { it >= first }.maxOrNull() ?: return 0
            return generateSequence(0) { it + 1 }.first { LoanPlanner.dueDay(first, it) > last }
        }
    }
}

/** The payments that answered a date of the plan. A date that was left out is none. */
private val LoanWithPayments.regular: List<LoanPayment> get() = payments.filter { it.dueDay != null && !it.isCorrection }

val LoanWithPayments.terms: LoanTerms
    get() = LoanTerms(
        kind = loan.kind,
        ratePerYear = loan.ratePerYear,
        payment = loan.payment,
        // More payments than planned: some were smaller, or the bank wanted more. Then the next one is the last
        paymentsLeft = loan.numberOfPayments?.let { (it - regular.size).coerceAtLeast(1) },
        isRateEstimated = loan.isRateEstimated
    )

/** So many payments there have been, for the number of all when the user says how many are left. */
val LoanWithPayments.numberDone: Int get() = regular.size

/** One payment that is two transactions here, because only the interest is spent, and one line on a bank statement. */
data class PaymentInTwo(val transactionId: String, val interestTransactionId: String, val total: BigDecimal, val day: Long)

fun List<LoanWithPayments>.paymentsInTwo(): List<PaymentInTwo> = flatMap { it.payments }.mapNotNull { payment ->
    PaymentInTwo(
        transactionId = payment.transactionId ?: return@mapNotNull null,
        interestTransactionId = payment.interestTransactionId ?: return@mapNotNull null,
        total = payment.paidOff + payment.interest,
        day = payment.day
    )
}
