package com.youssefsolh.personalwallet.domain.loans

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.LoanKind
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Test

/** The numbers come from tables that were calculated apart from the app, with fifty digits. */
class LoanPlannerTest {

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()
    private fun String.amount() = BigDecimal(this)
    private val first = day("2026-01-31")

    private fun termsOf(
        owed: String, rate: String? = null, payment: String? = null, payments: Int? = null, kind: LoanKind = LoanKind.EQUAL_PAYMENTS, decimals: Int = 2
    ): LoanTerms = (LoanPlanner.terms(owed.amount(), kind, rate?.amount(), payment?.amount(), payments, decimals) as LoanAnswer.Terms).terms

    private fun problemOf(
        owed: String, rate: String? = null, payment: String? = null, payments: Int? = null, kind: LoanKind = LoanKind.EQUAL_PAYMENTS
    ): LoanProblem? = (LoanPlanner.terms(owed.amount(), kind, rate?.amount(), payment?.amount(), payments, 2) as? LoanAnswer.Problem)?.problem

    private fun plan(owed: String, terms: LoanTerms, decimals: Int = 2, each: String = "0", once: String = "0") =
        LoanPlanner.plan(owed.amount(), terms, first, 0, decimals, each.amount(), once.amount())!!

    private fun LoanStep.text() = "$principal $interest $left"

    @Test
    fun `equal payments follow the table to the last cent`() {
        val plan = plan("1000", termsOf("1000", rate = "12", payments = 6))
        assertThat(plan.steps.map { it.text() }).containsExactly(
            "162.55 10.00 837.45", "164.18 8.37 673.27", "165.82 6.73 507.45", "167.48 5.07 339.97", "169.15 3.40 170.82", "170.82 1.71 0.00"
        ).inOrder()
        assertThat(plan.steps.map { it.total.toPlainString() }).containsExactly("172.55", "172.55", "172.55", "172.55", "172.55", "172.53").inOrder()
    }

    @Test
    fun `payment, interest and last payment are those of the tables, in every currency`() {
        class Case(val owed: String, val rate: String, val payments: Int, val decimals: Int, val payment: String, val interest: String, val last: String)
        val cases = listOf(
            Case("200000", "6", 360, 2, "1199.10", "231677.04", "1200.14"),
            Case("11500", "6.1", 36, 2, "350.37", "1113.45", "350.50"),
            Case("20000", "4.9", 48, 2, "459.68", "2064.68", "459.72"),
            Case("1000000", "1.5", 120, 0, "8979", "77504", "9003"),
            Case("5000", "7.25", 24, 3, "224.430", "386.319", "224.429")
        )
        for (case in cases) {
            val terms = termsOf(case.owed, rate = case.rate, payments = case.payments, decimals = case.decimals)
            val plan = plan(case.owed, terms, case.decimals)
            assertWithMessage(case.owed).that(terms.payment.toPlainString()).isEqualTo(case.payment)
            assertWithMessage(case.owed).that(plan.steps).hasSize(case.payments)
            assertWithMessage(case.owed).that(plan.interest.toPlainString()).isEqualTo(case.interest)
            assertWithMessage(case.owed).that(plan.steps.last().total).isEquivalentAccordingToCompareTo(case.last.amount())
        }
    }

    @Test
    fun `whatever the terms, the parts add up to the debt and nothing is left`() {
        for (kind in LoanKind.entries) for (decimals in 0..3) for (owed in listOf("7001", "12345", "999999")) for (payments in listOf(1, 7, 59, 240)) {
            val terms = termsOf(owed, rate = "7.35", payments = payments, kind = kind, decimals = decimals)
            val steps = plan(owed, terms, decimals).steps
            val name = "$kind $decimals $owed $payments"
            assertWithMessage(name).that(steps.fold(BigDecimal.ZERO) { sum, step -> sum + step.principal }).isEquivalentAccordingToCompareTo(owed.amount())
            assertWithMessage(name).that(steps.last().left.signum()).isEqualTo(0)
            assertWithMessage(name).that(steps.size).isAtMost(payments)
            assertWithMessage(name).that(steps.all { it.principal.signum() > 0 && it.interest.signum() >= 0 && it.total.scale() <= decimals }).isTrue()
        }
    }

    @Test
    fun `equal parts of the debt cost less interest every month`() {
        val plan = plan("12000", termsOf("12000", rate = "6", payments = 12, kind = LoanKind.EQUAL_PRINCIPAL))
        assertThat(plan.steps.map { it.principal.toInt() }.distinct()).containsExactly(1000)
        assertThat(plan.steps.map { it.interest.toInt() }).containsExactly(60, 55, 50, 45, 40, 35, 30, 25, 20, 15, 10, 5).inOrder()
        assertThat(plan.interest).isEquivalentAccordingToCompareTo("390".amount())
    }

    @Test
    fun `without interest the last payment takes what rounding has left`() {
        val plan = plan("1000", termsOf("1000", payments = 3, kind = LoanKind.NO_INTEREST))
        assertThat(plan.steps.map { it.total.toPlainString() }).containsExactly("333.33", "333.33", "333.34").inOrder()
        assertThat(plan.interest.signum()).isEqualTo(0)
        // The rate that somebody typed before choosing this kind counts for nothing
        assertThat(termsOf("1000", rate = "5", payments = 3, kind = LoanKind.NO_INTEREST).ratePerYear.signum()).isEqualTo(0)
        val byPayment = plan("1000", termsOf("1000", payment = "300", kind = LoanKind.NO_INTEREST))
        assertThat(byPayment.steps.map { it.total.toInt() }).containsExactly(300, 300, 300, 100).inOrder()
    }

    @Test
    fun `a running loan needs what is left, the rate and the payment`() {
        val plan = plan("8000", termsOf("8000", rate = "5", payment = "200"))
        assertThat(plan.steps).hasSize(44)
        assertThat(plan.interest).isEquivalentAccordingToCompareTo("769.67".amount())
        assertThat(plan.steps.last().total).isEquivalentAccordingToCompareTo("169.67".amount())
        // The two cents that a rounded payment leaves over are no seventh payment
        assertThat(plan("1000", termsOf("1000", rate = "12", payment = "172.54")).steps).hasSize(6)
    }

    @Test
    fun `the rate is worked out when nobody knows it`() {
        val terms = termsOf("11500", payment = "350.37", payments = 36)
        assertThat(terms.isRateEstimated).isTrue()
        assertThat(terms.ratePerYear.toDouble()).isWithin(0.005).of(6.1)
        assertThat(termsOf("200000", payment = "1199.10", payments = 360).ratePerYear.toDouble()).isWithin(0.001).of(6.0)
        assertThat(termsOf("1200", payment = "100", payments = 12).ratePerYear.signum()).isEqualTo(0)
        assertThat(problemOf("1200", payment = "99", payments = 12)).isEqualTo(LoanProblem.PAYMENTS_BELOW_DEBT)
    }

    @Test
    fun `with all three known the last payment takes a large rest`() {
        val plan = plan("20000", termsOf("20000", rate = "3.99", payment = "250", payments = 36))
        assertThat(plan.steps).hasSize(36)
        assertThat(plan.interest).isEquivalentAccordingToCompareTo("1994.74".amount())
        assertThat(plan.steps.last().total).isEquivalentAccordingToCompareTo("13244.74".amount())
        // Nothing but interest, and everything at the end
        assertThat(plan("12000", termsOf("12000", rate = "6", payment = "60", payments = 12)).steps.last().principal).isEquivalentAccordingToCompareTo("12000".amount())
    }

    @Test
    fun `a payment that does not cover the interest is no plan`() {
        // 100 of interest a month
        assertThat(problemOf("10000", rate = "12", payment = "99.99")).isEqualTo(LoanProblem.PAYMENT_BELOW_INTEREST)
        assertThat(problemOf("10000", rate = "12", payment = "100")).isEqualTo(LoanProblem.PAYMENT_BELOW_INTEREST)
        assertThat(problemOf("10000", rate = "12", payment = "99.99", payments = 24)).isEqualTo(LoanProblem.PAYMENT_BELOW_INTEREST)
        assertThat(problemOf("10000", rate = "12", payment = "101")).isNull()
        assertThat(problemOf("1000000", payment = "1", kind = LoanKind.NO_INTEREST)).isEqualTo(LoanProblem.TOO_LONG)
    }

    @Test
    fun `too little or something impossible is said`() {
        assertThat(problemOf("1000", rate = "5")).isEqualTo(LoanProblem.TOO_LITTLE_KNOWN)
        assertThat(problemOf("1000", payment = "50")).isEqualTo(LoanProblem.TOO_LITTLE_KNOWN)
        assertThat(problemOf("1000", payments = 12, kind = LoanKind.EQUAL_PRINCIPAL)).isEqualTo(LoanProblem.TOO_LITTLE_KNOWN)
        assertThat(problemOf("0", rate = "5", payments = 12)).isEqualTo(LoanProblem.TOO_LITTLE_KNOWN)
        assertThat(problemOf("1000", rate = "-1", payments = 12)).isEqualTo(LoanProblem.TOO_LITTLE_KNOWN)
        assertThat(problemOf("1000", rate = "5", payments = 0)).isEqualTo(LoanProblem.TOO_LITTLE_KNOWN)
        // Not a cent for each month
        assertThat(problemOf("1", payments = 200, kind = LoanKind.NO_INTEREST)).isEqualTo(LoanProblem.TOO_LITTLE_KNOWN)
    }

    @Test
    fun `paying more makes it shorter and cheaper`() {
        val terms = termsOf("200000", rate = "6", payments = 360)
        fun effect(each: String, once: String) =
            LoanPlanner.effect("200000".amount(), terms, first, 0, 2, each.amount(), once.amount())!!
        class Case(val each: String, val once: String, val payments: Int, val interest: String, val last: String)
        for (case in listOf(
            Case("100", "0", 295, "182538.19", "602.79"), Case("0", "10000", 316, "188052.58", "336.08"), Case("50", "1000", 320, "199845.16", "382.26")
        )) {
            val effect = effect(case.each, case.once)
            assertThat(effect.with.steps).hasSize(case.payments)
            assertThat(effect.paymentsFewer).isEqualTo(360 - case.payments)
            assertThat(effect.with.interest).isEquivalentAccordingToCompareTo(case.interest.amount())
            assertThat(effect.interestLess).isEquivalentAccordingToCompareTo("231677.04".amount() - case.interest.amount())
            assertThat(effect.with.steps.last().total).isEquivalentAccordingToCompareTo(case.last.amount())
        }
        assertThat(effect("0", "0").paymentsFewer).isEqualTo(0)
        // More than is owed is not taken
        val all = effect("0", "999999").with.steps.single()
        assertThat(all.total).isEquivalentAccordingToCompareTo("201000".amount())
    }

    @Test
    fun `the days are the same of every month, or its last`() {
        val days = plan("1000", termsOf("1000", rate = "12", payments = 6)).steps.map { LocalDate.ofEpochDay(it.day).toString() }
        assertThat(days).containsExactly("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30", "2026-05-31", "2026-06-30").inOrder()
        assertThat(LocalDate.ofEpochDay(LoanPlanner.dueDay(day("2027-12-31"), 2)).toString()).isEqualTo("2028-02-29")
        assertThat(LocalDate.ofEpochDay(LoanPlanner.dueDay(day("1969-12-31"), 2)).toString()).isEqualTo("1970-02-28")
    }

    @Test
    fun `a payment is interest first`() {
        fun split(total: String) = LoanPlanner.split(total.amount(), "10000".amount(), "12".amount(), 2)
        assertThat(split("350")).isEqualTo(PaymentSplit("250.00".amount(), "100.00".amount()))
        // Nobody but the bank knows what becomes of the 40 that are missing
        assertThat(split("60").interest).isEquivalentAccordingToCompareTo("60".amount())
        assertThat(split("60").principal.signum()).isEqualTo(0)
    }
}
