package com.youssefsolh.personalwallet.domain.worth

import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isGoal
import java.math.BigDecimal

/*
 * How each part of the app becomes a Holding. What counts:
 *
 * - Every wallet that counts towards the total of Home, savings goals and cards included, with its balance there.
 *   One that the user leaves out of the total stays out here, and the page names it.
 * - Things, with the last value the user has entered.
 * - What is lent and borrowed between people, as far as it is not paid back.
 * - What the user has in savings groups: paid in and not got back, or got early and still to be paid in.
 * - What is left of loans. Interest that is still to come is not owed yet.
 */

private val ZERO = BigDecimal.ZERO

fun walletHoldings(wallets: List<Wallet>, transactions: List<TransactionAmount>): List<Holding> {
    val counted = wallets.filter { it.isInTotal }
    val changes = counted.associate { it.id to mutableListOf<WorthChange>() }
    for (transaction in transactions) {
        val day = LocalDays.number(transaction.timestamp)
        listOf(transaction).changesByWallet().forEach { (walletId, amount) -> changes[walletId]?.add(WorthChange(day, amount)) }
    }
    return counted.map { wallet ->
        val own = changes.getValue(wallet.id)
        // What it began with was there before the first thing that is written down
        val first = minOf(LocalDays.number(wallet.createdAt), own.minOfOrNull { it.day } ?: Long.MAX_VALUE)
        Holding(
            id = wallet.id,
            name = wallet.name,
            kind = when {
                wallet.isGoal -> WorthKind.GOAL
                wallet.isCard -> WorthKind.CARD
                else -> WorthKind.WALLET
            },
            currency = wallet.currency,
            amount = wallet.balance,
            changes = own + WorthChange(first, wallet.openingBalance)
        )
    }
}

fun BelongingWithValues.toHolding(today: Long): Holding {
    val last = valueOn(today)
    var before = ZERO
    return Holding(
        id = belonging.id,
        name = belonging.name,
        kind = WorthKind.BELONGING,
        currency = belonging.currency,
        amount = last?.value ?: ZERO,
        changes = values.map { value -> WorthChange(value.day, value.value - before).also { before = value.value } },
        valuedOn = last?.day,
        isOld = last != null && last.isOld(belonging.kind, today)
    )
}

/** The price of gold and of shares moves faster than that of a house. */
private fun BelongingValue.isOld(kind: BelongingKind, today: Long): Boolean =
    value.signum() != 0 && today - day > if (kind == BelongingKind.GOLD || kind == BelongingKind.INVESTMENT) 92 else 366

fun PersonDebtWithPayments.toHolding(): Holding {
    val isLent = debt.direction == DebtDirection.LENT
    fun BigDecimal.signed() = if (isLent) this else negate()
    val first = LocalDays.number(debt.date)
    return Holding(
        id = debt.id,
        name = debt.person,
        kind = if (isLent) WorthKind.LENT else WorthKind.BORROWED,
        currency = debt.currency,
        amount = remaining.max(ZERO).signed(),
        changes = listOf(WorthChange(first, debt.amount.signed())) +
            payments.map { WorthChange(maxOf(LocalDays.number(it.date), first), it.amount.negate().signed()) }
    )
}

fun CircleBook.toHolding(): Holding {
    val own = mine.mapTo(HashSet()) { it.id }
    val changes = payments.filter { it.memberId in own }
        .map { WorthChange(it.day, if (it.direction == CirclePaymentDirection.PAID_IN) it.amount else it.amount.negate()) }
    // From the day on which the user has given up what was open, it is worth nothing
    val settled = circle.settledDay?.let { WorthChange(it, givenUp.negate()) }
    return Holding(circle.id, circle.name, WorthKind.CIRCLE, circle.currency, amount = worth, changes = changes + listOfNotNull(settled))
}

fun LoanWithPayments.toHolding() = Holding(
    id = loan.id,
    name = loan.name,
    kind = WorthKind.LOAN,
    currency = loan.currency,
    amount = owed.max(ZERO).negate(),
    changes = listOf(WorthChange(loan.startedOn, loan.owedAtStart.negate())) + payments.map { WorthChange(maxOf(it.day, loan.startedOn), it.paidOff) }
)
