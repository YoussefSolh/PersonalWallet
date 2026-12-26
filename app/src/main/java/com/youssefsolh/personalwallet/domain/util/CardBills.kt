package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.Wallet
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

/**
 * When the bills of a credit card are made and when they have to be paid. Days are numbers, see [LocalDays].
 * A day that a month does not have is its last one, so the 31st is the end of every month.
 */
class CardCalendar(private val statementDay: Int, private val dueDay: Int?) {

    /** The day on which the bill is made that something bought on [day] is on. What is bought on that very day still is. */
    fun closingOf(day: Long): Long {
        val inThisMonth = dayIn(day, monthsLater = 0, dayOfMonth = statementDay)
        return if (day <= inThisMonth) inThisMonth else dayIn(day, monthsLater = 1, dayOfMonth = statementDay)
    }

    /** The bill before the one of [closing]. */
    fun closingBefore(closing: Long): Long = dayIn(closing, monthsLater = -1, dayOfMonth = statementDay)

    /**
     * When the bill of [closing] has to be paid. A due day that comes after the statement day is in the same
     * month, any other one in the next. Null when the user has not said it.
     */
    fun dueOf(closing: Long): Long? = dueDay?.let { dayIn(closing, monthsLater = if (it > statementDay) 0 else 1, dayOfMonth = it) }

    private fun dayIn(day: Long, monthsLater: Int, dayOfMonth: Int): Long {
        val first = Calendar.getInstance(utc).apply {
            timeInMillis = day * LocalDays.DAY_MILLIS
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthsLater)
        }
        val inMonth = minOf(dayOfMonth, first.getActualMaximum(Calendar.DAY_OF_MONTH))
        return first.timeInMillis.floorDiv(LocalDays.DAY_MILLIS) + inMonth - 1
    }

    private companion object {
        val utc: TimeZone = TimeZone.getTimeZone("UTC")
    }
}

/** What one transaction did to the balance of a card: below zero when something was bought, above when something was paid. */
data class CardChange(val day: Long, val amount: BigDecimal)

/** One bill of a credit card. The amounts are in the currency of the card. */
data class CardBill(
    /** The days whose purchases are on it. */
    val firstDay: Long,
    val closingDay: Long,
    /** Null when the user has not said on which day bills have to be paid. */
    val dueDay: Long?,
    /** What was bought. */
    val spent: BigDecimal,
    /** How much of it is not paid yet. */
    val open: BigDecimal
) {
    val isPaid: Boolean get() = open.signum() == 0

    /** Until the end of its last day something can still be added. */
    fun isMade(today: Long): Boolean = closingDay < today

    fun isOverdue(today: Long): Boolean = !isPaid && dueDay != null && dueDay < today
}

/** How a credit card stands. */
data class CardStanding(
    /** What is owed, or zero. */
    val owed: BigDecimal,
    /** What was paid or refunded beyond that. The bank owes it to the user, and the next purchases use it up. */
    val credit: BigDecimal,
    /**
     * The oldest first: the last one that was made, the one that is running, and any other that is not paid.
     * Empty without a statement day. What is open in them adds up to [owed].
     */
    val bills: List<CardBill>,
    val today: Long
) {
    val running: CardBill? get() = bills.firstOrNull { !it.isMade(today) }

    /** The last bill that was made, paid or not. */
    val last: CardBill? get() = bills.lastOrNull { it.isMade(today) }

    /** Bills before the last one that are still open. */
    val older: List<CardBill> get() = bills.filter { it.isMade(today) }.dropLast(1)

    /** What the bills that were made still ask for. */
    val due: BigDecimal get() = bills.filter { it.isMade(today) }.fold(BigDecimal.ZERO) { sum, bill -> sum + bill.open }

    /** What one would pay now: the bills that were made, and when there are none, everything. */
    val toPay: BigDecimal get() = due.takeIf { it.signum() > 0 } ?: owed
}

/**
 * Works out the bills of a card from what was bought with it and paid back.
 *
 * - Nothing about bills is stored. When the user corrects the statement day, all of them are cut anew, and what
 *   is owed stays the same.
 * - Whatever comes in counts against the oldest bill that is open: a payment, a refund, a correction. What is more
 *   than all of them is a credit for later purchases.
 * - What the card started with is a purchase of the day it was added, but for the part that the user has said to be
 *   on the bill made before.
 * - What is written down for a later day belongs to the bill of that day.
 */
object CardBills {

    fun of(card: Wallet, changes: List<CardChange>, today: Long): CardStanding {
        val all = changes + startOf(card, today)
        val balance = all.sum()
        return CardStanding(
            owed = balance.negate().max(BigDecimal.ZERO),
            credit = balance.max(BigDecimal.ZERO),
            bills = calendarOf(card)?.let { bills(it, all, today) }.orEmpty(),
            today = today
        )
    }

    /** Null as long as nobody has said when the bills are made. */
    fun calendarOf(card: Wallet): CardCalendar? = card.statementDay?.let { CardCalendar(it, card.dueDay) }

    /** What the transactions of the card with this id did to it. */
    fun changesOf(cardId: String, transactions: List<TransactionAmount>): List<CardChange> = transactions.mapNotNull { transaction ->
        listOf(transaction).changesByWallet()[cardId]?.let { CardChange(LocalDays.number(transaction.timestamp), it) }
    }

    /**
     * What the card began with. That is never still to come, also when the clock was wrong on the day it was added.
     * The part that the user has seen on a bill is on the last one made by then. A bill of that very day counts as made.
     */
    private fun startOf(card: Wallet, today: Long): List<CardChange> {
        val day = minOf(LocalDays.number(card.createdAt), today)
        val calendar = calendarOf(card)
        val owed = card.openingBalance.negate()
        if (calendar == null || card.openingOnBill == null || owed.signum() <= 0) return listOf(CardChange(day, card.openingBalance))
        val onBill = card.openingOnBill.min(owed).max(BigDecimal.ZERO)
        val billed = lastMadeBy(day, calendar)
        // The rest is on the bill after that one, also when that one is made today
        return listOf(CardChange(billed, onBill.negate()), CardChange(maxOf(day, billed + 1), onBill - owed))
    }

    /** When the bill was made that somebody has in front of them on [day]. */
    fun lastMadeBy(day: Long, calendar: CardCalendar): Long =
        calendar.closingOf(day).let { if (it == day) it else calendar.closingBefore(it) }

    private fun bills(calendar: CardCalendar, changes: List<CardChange>, today: Long): List<CardBill> {
        val (purchases, payments) = changes.filter { it.amount.signum() != 0 }.partition { it.amount.signum() < 0 }
        val spent = purchases.groupBy({ calendar.closingOf(it.day) }, { it.amount.negate() })
            .mapValues { (_, amounts) -> amounts.fold(BigDecimal.ZERO, BigDecimal::add) }

        val running = calendar.closingOf(today)
        val last = calendar.closingBefore(running).takeIf { closing -> changes.any { it.amount.signum() != 0 && it.day <= closing } }
        var paid = payments.sum()
        return (spent.keys + running + listOfNotNull(last)).sorted().mapNotNull { closing ->
            val amount = spent[closing] ?: BigDecimal.ZERO
            val covered = amount.min(paid)
            paid -= covered
            CardBill(
                firstDay = calendar.closingBefore(closing) + 1,
                closingDay = closing,
                dueDay = calendar.dueOf(closing),
                spent = amount,
                open = amount - covered
            ).takeIf { closing == running || closing == last || !it.isPaid }
        }
    }

    private fun List<CardChange>.sum(): BigDecimal = fold(BigDecimal.ZERO) { sum, change -> sum + change.amount }
}
