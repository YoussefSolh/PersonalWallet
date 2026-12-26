package com.youssefsolh.personalwallet.domain.loans

import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Recurrence
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.TimeZone

/** How a loan is paid back. */
enum class LoanKind {
    /** The same amount every month. Less and less of it is interest. */
    EQUAL_PAYMENTS,

    /** The same part of the debt every month, with the interest on top. So the payments get smaller. */
    EQUAL_PRINCIPAL,

    /** Every payment makes the debt smaller by just as much. */
    NO_INTEREST
}

/** What was agreed on, complete enough to work out every payment. */
data class LoanTerms(
    val kind: LoanKind,
    /** Percent a year. Zero without interest. */
    val ratePerYear: BigDecimal,
    /** What is paid every month. With [LoanKind.EQUAL_PRINCIPAL] only the part that makes the debt smaller. */
    val payment: BigDecimal,
    /** How many payments are left. The last one takes the rest, however much that is. Null when it goes on until all is paid. */
    val paymentsLeft: Int? = null,
    /** Nobody has said the rate. It was worked out from the payment and the number of payments. */
    val isRateEstimated: Boolean = false
)

/** One payment of the plan. */
data class LoanStep(
    val day: Long,
    val principal: BigDecimal,
    val interest: BigDecimal,
    /** What is paid on top of the plan. */
    val extra: BigDecimal,
    /** What is owed after it. */
    val left: BigDecimal
) {
    val total: BigDecimal get() = principal + interest + extra
}

/** All payments that are still to come. Empty when nothing is owed. */
data class LoanPlan(val steps: List<LoanStep>) {
    val lastDay: Long? get() = steps.lastOrNull()?.day
    val interest: BigDecimal = steps.fold(BigDecimal.ZERO) { sum, step -> sum + step.interest }
}

/** What paying more changes, compared with the plan without it. */
data class ExtraEffect(val with: LoanPlan, val paymentsFewer: Int, val interestLess: BigDecimal)

/** Why there is no plan. */
enum class LoanProblem {
    /** Two of rate, payment and number of payments are needed, or one of them can't be. */
    TOO_LITTLE_KNOWN,

    /** The payment does not even cover the interest, so the debt would never get smaller. */
    PAYMENT_BELOW_INTEREST,

    /** All payments together are less than what is owed. */
    PAYMENTS_BELOW_DEBT,

    /** It would take longer than anybody lives. */
    TOO_LONG
}

/** Either the terms or why there are none. */
sealed interface LoanAnswer {
    data class Terms(val terms: LoanTerms) : LoanAnswer
    data class Problem(val problem: LoanProblem) : LoanAnswer
}

/** The two halves of a payment: what makes the debt smaller, and what the loan costs. */
data class PaymentSplit(val principal: BigDecimal, val interest: BigDecimal) {
    val total: BigDecimal get() = principal + interest
}

/**
 * Works out how a loan is paid back. It is an estimate, because banks differ:
 *
 * - The interest of a month is a twelfth of the yearly rate on what is owed, however many days the month has.
 *   It is rounded to what the currency has, and so is every payment.
 * - The plan starts from what is owed now. Nobody has to know how the loan began.
 * - The last payment is the one that differs: it takes what rounding, or an agreed last amount, has left over.
 */
object LoanPlanner {
    /** A hundred years. */
    const val MOST_PAYMENTS = 1_200

    /** Percent a year. More is a slip of the finger, or not a loan that a plan could help with. */
    val HIGHEST_RATE = BigDecimal(1_000)

    /** A rate that was worked out can't be more exact than this. */
    private const val RATE_DECIMALS = 4
    private val EXACT = MathContext(34, RoundingMode.HALF_EVEN)
    private val MONTHS_AND_PERCENT = BigDecimal(1_200)
    private val HUNDRED = BigDecimal(100)
    private val ZERO = BigDecimal.ZERO
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    /** Payment number [index], the first one being 0. The 31st is the last day of a shorter month, and the 31st again after it. */
    fun dueDay(first: Long, index: Int): Long =
        Recurrence.date(first * LocalDays.DAY_MILLIS, RecurrenceFrequency.MONTHLY, index, utc).floorDiv(LocalDays.DAY_MILLIS)

    /**
     * Completes what the user knows. With equal payments, two of the three are enough. With all three the last payment
     * takes what is left, as with a car that is paid off at the end. [owed] is what is left today.
     */
    fun terms(owed: BigDecimal, kind: LoanKind, ratePerYear: BigDecimal?, payment: BigDecimal?, payments: Int?, decimals: Int): LoanAnswer {
        val isSound = owed.signum() > 0 && (ratePerYear == null || ratePerYear.signum() >= 0 && ratePerYear <= HIGHEST_RATE) &&
            (payment == null || payment.signum() > 0) && (payments == null || payments in 1..MOST_PAYMENTS)
        if (!isSound) return LoanAnswer.Problem(LoanProblem.TOO_LITTLE_KNOWN)
        val terms = when (kind) {
            LoanKind.NO_INTEREST -> withParts(owed, kind, ZERO, payment, payments, decimals)
            LoanKind.EQUAL_PRINCIPAL -> ratePerYear?.let { withParts(owed, kind, it, payment, payments, decimals) }
            LoanKind.EQUAL_PAYMENTS -> when {
                ratePerYear != null && payment != null -> LoanTerms(kind, ratePerYear, payment, payments)
                ratePerYear != null && payments != null -> LoanTerms(kind, ratePerYear, equalPayment(owed, ratePerYear, payments, decimals), payments)
                payment != null && payments != null -> {
                    val rate = rateOf(owed, payment, payments) ?: return LoanAnswer.Problem(LoanProblem.PAYMENTS_BELOW_DEBT)
                    LoanTerms(kind, rate, payment, payments, isRateEstimated = true)
                }
                else -> null
            }
        } ?: return LoanAnswer.Problem(LoanProblem.TOO_LITTLE_KNOWN)
        if (terms.payment.signum() <= 0) return LoanAnswer.Problem(LoanProblem.TOO_LITTLE_KNOWN)
        return problemOf(owed, terms, decimals)?.let { LoanAnswer.Problem(it) } ?: LoanAnswer.Terms(terms)
    }

    /** Rounded down, so that something is always left for the last one. */
    private fun withParts(owed: BigDecimal, kind: LoanKind, rate: BigDecimal, payment: BigDecimal?, payments: Int?, decimals: Int): LoanTerms? {
        val each = payment ?: payments?.let { owed.divide(BigDecimal(it), decimals, RoundingMode.DOWN) } ?: return null
        return LoanTerms(kind, rate, each, payments)
    }

    /** What has to be paid every month so that nothing is owed after so many [payments]. */
    fun equalPayment(owed: BigDecimal, ratePerYear: BigDecimal, payments: Int, decimals: Int): BigDecimal =
        owed.divide(worthToday(ratePerYear, payments), EXACT).setScale(decimals, RoundingMode.HALF_UP)

    /** The yearly rate at which so many equal payments pay back [owed]. Null when they add up to less, or no loan is that expensive. */
    fun rateOf(owed: BigDecimal, payment: BigDecimal, payments: Int): BigDecimal? {
        val worth = { rate: BigDecimal -> payment * worthToday(rate, payments) }
        if (worth(ZERO) < owed || worth(HIGHEST_RATE) > owed) return null
        var low = ZERO
        var high = HIGHEST_RATE
        // The higher the rate, the smaller the debt that the same payments can carry
        repeat(50) {
            val middle = (low + high).divide(BigDecimal(2), EXACT)
            if (worth(middle) > owed) low = middle else high = middle
        }
        return low.setScale(RATE_DECIMALS, RoundingMode.HALF_UP)
    }

    /** How large a debt one coin a month pays back in so many [payments]. */
    private fun worthToday(ratePerYear: BigDecimal, payments: Int): BigDecimal {
        if (ratePerYear.signum() == 0) return BigDecimal(payments)
        val rate = ratePerYear.divide(MONTHS_AND_PERCENT, EXACT)
        val shrunk = BigDecimal.ONE.divide((BigDecimal.ONE + rate).pow(payments, EXACT), EXACT)
        return (BigDecimal.ONE - shrunk).divide(rate, EXACT)
    }

    /** The interest of one month on what is [owed]. */
    fun interest(owed: BigDecimal, ratePerYear: BigDecimal, decimals: Int): BigDecimal =
        (owed.max(ZERO) * ratePerYear).divide(MONTHS_AND_PERCENT, decimals, RoundingMode.HALF_UP)

    private fun problemOf(owed: BigDecimal, terms: LoanTerms, decimals: Int): LoanProblem? {
        val principal = principalOf(terms, interest(owed, terms.ratePerYear, decimals))
        return when {
            // Someone may pay nothing but the interest, and the whole debt at the end
            principal.signum() < 0 || principal.signum() == 0 && terms.paymentsLeft == null -> LoanProblem.PAYMENT_BELOW_INTEREST
            steps(owed, terms, decimals, ZERO, ZERO) { 0 } == null -> LoanProblem.TOO_LONG
            else -> null
        }
    }

    private fun principalOf(terms: LoanTerms, interest: BigDecimal): BigDecimal =
        if (terms.kind == LoanKind.EQUAL_PRINCIPAL) terms.payment else terms.payment - interest

    /**
     * The payments from now on. [nextIndex] is the number of the next one, counted from [firstDueDay]. [extraEach] is paid on
     * top every month and [extraOnce] with the next payment; both make the loan shorter and leave the payments as they are.
     * Null when it never ends.
     */
    fun plan(
        owed: BigDecimal, terms: LoanTerms, firstDueDay: Long, nextIndex: Int, decimals: Int,
        extraEach: BigDecimal = ZERO, extraOnce: BigDecimal = ZERO
    ): LoanPlan? = steps(owed, terms, decimals, extraEach, extraOnce) { dueDay(firstDueDay, nextIndex + it) }?.let(::LoanPlan)

    private fun steps(
        owed: BigDecimal, terms: LoanTerms, decimals: Int, extraEach: BigDecimal, extraOnce: BigDecimal, dayOf: (Int) -> Long
    ): List<LoanStep>? {
        val steps = mutableListOf<LoanStep>()
        var left = owed
        while (left.signum() > 0) {
            val index = steps.size
            if (index == MOST_PAYMENTS) return null
            val interest = interest(left, terms.ratePerYear, decimals)
            val planned = principalOf(terms, interest)
            // A few coins that rounding has left over are no payment of their own
            val isLast = if (terms.paymentsLeft == null) left - planned <= terms.payment.divide(HUNDRED, EXACT) else index + 1 >= terms.paymentsLeft
            val principal = if (isLast) left else planned.min(left)
            if (principal.signum() < 0 || principal.signum() == 0 && terms.paymentsLeft == null) return null
            val extra = (if (index == 0) extraEach + extraOnce else extraEach).min(left - principal)
            left -= principal + extra
            steps += LoanStep(dayOf(index), principal, interest, extra, left)
        }
        return steps
    }

    /** What it changes to pay more. Null when nothing is owed, or there is no plan. */
    fun effect(
        owed: BigDecimal, terms: LoanTerms, firstDueDay: Long, nextIndex: Int, decimals: Int, extraEach: BigDecimal, extraOnce: BigDecimal
    ): ExtraEffect? {
        val without = plan(owed, terms, firstDueDay, nextIndex, decimals)?.takeIf { it.steps.isNotEmpty() } ?: return null
        val with = plan(owed, terms, firstDueDay, nextIndex, decimals, extraEach, extraOnce) ?: return null
        return ExtraEffect(with, without.steps.size - with.steps.size, without.interest - with.interest)
    }

    /**
     * What a payment of [total] is made of, as long as nobody has said what the bank has made of it. The interest comes
     * first. When there is not enough for it, the debt stays as it is here: only the bank knows what it does about the rest.
     */
    fun split(total: BigDecimal, owed: BigDecimal, ratePerYear: BigDecimal, decimals: Int): PaymentSplit {
        val interest = interest(owed, ratePerYear, decimals).min(total)
        return PaymentSplit(principal = total - interest, interest = interest)
    }
}
