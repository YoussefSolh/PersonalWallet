package com.youssefsolh.personalwallet.domain.circles

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** What is said about a circle on which day. */
class CircleNewsTest {

    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    private val circle = SavingsCircle(
        id = "c", name = "Family", currency = "USD", contribution = BigDecimal("100"), frequency = RecurrenceFrequency.MONTHLY,
        startDay = day("2026-01-10"), rounds = 3, isOrganiser = true
    )
    private val book = CircleBook(
        circle,
        listOf(
            CircleMember("me", "c", "", isMe = true, place = 2), CircleMember("Ali", "c", "Ali", place = 1),
            CircleMember("Mona", "c", "Mona", place = 3, isHalf = true)
        )
    )

    private fun CircleBook.paid(member: String, round: Int) = copy(
        payments = payments + CirclePayment(
            "$member$round", "c", member, round, CirclePaymentDirection.PAID_IN, if (member == "Mona") BigDecimal("50") else BigDecimal("100"), 0L
        )
    )

    private fun CircleBook.told(today: String, lastTold: String, daysBefore: Int = 0) =
        toldOn(day(lastTold) + 1..day(today), daysBefore).map { "${it.kind} ${it.round} ${it.amount.toInt()}" }

    @Test
    fun `a payment is told of on its day and once more on the next one`() {
        assertThat(book.told("2026-01-09", "2026-01-08")).isEmpty()
        assertThat(book.told("2026-01-10", "2026-01-09")).containsExactly("PAY_IN 1 100")
        assertThat(book.told("2026-01-11", "2026-01-10")).containsExactly("PAY_IN 1 100", "LIST 1 150")
        assertThat(book.told("2026-01-12", "2026-01-11")).isEmpty()
        assertThat(book.paid("me", 1).told("2026-01-10", "2026-01-09")).isEmpty()
    }

    @Test
    fun `with days in advance it is told of then as well`() {
        assertThat(book.told("2026-01-07", "2026-01-06", daysBefore = 3)).containsExactly("PAY_IN 1 100")
        assertThat(book.told("2026-01-08", "2026-01-07", daysBefore = 3)).isEmpty()
    }

    @Test
    fun `the turn is told of on its day, and not in advance`() {
        val upToDate = book.paid("me", 1).paid("Ali", 1).paid("Mona", 1)
        assertThat(upToDate.told("2026-02-07", "2026-02-06", daysBefore = 3)).containsExactly("PAY_IN 2 100")
        assertThat(upToDate.told("2026-02-10", "2026-02-09")).containsExactly("PAY_IN 2 100", "GET_POT 2 300")
    }

    @Test
    fun `what was missed while the phone was off is told once`() {
        assertThat(book.told("2026-01-20", "2026-01-05")).containsExactly("PAY_IN 1 100", "LIST 1 150")
    }

    @Test
    fun `behind the bell it stays until it is done`() {
        assertThat(book.newsOn(day("2026-02-01")).map { it.kind }).containsExactly(CircleNews.Kind.PAY_IN, CircleNews.Kind.LIST)
        val done = book.paid("me", 1).paid("Ali", 1).paid("Mona", 1)
        assertThat(done.newsOn(day("2026-02-01"))).isEmpty()
    }

    @Test
    fun `only whoever keeps the list hears of the others`() {
        val own = book.copy(circle = circle.copy(isOrganiser = false))
        assertThat(own.newsOn(day("2026-02-01")).map { it.kind }).containsExactly(CircleNews.Kind.PAY_IN)
        assertThat(book.copy(circle = circle.copy(closedDay = day("2026-01-15"))).newsOn(day("2026-02-01"))).isEmpty()
    }

    @Test
    fun `of a weekly group with a week in advance it is about the round that is due`() {
        val weekly = CircleBook(
            circle.copy(frequency = RecurrenceFrequency.WEEKLY, rounds = 6, isOrganiser = false), listOf(CircleMember("me", "c", "", isMe = true, place = 5))
        )
        assertThat(weekly.told("2026-01-10", "2026-01-09", daysBefore = 7)).containsExactly("PAY_IN 1 100")
        assertThat(weekly.paid("me", 1).told("2026-01-10", "2026-01-09", daysBefore = 7)).containsExactly("PAY_IN 2 100")
        // After three weeks without the phone, the oldest one that is open
        assertThat(weekly.told("2026-01-31", "2026-01-08", daysBefore = 7)).containsExactly("PAY_IN 1 100")
        assertThat(weekly.paid("me", 1).paid("me", 3).told("2026-01-31", "2026-01-08")).containsExactly("PAY_IN 2 100")
    }
}
