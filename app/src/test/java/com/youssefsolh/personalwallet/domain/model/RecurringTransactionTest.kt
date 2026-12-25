package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class RecurringTransactionTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private fun rule(
        start: String,
        frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
        end: String? = null,
        nextIndex: Int = 0,
        asksFirst: Boolean = false,
        isPaused: Boolean = false
    ) = RecurringTransaction(
        id = "r", amount = BigDecimal("30.00"), type = TransactionType.EXPENSE, description = "Phone", categoryId = "phone",
        fromWalletId = "bank", toWalletId = null, frequency = frequency, startDate = time.at(start), nextIndex = nextIndex,
        isPaused = isPaused, endDate = end?.let { time.at(it) }, asksFirst = asksFirst
    )

    @Test
    fun `it is due from the start of its day on, whatever time of day the date has`() {
        val rule = rule("2026-03-15T21:40")
        assertThat(rule.isDue(time.at("2026-03-14T23:59"))).isFalse()
        assertThat(rule.isDue(time.at("2026-03-15T00:00"))).isTrue()
        assertThat(rule.isDue(time.at("2026-05-01T12:00"))).isTrue()
    }

    @Test
    fun `it ends with its last day, and not a day earlier`() {
        val end = "2026-05-31T08:00"
        // The last date is later on that day than the time the end was stored with
        assertThat(rule("2026-01-31T20:00", end = end, nextIndex = 4).isDue(time.at("2026-05-31T00:00"))).isTrue()
        assertThat(rule("2026-01-31T20:00", end = end, nextIndex = 5).hasEnded).isTrue()
        assertThat(rule("2026-01-31T20:00", end = end, nextIndex = 5).isDue(time.at("2027-01-01T00:00"))).isFalse()
        assertThat(rule("2026-01-31T20:00", nextIndex = 500).hasEnded).isFalse()
    }

    @Test
    fun `a rule that ends before it begins never comes due`() {
        val rule = rule("2026-03-15T10:00", end = "2026-03-14T10:00")
        assertThat(rule.hasEnded).isTrue()
        assertThat(rule.isDue(time.at("2026-12-01T00:00"))).isFalse()
    }

    @Test
    fun `only a bill waits for an answer, and not while it is paused`() {
        val day = time.at("2026-03-15T07:00")
        assertThat(rule("2026-03-15T10:00", asksFirst = true).isWaiting(day, from = null, work = DailyWorkTimes())).isTrue()
        assertThat(rule("2026-03-16T10:00", asksFirst = true).isWaiting(day, from = null, work = DailyWorkTimes())).isFalse()
        assertThat(rule("2026-03-15T10:00").isWaiting(day, from = null, work = DailyWorkTimes())).isFalse()
        assertThat(rule("2026-03-15T10:00", asksFirst = true, isPaused = true).isWaiting(day, from = null, work = DailyWorkTimes())).isFalse()
    }

    @Test
    fun `the open dates are those from the next one to today, up to the end`() {
        val weekly = rule("2026-03-02T10:00", RecurrenceFrequency.WEEKLY, nextIndex = 1)
        fun open(rule: RecurringTransaction, until: String) = rule.openDates(time.at(until)).map { it.index }

        assertThat(open(weekly, "2026-03-08T23:00")).isEmpty()
        assertThat(open(weekly, "2026-03-09T00:00")).containsExactly(1)
        // Across the change to summer time on 29 March
        assertThat(open(weekly, "2026-03-30T00:00")).containsExactly(1, 2, 3, 4).inOrder()
        assertThat(open(weekly.copy(endDate = time.at("2026-03-16")), "2026-03-30T00:00")).containsExactly(1, 2).inOrder()
        assertThat(open(weekly.copy(isPaused = true), "2026-03-30T00:00")).isEmpty()
        assertThat(weekly.openDates(time.at("2126-01-01"), limit = 5)).hasSize(5)
    }

    @Test
    fun `its transaction is that of the date, unless something else is said`() {
        val rule = rule("2026-01-31T10:00", nextIndex = 1)
        val now = time.at("2026-03-01T08:00")
        with(rule.toTransaction(now)) {
            assertThat(timestamp).isEqualTo(time.at("2026-02-28T10:00"))
            assertThat(amount).isEqualTo(BigDecimal("30.00"))
            assertThat(createdAt).isEqualTo(now)
            assertThat(listOf(description, categoryId, fromWalletId, toWalletId, type))
                .containsExactly("Phone", "phone", "bank", null, TransactionType.EXPENSE).inOrder()
        }
        with(rule.toTransaction(now, amount = BigDecimal("31.90"), date = now)) {
            assertThat(timestamp).isEqualTo(now)
            assertThat(amount).isEqualTo(BigDecimal("31.90"))
        }
    }
}
