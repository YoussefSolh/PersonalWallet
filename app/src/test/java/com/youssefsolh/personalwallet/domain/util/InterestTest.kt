package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

class InterestTest {

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()
    private fun change(date: String, amount: String) = CardChange(day(date), BigDecimal(amount))

    private fun account(
        opening: String = "1000.00", rate: String? = "3.65", every: InterestPeriod? = InterestPeriod.MONTH, payDay: Int? = 31, month: Int? = 12,
        since: String = "2026-01-01", decimals: Int = 2
    ) = Wallet(
        id = "s", name = "Savings", balance = BigDecimal(opening), openingBalance = BigDecimal(opening), currencyDecimals = decimals,
        createdAt = LocalDate.parse(since).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        accountType = AccountType.SAVINGS_ACCOUNT, interestRate = rate?.let(::BigDecimal), interestEvery = every, interestDay = payDay, interestMonth = month
    )

    private fun Wallet.on(today: String, vararg changes: CardChange, entered: List<String> = emptyList()) =
        Interest.of(this, changes.toList(), entered.map(::day), day(today))

    private fun ExpectedInterest.text() = "${LocalDate.ofEpochDay(day)}: ${amount.toPlainString()}"

    @Test
    fun `each day counts with the balance at its end`() {
        // 0.10 a day for 1000: from the last day of March on, 30 days until the last of April
        val quiet = account().on("2026-04-10")!!
        assertThat(quiet.next.text()).isEqualTo("2026-04-30: 3.00")
        // What comes in on the 11th counts from that day on: 20 days with 1000, and 10 days before
        val more = account().on("2026-04-15", change("2026-04-10", "1000.00"))!!
        assertThat(more.next.text()).isEqualTo("2026-04-30: 5.00")
        // In and out on one day leaves the end of the day as it was
        assertThat(account().on("2026-04-15", change("2026-04-10", "1000.00"), change("2026-04-10", "-1000.00"))!!.next).isEqualTo(quiet.next)
    }

    @Test
    fun `days below zero earn nothing, and cost nothing`() {
        val outlook = account(opening = "-500.00").on("2026-04-15", change("2026-04-25", "1500.00"))!!
        // Five days with 1000, and what is written down for later counts from its day on
        assertThat(outlook.next.text()).isEqualTo("2026-04-30: 0.50")
    }

    @Test
    fun `nothing is counted before the account was added`() {
        val outlook = account(since = "2026-04-20").on("2026-04-21")!!
        assertThat(outlook.next.text()).isEqualTo("2026-04-30: 1.00")
        assertThat(outlook.toEnter).isNull()
    }

    @Test
    fun `it is rounded once at the end, with the decimals of the currency`() {
        // 100 * 2.5 % * 30 / 365 = 0.2054...
        assertThat(account("100", rate = "2.5").on("2026-04-10")!!.next.text()).isEqualTo("2026-04-30: 0.21")
        assertThat(account("100", rate = "2.5", decimals = 3).on("2026-04-10")!!.next.text()).isEqualTo("2026-04-30: 0.205")
        assertThat(account("100000", rate = "2.5", decimals = 0).on("2026-04-10")!!.next.text()).isEqualTo("2026-04-30: 205")
    }

    @Test
    fun `without a rate there is no estimate and nothing to enter`() {
        assertThat(account(rate = null).on("2026-04-10")).isNull()
        assertThat(account(rate = "0").on("2026-04-10")).isNull()
        assertThat(account().copy(accountType = AccountType.BANK).on("2026-04-10")).isNull()
        assertThat(account().copy(kind = WalletKind.CARD).on("2026-04-10")).isNull()
    }

    @Test
    fun `on its day the interest waits to be entered, until it is there`() {
        assertThat(account().on("2026-04-29")!!.toEnter!!.text()).isEqualTo("2026-03-31: 3.10")
        val due = account().on("2026-04-30")!!
        assertThat(due.toEnter!!.text()).isEqualTo("2026-04-30: 3.00")
        assertThat(due.next.text()).isEqualTo("2026-05-31: 3.10")
        // The bank was a little early, on time, or late
        for (date in listOf("2026-04-23", "2026-04-30", "2026-05-20")) {
            assertThat(account().on("2026-05-23", entered = listOf(date))!!.toEnter).isNull()
        }
        // That was for the month before, or is for the next one
        for (date in listOf("2026-04-22", "2026-05-24")) assertThat(account().on("2026-05-23", entered = listOf(date))!!.toEnter).isNotNull()
    }

    @Test
    fun `it is paid every month, every quarter or every year`() {
        fun next(every: InterestPeriod?, payDay: Int?, month: Int?, today: String) =
            LocalDate.ofEpochDay(account(every = every, payDay = payDay, month = month).on(today)!!.next.day).toString()
        assertThat(next(InterestPeriod.MONTH, 15, 12, "2026-02-14")).isEqualTo("2026-02-15")
        assertThat(next(InterestPeriod.MONTH, 15, 12, "2026-02-15")).isEqualTo("2026-03-15")
        assertThat(next(InterestPeriod.MONTH, 31, 12, "2026-02-01")).isEqualTo("2026-02-28")
        assertThat(next(InterestPeriod.QUARTER, 31, 12, "2026-04-01")).isEqualTo("2026-06-30")
        assertThat(next(InterestPeriod.QUARTER, 1, 1, "2026-11-20")).isEqualTo("2027-01-01")
        assertThat(next(InterestPeriod.QUARTER, 1, 10, "2026-11-20")).isEqualTo("2027-01-01")
        assertThat(next(InterestPeriod.YEAR, 31, 12, "2026-12-31")).isEqualTo("2027-12-31")
        assertThat(next(InterestPeriod.YEAR, 5, 4, "2026-04-04")).isEqualTo("2026-04-05")
        // What nobody has said is the end of each month
        assertThat(next(null, null, null, "2026-04-04")).isEqualTo("2026-04-30")
    }

    @Test
    fun `what is settled is not asked for, and the next time is`() {
        val settled = account().copy(interestSettledUntil = day("2026-04-30"))
        assertThat(settled.on("2026-04-30")!!.toEnter).isNull()
        assertThat(settled.on("2026-05-30")!!.toEnter).isNull()
        assertThat(settled.on("2026-05-31")!!.toEnter!!.text()).isEqualTo("2026-05-31: 3.10")
        // The estimate has nothing to do with it
        assertThat(settled.on("2026-04-30")!!.next).isEqualTo(account().on("2026-04-30")!!.next)
    }

    @Test
    fun `interest is watched from the day a rate is said`() {
        val today = day("2026-04-30")
        val before = account(rate = null)
        val now = account().watchedSince(today, before)
        // Today's may still come, and all that came before is in the balance
        assertThat(now.interestSettledUntil).isEqualTo(today - 1)
        // Another rate changes nothing about that, and neither does an answer that was given today
        assertThat(now.copy(interestRate = BigDecimal("4")).watchedSince(today + 90, now)).isEqualTo(now.copy(interestRate = BigDecimal("4")))
        assertThat(account().copy(interestSettledUntil = today).watchedSince(today, before).interestSettledUntil).isEqualTo(today)
        // Without a rate for a while, nobody knows what came in that time
        assertThat(now.watchedSince(today + 90, before).interestSettledUntil).isEqualTo(today + 89)
        assertThat(before.watchedSince(today, null)).isEqualTo(before)
    }
}
