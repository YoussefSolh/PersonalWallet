package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.PersonWithDebts
import java.math.BigDecimal

/**
 * The debts between the user and one person, the way the user sends them to that person. It holds
 * only what the two have to do with each other: no wallet, no category and nobody else.
 */
data class Statement(
    val person: String,
    /** The moment it is about. */
    val date: Long,
    /** What is open in each currency. Empty when everything is paid back. Amounts are never converted here. */
    val open: List<OpenBalance>,
    /** What the user lent to the person, and what the user borrowed from them. */
    val lent: StatementPart,
    val borrowed: StatementPart
)

/** The debts in one direction. A long list begins with a summary of what does not fit any more. */
data class StatementPart(
    val earlierSettled: Int = 0,
    val earlierOpen: List<EarlierDebts> = emptyList(),
    /** The oldest first. */
    val debts: List<StatementDebt> = emptyList()
) {
    val isEmpty: Boolean get() = debts.isEmpty() && earlierOpen.isEmpty() && earlierSettled == 0
}

/** Several debts in one currency that are only counted, and what is open of them. */
data class EarlierDebts(val count: Int, val currency: String, val open: BigDecimal)

data class StatementDebt(
    val date: Long,
    /** In one short line, or empty. */
    val description: String,
    val amount: BigDecimal,
    val currency: String,
    /** Null as well when it is paid back. */
    val dueDate: Long?,
    /** How many payments there were before [payments], and what they add up to. */
    val earlierPayments: Int,
    val earlierPaid: BigDecimal,
    /** The oldest first. */
    val payments: List<StatementPayment>,
    /** Zero when it is paid back. */
    val open: BigDecimal
) {
    val isSettled: Boolean get() = open.signum() == 0
}

data class StatementPayment(val date: Long, val amount: BigDecimal)

/** Decides what is in a [Statement]. Somebody reads it in a messenger, so there is an end to its length. */
object StatementMaker {

    /** So many lines about debts are still a message and not a file. */
    const val MAX_LINES = 30
    const val MAX_PAYMENTS = 3
    const val MAX_DESCRIPTION = 40
    const val MAX_NAME = 60

    /**
     * [withSettled] adds what has been paid back already. Without [withDescriptions] nothing is in it
     * that the user has written about a debt.
     */
    fun make(person: PersonWithDebts, now: Long, withSettled: Boolean, withDescriptions: Boolean = true): Statement {
        val open = person.open.newestFirst()
        val settled = if (withSettled) person.settled.newestFirst() else emptyList()
        // What is open matters more. Of each kind the newest ones are shown, and the others summed up
        var room = MAX_LINES
        val shown = (open + settled).takeWhile { debt ->
            room -= debt.lines
            room >= 0
        }
        val others = (open + settled).drop(shown.size)

        fun part(direction: DebtDirection): StatementPart {
            val (settledBefore, openBefore) = others.filter { it.debt.direction == direction }.partition { it.isSettled }
            return StatementPart(
                earlierSettled = settledBefore.size,
                earlierOpen = openBefore.groupBy { it.debt.currency }.map { (currency, debts) ->
                    EarlierDebts(debts.size, currency, debts.fold(BigDecimal.ZERO) { sum, item -> sum + item.remaining })
                },
                debts = shown.filter { it.debt.direction == direction }.asReversed().sortedBy { it.debt.date }
                    .map { line(it, withDescriptions) }
            )
        }
        return Statement(
            person = person.name.shortenedTo(MAX_NAME),
            date = now,
            open = person.open.openBalances(),
            lent = part(DebtDirection.LENT),
            borrowed = part(DebtDirection.BORROWED)
        )
    }

    private fun line(item: PersonDebtWithPayments, withDescriptions: Boolean): StatementDebt {
        val payments = item.payments.sortedWith(compareBy({ it.date }, { it.createdAt }))
        val earlier = payments.dropLast(MAX_PAYMENTS)
        return StatementDebt(
            date = item.debt.date,
            description = if (withDescriptions) tidyName(item.debt.description).shortenedTo(MAX_DESCRIPTION) else "",
            amount = item.debt.amount,
            currency = item.debt.currency,
            dueDate = item.debt.dueDate.takeUnless { item.isSettled },
            earlierPayments = earlier.size,
            earlierPaid = earlier.fold(BigDecimal.ZERO) { sum, payment -> sum + payment.amount },
            payments = payments.takeLast(MAX_PAYMENTS).map { StatementPayment(it.date, it.amount) },
            open = item.remaining.max(BigDecimal.ZERO)
        )
    }

    /** One for the debt, one for its due date, one for each payment, and with payments one for what is left. */
    private val PersonDebtWithPayments.lines: Int
        get() {
            val due = if (debt.dueDate == null || isSettled) 0 else 1
            return 1 + due + if (payments.isEmpty()) 0 else payments.size.coerceAtMost(MAX_PAYMENTS + 1) + 1
        }

    private fun List<PersonDebtWithPayments>.newestFirst() =
        sortedWith(compareByDescending<PersonDebtWithPayments> { it.debt.date }.thenByDescending { it.debt.createdAt })
}

/** The whole text, or as much of it as fits into [length] characters, with "…" at the end. */
private fun String.shortenedTo(length: Int): String =
    if (this.length <= length) this else cutTo(length - 1).trimEnd() + "…"
