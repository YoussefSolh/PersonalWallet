package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CirclesLoansAndBelongingsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var app: AppWithoutScreens

    @Before
    fun open() {
        app = AppWithoutScreens(folder.newFolder())
    }

    @After
    fun close() = app.close()

    private fun circle(id: String = "c") = SavingsCircle(
        id = id, name = "Family", currency = "USD", contribution = BigDecimal("100.00"), frequency = RecurrenceFrequency.MONTHLY,
        startDay = LocalDate.of(2027, 1, 31).toEpochDay(), rounds = 3, isOrganiser = true, walletId = "w", note = "n", closedDay = 4, settledDay = 5,
        createdAt = 1, updatedAt = 1
    )

    private fun payment(id: String, member: String, round: Int, direction: CirclePaymentDirection, amount: String) = CirclePayment(
        id = id, circleId = "c", memberId = member, round = round, direction = direction, amount = BigDecimal(amount), day = round.toLong(),
        transactionId = "t", method = CirclePaymentMethod.CASH, createdAt = 1
    )

    @Test
    fun `a circle comes back as it was saved, and knows what the user has in it`() = runBlocking<Unit> {
        val me = CircleMember("me", "c", "", isMe = true, place = 2, isHalf = true, createdAt = 1)
        val undecided = CircleMember("sam", "c", "Sam", createdAt = 1)
        app.circles.insert(circle(), listOf(undecided, me))
        val payments = listOf(
            payment("1", "me", 1, CirclePaymentDirection.PAID_IN, "50.00"), payment("2", "sam", 1, CirclePaymentDirection.PAID_IN, "100.00"),
            payment("3", "me", 2, CirclePaymentDirection.GOT_POT, "150.00")
        )
        app.circles.insertPayments(payments)

        val saved = app.circles.observeAll().first().single()
        assertThat(saved.circle.copy(updatedAt = 1)).isEqualTo(circle())
        // A backup looks at the circle alone
        assertThat(saved.circle.updatedAt).isGreaterThan(1)
        assertThat(saved.members).containsExactly(me, undecided).inOrder()
        assertThat(saved.payments).isEqualTo(payments)
        assertThat(saved.ownBalance).isEqualTo(BigDecimal("-100.00"))
        assertThat(app.circles.getById("c")).isEqualTo(saved)
        assertThat(app.circles.findByTransaction("t")).hasSize(3)

        app.circles.deletePayment(payments.last())
        assertThat(app.circles.getById("c")!!.payments).hasSize(2)
        app.circles.update(circle().copy(isDeleted = true))
        assertThat(app.circles.observeAll().first()).isEmpty()
        assertThat(app.circles.getById("c")).isNull()
        app.circles.update(circle())
        assertThat(app.circles.getById("c")!!.payments).hasSize(2)
    }

    @Test
    fun `the round of a circle that begins on the last day of a month stays there`() {
        assertThat((1..4).map { LocalDate.ofEpochDay(circle().dayOf(it)).toString() })
            .containsExactly("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30").inOrder()
    }

    @Test
    fun `a loan comes back as it was saved, and is found by all that belongs to it`() = runBlocking<Unit> {
        val loan = Loan(
            id = "l", name = "Car", lender = "Bank", currency = "KWD", note = "n", borrowed = BigDecimal("1000.000"), owedAtStart = BigDecimal("900.000"),
            startedOn = 1, firstDueDay = 2, kind = LoanKind.EQUAL_PAYMENTS, ratePerYear = BigDecimal("4.75"), isRateEstimated = true,
            payment = BigDecimal("50.125"), numberOfPayments = 20, walletId = "w", recurringId = "r", receivedTransactionId = "in", createdAt = 1, updatedAt = 1
        )
        val payment = LoanPayment(
            id = "p", loanId = "l", day = 3, dueDay = 2, principal = BigDecimal("46.000"), interest = BigDecimal("4.125"), extra = BigDecimal("10.000"),
            transactionId = "principal", interestTransactionId = "interest", isCorrection = false, createdAt = 1
        )
        app.loans.insert(loan)
        app.loans.insertPayment(payment)

        val saved = app.loans.observeAll().first().single()
        assertThat(saved.loan.copy(updatedAt = 1)).isEqualTo(loan)
        assertThat(saved.payments).containsExactly(payment)
        assertThat(saved.owed).isEqualTo(BigDecimal("844.000"))
        for (id in listOf("in", "principal", "interest")) assertThat(app.loans.findByTransaction(id)).isEqualTo(saved)
        assertThat(app.loans.findByRule("r")).isEqualTo(saved)
        assertThat(app.loans.findByTransaction("another")).isNull()

        app.loans.update(loan.copy(isDeleted = true))
        assertThat(app.loans.findByRule("r")).isNull()
        assertThat(app.loans.findByTransaction("in")).isNull()
    }

    @Test
    fun `a belonging has one value a day`() = runBlocking<Unit> {
        val gold = Belonging("b", "Ring", BelongingKind.GOLD, "USD", "n", BigDecimal("7.5"), "g", createdAt = 1, updatedAt = 1)
        app.belongings.insert(gold)
        app.belongings.putValue(BelongingValue("1", "b", day = 10, value = BigDecimal("500"), createdAt = 1))
        app.belongings.putValue(BelongingValue("2", "b", day = 5, value = BigDecimal("400"), createdAt = 1))
        app.belongings.putValue(BelongingValue("3", "b", day = 10, value = BigDecimal("510"), createdAt = 1))

        val saved = app.belongings.observeAll().first().single()
        assertThat(saved.belonging.copy(updatedAt = 1)).isEqualTo(gold)
        assertThat(saved.values.map { it.id }).containsExactly("2", "3").inOrder()
        assertThat(listOf(4L, 9L, 10L).map { saved.valueOn(it)?.id }).containsExactly(null, "2", "3").inOrder()
        app.belongings.deleteValue(saved.values.last())
        assertThat(app.belongings.getById("b")!!.values).hasSize(1)
    }

    @Test
    fun `the debts of a shared expense go with it and come back`() = runBlocking<Unit> {
        fun debt(id: String, expense: String?) =
            PersonDebt(id, id, DebtDirection.LENT, BigDecimal("15.00"), "USD", date = 1, createdAt = 1, updatedAt = 1, expenseId = expense)
        listOf(debt("Sam", "dinner"), debt("Kim", "dinner"), debt("Ali", "taxi"), debt("Eva", null)).forEach { app.debts.insertDebt(it) }
        app.debts.insertPayment(DebtPayment("p", "Sam", BigDecimal("5.00"), date = 2, createdAt = 1))

        app.debts.markOfExpense("dinner", isDeleted = true, time = 7)
        assertThat(app.debts.getAll().first().map { it.debt.id }).containsExactly("Ali", "Eva")
        assertThat(app.debts.getById("Sam")).isNull()
        assertThat(app.debts.getOfExpense("dinner")).isEmpty()
        val deleted = app.debts.getOfExpense("dinner", deleted = true)
        assertThat(deleted.map { it.debt.updatedAt }).containsExactly(7L, 7L)
        assertThat(deleted.first { it.debt.id == "Sam" }.payments).hasSize(1)

        app.debts.markOfExpense("dinner", isDeleted = false, time = 8)
        assertThat(app.debts.getOfExpense("dinner").map { it.debt.id }).containsExactly("Sam", "Kim")
    }
}
