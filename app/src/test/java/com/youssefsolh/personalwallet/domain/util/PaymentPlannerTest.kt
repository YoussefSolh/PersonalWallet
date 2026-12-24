package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection.BORROWED
import com.youssefsolh.personalwallet.domain.model.DebtDirection.LENT
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

class PaymentPlannerTest {

    private fun debt(
        id: String,
        amount: String,
        direction: DebtDirection = LENT,
        currency: String = "USD",
        paid: String? = null,
        date: Long = 1,
        dueDate: Long? = null
    ) = PersonDebtWithPayments(
        PersonDebt(id, "Sam", direction, BigDecimal(amount), currency, date = date, dueDate = dueDate, createdAt = 1),
        listOfNotNull(paid?.let { DebtPayment("p-$id", id, BigDecimal(it), date = 2) })
    )

    /** "tickets 40.00, lunch 20.00 set off" */
    private fun PaymentPlan.written() =
        parts.joinToString { "${it.debtId} ${it.amount.toPlainString()}" + if (it.isSetOff) " set off" else "" }

    private fun PaymentPlan.left() = debts.associate { it.item.debt.id to it.left.toPlainString() }

    private val debts = listOf(
        debt("taxi", "20.00", date = 9),
        debt("lunch", "30.00", dueDate = 200),
        debt("tickets", "60.00", paid = "20.00", dueDate = 100),
        debt("books", "15.00", date = 3),
        debt("hotel", "80.00", currency = "EUR", dueDate = 1),
        debt("bus", "10.00", BORROWED, dueDate = 1),
        debt("old", "99.00", paid = "99.00", dueDate = 1)
    )

    private fun pay(amount: String, direction: DebtDirection = LENT, currency: String = "USD") =
        PaymentPlanner.payment(debts, currency, direction, BigDecimal(amount))

    @Test
    fun `a payment goes to what is due first, then to what has no date, the oldest first`() {
        assertThat(pay("104.00").written()).isEqualTo("tickets 40.00, lunch 30.00, books 15.00, taxi 19.00")
    }

    @Test
    fun `it says which debts it settles and what stays open`() {
        val plan = pay("60.00")
        assertThat(plan.written()).isEqualTo("tickets 40.00, lunch 20.00")
        assertThat(plan.debts.filter { it.isSettled }.map { it.item.debt.id }).containsExactly("tickets")
        assertThat(plan.left()).containsExactly("tickets", "0.00", "lunch", "10.00", "books", "15.00", "taxi", "20.00").inOrder()
        assertThat(plan.left).isEqualTo(BigDecimal("45.00"))
    }

    @Test
    fun `a part that is too small for the first debt stays with it`() {
        assertThat(pay("0.01").written()).isEqualTo("tickets 0.01")
        assertThat(pay("40.00").written()).isEqualTo("tickets 40.00")
    }

    @Test
    fun `each currency and each direction is on its own`() {
        assertThat(pay("80.00", currency = "EUR").written()).isEqualTo("hotel 80.00")
        assertThat(pay("4.00", BORROWED).written()).isEqualTo("bus 4.00")
        assertThat(pay("4.00", BORROWED).debts.map { it.item.debt.id }).containsExactly("bus")
    }

    @Test
    fun `everything can be paid at once, and no cent more`() {
        val all = pay("105.00")
        assertThat(all.left.signum()).isEqualTo(0)
        assertThat(all.debts.all { it.isSettled }).isTrue()

        listOf("105.01" to LENT, "10.01" to BORROWED).forEach { (amount, direction) ->
            val refused = assertThrows(DomainException::class.java) { pay(amount, direction) }
            assertThat(refused.error).isEqualTo(DomainError.PAYMENT_TOO_LARGE)
        }
        // Dollars don't pay for a hotel in euros, and nothing pays what is not there
        assertThrows(DomainException::class.java) { pay("1", BORROWED, "EUR") }
    }

    @Test
    fun `nothing is no payment`() {
        assertThrows(IllegalArgumentException::class.java) { pay("0") }
        assertThrows(IllegalArgumentException::class.java) { pay("-5") }
    }

    private fun settle(vararg debts: PersonDebtWithPayments, currency: String = "USD") =
        PaymentPlanner.settlement(debts.toList(), currency)

    @Test
    fun `settling up sets off what both owe, and only the difference is paid`() {
        val plan = settle(
            debt("tickets", "30.00", dueDate = 1), debt("lunch", "20.00"),
            debt("bus", "12.00", BORROWED, dueDate = 5), debt("coffee", "8.00", BORROWED),
            debt("hotel", "80.00", currency = "EUR")
        )
        assertThat(plan.amount).isEqualTo(BigDecimal("30.00"))
        assertThat(plan.direction).isEqualTo(LENT)
        assertThat(plan.written()).isEqualTo(
            "tickets 20.00 set off, tickets 10.00, lunch 20.00, bus 12.00 set off, coffee 8.00 set off"
        )
        assertThat(plan.debts.all { it.isSettled }).isTrue()
        assertThat(plan.debts.map { it.item.debt.id }).containsExactly("tickets", "bus", "lunch", "coffee")
    }

    @Test
    fun `when the user owes more, the user pays the difference`() {
        val plan = settle(debt("lunch", "20.00"), debt("rent", "500.00", BORROWED, paid = "100.00"))
        assertThat(plan.direction).isEqualTo(BORROWED)
        assertThat(plan.amount).isEqualTo(BigDecimal("380.00"))
        assertThat(plan.written()).isEqualTo("lunch 20.00 set off, rent 20.00 set off, rent 380.00")
    }

    @Test
    fun `when both owe the same, nobody pays anything`() {
        val plan = settle(debt("lunch", "20.00"), debt("bus", "5", BORROWED), debt("taxi", "15.00", BORROWED))
        assertThat(plan.amount.signum()).isEqualTo(0)
        assertThat(plan.parts.all { it.isSetOff }).isTrue()
        assertThat(plan.debts.all { it.isSettled }).isTrue()
    }

    @Test
    fun `whatever is paid, nothing is lost and no debt gets more than it needs`() {
        val random = Random(7)
        repeat(300) { round ->
            val some = List(random.nextInt(1, 8)) { index ->
                val cents = random.nextLong(1, 5_000)
                debt(
                    id = "$index", amount = BigDecimal.valueOf(cents, 2).toPlainString(), direction = DebtDirection.entries.random(random),
                    paid = BigDecimal.valueOf(random.nextLong(0, cents + 1), 2).toPlainString().takeIf { random.nextBoolean() && it != "0.00" },
                    date = random.nextLong(5), dueDate = random.nextLong(5).takeIf { random.nextBoolean() }
                )
            }
            val balance = some.openBalances().singleOrNull() ?: return@repeat
            val settled = PaymentPlanner.settlement(some, "USD")
            assertWithMessage("round $round").that(settled.debts.all { it.isSettled }).isTrue()
            assertThat(settled.amount).isEquivalentAccordingToCompareTo(balance.difference.abs())
            val money = settled.parts.filterNot { it.isSetOff }.fold(BigDecimal.ZERO) { sum, part -> sum + part.amount }
            assertThat(money).isEquivalentAccordingToCompareTo(settled.amount)

            val side = DebtDirection.entries.firstOrNull { balance.of(it).signum() > 0 } ?: return@repeat
            val amount = BigDecimal.valueOf(random.nextLong(1, balance.of(side).movePointRight(2).toLong() + 1), 2)
            val plan = PaymentPlanner.payment(some, "USD", side, amount)
            assertThat(plan.parts.fold(BigDecimal.ZERO) { sum, part -> sum + part.amount }).isEquivalentAccordingToCompareTo(amount)
            assertThat(plan.debts.all { it.left.signum() >= 0 }).isTrue()
            assertThat(plan.left + amount).isEquivalentAccordingToCompareTo(balance.of(side))
            // Only the last debt that gets something may stay open
            val reached = plan.debts.filter { it.paid.signum() > 0 }
            assertThat(reached.dropLast(1).all { it.isSettled }).isTrue()
            assertThat(plan.debts.take(reached.size)).isEqualTo(reached)
        }
    }
}
