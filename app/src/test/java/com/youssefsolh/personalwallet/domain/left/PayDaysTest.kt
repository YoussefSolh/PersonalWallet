package com.youssefsolh.personalwallet.domain.left

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** When the next pay day is. */
class PayDaysTest {

    @get:Rule
    val time = FixedTime()

    private fun day(date: String): Long = LocalDate.parse(date).toEpochDay()

    private fun find(payDay: PayDay, now: String, monthStart: Int = 1, incomes: List<RecurringTransaction> = emptyList()): NextPayDay? =
        PayDays.next(payDay, time.at(now), Periods(monthStart), incomes)

    private fun next(payDay: PayDay, now: String, monthStart: Int = 1): String =
        LocalDate.ofEpochDay(find(payDay, now, monthStart)!!.day).toString()

    private fun nextOf(now: String, vararg incomes: RecurringTransaction, payDay: PayDay = PayDay.Income("salary")): String? =
        find(payDay, now, incomes = incomes.toList())?.let { LocalDate.ofEpochDay(it.day).toString() }

    private fun income(
        start: String,
        every: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
        booked: Int = 0,
        id: String = "salary",
        until: String? = null,
        isPaused: Boolean = false
    ) = RecurringTransaction(
        id = id, amount = BigDecimal("3200"), type = TransactionType.INCOME, description = id, categoryId = "salary",
        fromWalletId = null, toWalletId = "bank", frequency = every, startDate = time.at(start), nextIndex = booked,
        endDate = until?.let { time.at(it) }, isPaused = isPaused, asksFirst = true
    )

    // A day of the month

    @Test
    fun `it is the next day on which the user's month starts`() {
        assertThat(next(PayDay.MonthStart, "2026-03-15T10:30", monthStart = 25)).isEqualTo("2026-03-25")
        assertThat(next(PayDay.MonthStart, "2026-03-24T23:59", monthStart = 25)).isEqualTo("2026-03-25")
        assertThat(next(PayDay.MonthStart, "2026-03-15T10:30")).isEqualTo("2026-04-01")
    }

    @Test
    fun `on pay day itself it is about the next one`() {
        assertThat(next(PayDay.MonthStart, "2026-03-25T00:00", monthStart = 25)).isEqualTo("2026-04-25")
        assertThat(next(PayDay.DayOfMonth(25), "2026-03-25T23:59")).isEqualTo("2026-04-25")
        assertThat(next(PayDay.EveryWeeks(1, day("2026-03-20")), "2026-03-20T08:00")).isEqualTo("2026-03-27")
    }

    @Test
    fun `another day than the one the month starts on can be pay day`() {
        assertThat(next(PayDay.DayOfMonth(10), "2026-03-15T10:30", monthStart = 25)).isEqualTo("2026-04-10")
        // Across the end of a year
        assertThat(next(PayDay.DayOfMonth(5), "2026-12-24T10:30")).isEqualTo("2027-01-05")
    }

    @Test
    fun `pay on the 31st comes on the last day of a shorter month`() {
        val last = PayDay.DayOfMonth(31)
        assertThat(next(last, "2026-01-31T09:00")).isEqualTo("2026-02-28")
        assertThat(next(last, "2026-02-27T09:00")).isEqualTo("2026-02-28")
        assertThat(next(last, "2026-02-28T09:00")).isEqualTo("2026-03-31")
        assertThat(next(last, "2026-04-01T09:00")).isEqualTo("2026-04-30")
        assertThat(next(last, "2026-04-30T09:00")).isEqualTo("2026-05-31")
    }

    @Test
    fun `in a leap year February has one day more`() {
        assertThat(next(PayDay.DayOfMonth(31), "2028-02-28T09:00")).isEqualTo("2028-02-29")
        assertThat(next(PayDay.DayOfMonth(30), "2028-02-29T09:00")).isEqualTo("2028-03-30")
        assertThat(next(PayDay.DayOfMonth(29), "2027-02-27T09:00")).isEqualTo("2027-02-28")
        assertThat(next(PayDay.DayOfMonth(29), "2028-02-28T09:00")).isEqualTo("2028-02-29")
    }

    // Weeks

    @Test
    fun `weeks are counted from any pay day, one that is still to come too`() {
        // Fridays
        for (countedFrom in listOf("2026-03-06", "2025-01-03", "2026-07-31")) {
            assertThat(next(PayDay.EveryWeeks(1, day(countedFrom)), "2026-03-15T10:30")).isEqualTo("2026-03-20")
        }
        for (countedFrom in listOf("2026-03-06", "2026-03-20", "2026-04-03")) {
            assertThat(next(PayDay.EveryWeeks(2, day(countedFrom)), "2026-03-15T10:30")).isEqualTo("2026-03-20")
            assertThat(next(PayDay.EveryWeeks(2, day(countedFrom)), "2026-03-20T10:30")).isEqualTo("2026-04-03")
        }
        assertThat(next(PayDay.EveryWeeks(2, day("2026-03-13")), "2026-03-15T10:30")).isEqualTo("2026-03-27")
    }

    @Test
    fun `the change to summer time moves nothing`() {
        time.moveTo("Asia/Beirut")
        // Midnight of 29 March does not exist there, the day starts at one o'clock
        assertThat(next(PayDay.DayOfMonth(29), "2026-03-28T23:59")).isEqualTo("2026-03-29")
        assertThat(next(PayDay.DayOfMonth(29), "2026-03-29T01:00")).isEqualTo("2026-04-29")
        assertThat(next(PayDay.EveryWeeks(1, day("2026-03-22")), "2026-03-28T23:59")).isEqualTo("2026-03-29")
        assertThat(next(PayDay.EveryWeeks(1, day("2026-03-22")), "2026-03-29T01:00")).isEqualTo("2026-04-05")
        val daily = income("2026-03-22T00:00", RecurrenceFrequency.WEEKLY, booked = 1)
        assertThat(nextOf("2026-03-28T23:59", daily)).isEqualTo("2026-03-29")
    }

    // A recurring income

    @Test
    fun `it is the next date of the income that is the pay`() {
        val monthly = income("2026-01-31T09:00", booked = 2)
        assertThat(nextOf("2026-03-15T10:30", monthly, income("2026-03-18", id = "child benefit"))).isEqualTo("2026-03-31")
        assertThat(nextOf("2026-03-31T10:30", monthly.copy(nextIndex = 3))).isEqualTo("2026-04-30")
        assertThat(nextOf("2026-03-15T10:30", income("2026-03-06", RecurrenceFrequency.WEEKLY, booked = 2))).isEqualTo("2026-03-20")
        assertThat(nextOf("2026-03-20T10:30", income("2026-03-06", RecurrenceFrequency.EVERY_TWO_WEEKS, booked = 2))).isEqualTo("2026-04-03")
        assertThat(find(PayDay.Income("salary"), "2026-03-15", incomes = listOf(monthly))?.income).isEqualTo(monthly)
    }

    @Test
    fun `pay that was added early is there, so it is about the next one`() {
        assertThat(nextOf("2026-03-23T10:30", income("2026-03-25", booked = 1))).isEqualTo("2026-04-25")
    }

    @Test
    fun `while the pay is due but not there, pay day stays where it is`() {
        val pay = income("2026-03-25T18:00")
        assertThat(nextOf("2026-03-25T00:00", pay)).isEqualTo("2026-03-25")
        assertThat(nextOf("2026-03-28T12:00", pay)).isEqualTo("2026-03-25")
        assertThat(nextOf("2026-04-24T12:00", pay)).isEqualTo("2026-03-25")
        // It was not answered for a whole month: nobody waits for it any more
        assertThat(nextOf("2026-04-25T12:00", pay)).isEqualTo("2026-05-25")
    }

    @Test
    fun `an income that is paused, has ended or is gone says nothing`() {
        assertThat(nextOf("2026-03-15", income("2026-03-25", isPaused = true))).isNull()
        assertThat(nextOf("2026-03-15", income("2026-02-25", booked = 1, until = "2026-03-24"))).isNull()
        assertThat(nextOf("2026-03-15")).isNull()
        // Its last date still counts
        assertThat(nextOf("2026-03-15", income("2026-02-25", booked = 1, until = "2026-03-25"))).isEqualTo("2026-03-25")
        assertThat(nextOf("2026-03-26", income("2026-02-25", booked = 2, until = "2026-03-25"))).isNull()
    }

    @Test
    fun `for someone who is paid twice a month it is whatever comes first`() {
        val first = income("2026-03-15", id = "first half", booked = 1)
        val second = income("2026-03-31", id = "second half")
        // Nobody is paid every day or once a year
        val interest = income("2026-03-16", RecurrenceFrequency.YEARLY, id = "interest")
        val tips = income("2026-03-17", RecurrenceFrequency.DAILY, id = "tips")
        fun nextIncome(now: String, vararg incomes: RecurringTransaction) = nextOf(now, *incomes, payDay = PayDay.NextIncome)

        assertThat(nextIncome("2026-03-15T10:30", first, second, interest, tips)).isEqualTo("2026-03-31")
        assertThat(nextIncome("2026-03-31T10:30", first, second.copy(nextIndex = 1))).isEqualTo("2026-04-15")
        assertThat(nextIncome("2026-04-01T10:30", first, second)).isEqualTo("2026-03-31")
        assertThat(nextIncome("2026-04-01T10:30", interest)).isNull()
    }
}
