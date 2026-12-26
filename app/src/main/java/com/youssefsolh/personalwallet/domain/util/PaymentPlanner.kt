package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PAYMENT_ORDER
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import java.math.BigDecimal

/** What one debt gets of a payment. */
data class PaymentPart(
    val debtId: String,
    val amount: BigDecimal,
    /** Set off against what is owed the other way round. Nobody hands over money for it, so no wallet changes. */
    val isSetOff: Boolean = false
)

/** A debt, and how much of it a payment would pay back. */
data class PaidDebt(val item: PersonDebtWithPayments, val paid: BigDecimal) {
    val left: BigDecimal get() = item.remaining - paid
    val isSettled: Boolean get() = left.signum() == 0
}

/** What a payment would do. Nothing is recorded yet: the user sees it first. */
data class PaymentPlan(
    val currency: String,
    /** Whose debt it is for. With [DebtDirection.LENT] the person pays the user. */
    val direction: DebtDirection,
    /** The money that changes hands. It is zero when both owe each other the same. */
    val amount: BigDecimal,
    /** What is recorded. A debt can be in it twice, with a part that is set off and one that is paid. */
    val parts: List<PaymentPart>,
    /** All debts the payment could go to, in the order it goes to them, also those it does not reach. */
    val debts: List<PaidDebt>
) {
    /** What is open of [debts] afterwards. */
    val left: BigDecimal get() = debts.fold(BigDecimal.ZERO) { sum, debt -> sum + debt.left }
}

/**
 * Spreads a payment over the debts with one person. It goes to what is due first and settles that
 * before the next debt gets anything, see [PAYMENT_ORDER].
 *
 * Currencies are never mixed, and money that one side pays never counts for the other side by
 * itself. Only [settlement] sets the two off against each other, because the user asked for it.
 */
object PaymentPlanner {

    /** Whoever has a debt in this [direction] pays back [amount]. Fails when that is more than what is open. */
    fun payment(
        debts: List<PersonDebtWithPayments>,
        currency: String,
        direction: DebtDirection,
        amount: BigDecimal
    ): PaymentPlan {
        require(amount.signum() > 0) { "A payment needs an amount" }
        val open = debts.openIn(currency, direction)
        if (amount > open.sum()) {
            throw DomainException(DomainError.PAYMENT_TOO_LARGE, "More than what is open")
        }
        val parts = open.payBack(setOff = BigDecimal.ZERO, money = amount)
        return PaymentPlan(currency, direction, amount, parts, open.paidBy(parts))
    }

    /** Settles everything in this [currency]: what both owe each other is set off, and only the difference is paid. */
    fun settlement(debts: List<PersonDebtWithPayments>, currency: String): PaymentPlan {
        val lent = debts.openIn(currency, DebtDirection.LENT)
        val borrowed = debts.openIn(currency, DebtDirection.BORROWED)
        val setOff = lent.sum().min(borrowed.sum())
        val difference = lent.sum() - borrowed.sum()
        val parts = lent.payBack(setOff, money = lent.sum() - setOff) + borrowed.payBack(setOff, money = borrowed.sum() - setOff)
        return PaymentPlan(
            currency = currency,
            direction = if (difference.signum() < 0) DebtDirection.BORROWED else DebtDirection.LENT,
            amount = difference.abs(),
            parts = parts,
            debts = (lent + borrowed).sortedWith(PAYMENT_ORDER).paidBy(parts)
        )
    }

    private fun List<PersonDebtWithPayments>.openIn(currency: String, direction: DebtDirection) =
        filter { !it.isSettled && it.debt.currency == currency && it.debt.direction == direction }.sortedWith(PAYMENT_ORDER)

    private fun List<PersonDebtWithPayments>.sum(): BigDecimal =
        fold(BigDecimal.ZERO) { sum, item -> sum + item.remaining }

    /** First what is set off, then the money: both begin with what is due first. */
    private fun List<PersonDebtWithPayments>.payBack(setOff: BigDecimal, money: BigDecimal): List<PaymentPart> {
        var setOffLeft = setOff
        var moneyLeft = money
        return flatMap { item ->
            val first = item.remaining.min(setOffLeft)
            val second = (item.remaining - first).min(moneyLeft)
            setOffLeft -= first
            moneyLeft -= second
            listOf(
                PaymentPart(item.debt.id, first, isSetOff = true),
                PaymentPart(item.debt.id, second)
            ).filter { it.amount.signum() > 0 }
        }
    }

    private fun List<PersonDebtWithPayments>.paidBy(parts: List<PaymentPart>): List<PaidDebt> {
        val byDebt = parts.groupBy { it.debtId }
        return map { item ->
            PaidDebt(item, byDebt[item.debt.id].orEmpty().fold(BigDecimal.ZERO) { sum, part -> sum + part.amount })
        }
    }
}

/** As much of a debt that somebody owes the user as of one that the user owes them. */
data class SetOffPair(val lentId: String, val borrowedId: String, val amount: BigDecimal)

/**
 * What is set off, with the two debts that each amount belongs to. Both sides come to the same, so nothing is left over. In
 * the order of the parts, so that what is due first is set off first.
 */
inline fun List<PaymentPart>.inPairs(isLent: (debtId: String) -> Boolean): List<SetOffPair> {
    val (lent, borrowed) = partition { isLent(it.debtId) }
    require(lent.fold(BigDecimal.ZERO) { sum, it -> sum + it.amount }.compareTo(borrowed.fold(BigDecimal.ZERO) { sum, it -> sum + it.amount }) == 0) {
        "Only as much can be set off as is owed in both directions"
    }
    val pairs = mutableListOf<SetOffPair>()
    var (first, second) = 0 to 0
    var (leftOfFirst, leftOfSecond) = lent.firstOrNull()?.amount to borrowed.firstOrNull()?.amount
    while (leftOfFirst != null && leftOfSecond != null) {
        val amount = leftOfFirst.min(leftOfSecond)
        pairs += SetOffPair(lent[first].debtId, borrowed[second].debtId, amount)
        leftOfFirst -= amount
        leftOfSecond -= amount
        if (leftOfFirst.signum() == 0) leftOfFirst = lent.getOrNull(++first)?.amount
        if (leftOfSecond.signum() == 0) leftOfSecond = borrowed.getOrNull(++second)?.amount
    }
    return pairs
}
