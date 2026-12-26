package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone

/** An interest rate is known. Without one there is nothing to say about interest. */
val Wallet.earnsInterest: Boolean
    get() = kind == WalletKind.NORMAL && accountType == AccountType.SAVINGS_ACCOUNT && (interestRate?.signum() ?: 0) > 0

/**
 * From the day on which the user first says a rate, the app looks out for interest. What was paid before that is in the
 * balance already, under whatever name. [before] is the wallet as it was, null for a new one.
 */
fun Wallet.watchedSince(today: Long, before: Wallet?): Wallet =
    if (earnsInterest && before?.earnsInterest != true) copy(interestSettledUntil = maxOf(today - 1, minOf(interestSettledUntil ?: 0, today))) else this

/** The days on which a savings account gets its interest. Days are numbers, see [LocalDays]. */
class InterestCalendar(
    private val every: InterestPeriod,
    /** Of the month. One that a month does not have is its last day. */
    private val dayOfMonth: Int,
    /** One of the months in which it is paid, 1 to 12. */
    private val month: Int
) {
    /** The first such day after [day]. */
    fun after(day: Long): Long = days(day, step = 1).first { it > day }

    /** The last such day before [day]. */
    fun before(day: Long): Long = days(day, step = -1).first { it < day }

    private fun days(from: Long, step: Int): Sequence<Long> {
        val first = Calendar.getInstance(utc).apply {
            timeInMillis = from * LocalDays.DAY_MILLIS
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return generateSequence { (first.clone() as Calendar).also { first.add(Calendar.MONTH, step) } }
            .filter { (it.get(Calendar.MONTH) + 1 - month) % every.months == 0 }
            .map { it.timeInMillis.floorDiv(LocalDays.DAY_MILLIS) + minOf(dayOfMonth, it.getActualMaximum(Calendar.DAY_OF_MONTH)) - 1 }
    }

    companion object {
        /** What holds as long as the user says nothing else: the end of every month, and of the year. */
        const val LAST_DAY = 31
        const val LAST_MONTH = 12

        fun of(account: Wallet) = InterestCalendar(
            every = account.interestEvery ?: InterestPeriod.MONTH,
            dayOfMonth = account.interestDay ?: LAST_DAY,
            month = account.interestMonth ?: LAST_MONTH
        )

        private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    }
}

/** What the bank should pay on a day. It is an estimate: every bank counts a little differently. */
data class ExpectedInterest(val day: Long, val amount: BigDecimal)

/** What there is to say about the interest of a savings account. */
data class InterestOutlook(
    /** The next time interest is paid, if nothing changes until then. */
    val next: ExpectedInterest,
    /** The last time it was paid, unless that is settled, see [Wallet.interestSettledUntil], or would be nothing. */
    val toEnter: ExpectedInterest?
)

/**
 * Works out the interest of a savings account: for each day the balance at its end, times the rate, divided by 365.
 *
 * - It is rounded once, at the end. Within one stretch of time nothing is earned on interest.
 * - A stretch goes from one day on which interest is paid to the day before the next. What is paid on the day itself
 *   already belongs to the next one.
 * - The app knows nothing about the time before the account was added, so it starts there.
 * - A day below zero earns nothing.
 */
object Interest {
    /** So many days before it was expected, interest that was entered counts as the expected one. */
    private const val EARLY_DAYS = 7
    private val DIVISOR = BigDecimal(365 * 100)

    /** [entered] are the days on which interest was entered in the account. Null for an account that earns none. */
    fun of(account: Wallet, changes: List<CardChange>, entered: List<Long>, today: Long): InterestOutlook? {
        if (!account.earnsInterest) return null
        val calendar = InterestCalendar.of(account)
        val balances = Balances(account, changes)
        val next = calendar.after(today)
        val last = calendar.before(next)
        val isEntered = entered.any { it >= last - EARLY_DAYS && it < next - EARLY_DAYS } || account.interestSettledUntil.let { it != null && it >= last }
        return InterestOutlook(
            next = ExpectedInterest(next, balances.interest(from = last, until = next - 1)),
            toEnter = ExpectedInterest(last, balances.interest(from = calendar.before(last), until = last - 1))
                .takeIf { it.amount.signum() > 0 && !isEntered }
        )
    }

    private class Balances(private val account: Wallet, changes: List<CardChange>) {
        private val added = LocalDays.number(account.createdAt)
        private val byDay = changes.groupBy({ it.day }, { it.amount }).toSortedMap()

        fun interest(from: Long, until: Long): BigDecimal {
            val first = maxOf(from, added)
            var balance = account.openingBalance + byDay.headMap(first).values.flatten().sum()
            var sum = BigDecimal.ZERO
            for (day in first..until) {
                balance += byDay[day].orEmpty().sum()
                sum += balance.max(BigDecimal.ZERO)
            }
            return (sum * (account.interestRate ?: BigDecimal.ZERO)).divide(DIVISOR, account.currencyDecimals, RoundingMode.HALF_UP)
        }

        private fun List<BigDecimal>.sum(): BigDecimal = fold(BigDecimal.ZERO, BigDecimal::add)
    }
}
