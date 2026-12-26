package com.youssefsolh.personalwallet.domain.receipt

import java.math.BigDecimal

/** The amount that was paid, and whether other numbers on the receipt add up to it. */
internal class FoundTotal(val value: BigDecimal, val isProven: Boolean)

/**
 * Finds what was paid in the end. An empty field is better than a wrong amount: as soon as two numbers could be it, or
 * something on the receipt does not go with it, there is none. A number is proven when others add up to it. That it
 * is there twice proves nothing, because then it may have been misread twice.
 */
internal class TotalFinder(private val lines: List<ReceiptLine>, private val currency: String) {

    fun find(): FoundTotal? {
        val named = namedAmounts()
        val totals = named.filter { (kind, amounts) -> (kind == LineKind.DUE || kind == LineKind.TOTAL) && amounts.isNotEmpty() }
        // "Total 3 articles 42.17" is fine, "Total 42.17 7.03" is not
        if (totals.any { (_, amounts) -> amounts.map { it.value }.distinct().size > 1 }) return null
        val due = totals.filter { it.kind == LineKind.DUE }.ifEmpty { totals }.map { it.amounts.last() }
        val total = due.map { it.value }.distinct().singleOrNull()?.takeIf { it.signum() > 0 } ?: return null
        if (isInAnotherCurrency()) return null

        fun all(kind: LineKind) = named.filter { it.kind == kind }.mapNotNull { it.amounts.lastOrNull()?.value?.abs() }
        val first = named.indexOfFirst { (kind, amounts) -> (kind == LineKind.DUE || kind == LineKind.TOTAL) && amounts.lastOrNull()?.value == total }
        val receipt = Parts(
            total = total,
            later = named.drop(first + 1).filter { it.kind == null }.mapNotNull { it.amounts.lastOrNull()?.value },
            things = named.take(first).filter { it.kind == null }.mapNotNull { it.amounts.lastOrNull()?.value },
            subtotals = all(LineKind.SUBTOTAL),
            taxes = all(LineKind.TAX),
            tips = all(LineKind.TIP),
            discounts = all(LineKind.DISCOUNT),
            cash = all(LineKind.CASH),
            change = all(LineKind.CHANGE)
        )
        if (receipt.contradicts()) return null
        val isProven = receipt.addsUp()
        val isUnclear = due.any { it.isUnclear } || totals.any { it.amounts.last().value.compareTo(total) != 0 }
        return FoundTotal(total, isProven).takeIf { isProven || !isUnclear }
    }

    private data class Named(val kind: LineKind?, val amounts: List<LineAmount>)

    /**
     * The lines with their amounts. An amount alone on a line belongs to the name before it, but not where names
     * and amounts stand in two blocks, as some apps copy a receipt: there nobody can tell which goes with which.
     */
    private fun namedAmounts(): List<Named> {
        val taken = mutableSetOf<Int>()
        return lines.mapIndexedNotNull { place, line ->
            val next = lines.getOrNull(place + 1)
            val isAlone = lines.getOrNull(place - 1)?.isOnlyName != true && lines.getOrNull(place + 2)?.isOnlyAmount != true
            when {
                place in taken -> null
                line.isOnlyName && next?.isOnlyAmount == true && isAlone -> {
                    taken += place + 1
                    Named(line.kind, next.amounts)
                }
                else -> Named(line.kind, line.amounts)
            }
        }
    }

    /** Signs such as "$" mean several, so only one that can't be the currency of the wallet counts. */
    private fun isInAnotherCurrency(): Boolean {
        val said = lines.filter { it.amounts.isNotEmpty() }.flatMap { it.currencies }
        return said.isNotEmpty() && said.any { currency !in it }
    }

    private class Parts(
        val total: BigDecimal,
        /** What comes after the total and has no name that is known. */
        val later: List<BigDecimal>,
        val things: List<BigDecimal>,
        val subtotals: List<BigDecimal>,
        val taxes: List<BigDecimal>,
        val tips: List<BigDecimal>,
        val discounts: List<BigDecimal>,
        val cash: List<BigDecimal>,
        val change: List<BigDecimal>
    ) {
        private val tax = taxes.sum()
        private val tip = tips.sum()
        private val discount = discounts.sum()

        fun contradicts(): Boolean {
            val isLess = discounts.isEmpty() && (things + subtotals).any { it > total }
            val isPaidWrong = when {
                cash.isEmpty() -> false
                change.isEmpty() -> cash.max() < total && tips.isEmpty()
                else -> cash.none { given -> change.any { back -> given.isSame(total + back) } }
            }
            // A sign in front of the number may have been read as a digit
            val isFarMore = things.size > 1 && total > things.sum() * TIMES_MORE
            // Then the real total may be the one whose name could not be read
            val isMoreLater = later.any { it > total && !isChanged(it) }
            return isLess || isMoreLater || taxes.any { it >= total } || isPaidWrong || isFarMore
        }

        fun addsUp(): Boolean {
            val added = listOf(BigDecimal.ZERO, tax, tip, tax + tip)
            val bySubtotal = subtotals.any { subtotal ->
                added.any { (it.signum() > 0 || discount.signum() > 0) && total.isSame(subtotal + it - discount) || it.signum() > 0 && total.isSame(subtotal + it) }
            }
            val byThings = things.size > 1 && added.any { total.isSame(things.sum() + it - discount) || total.isSame(things.sum() + it) }
            return isPaid || bySubtotal || byThings
        }

        /** Nothing given back proves nothing: then the same number is only there twice. */
        private val isPaid: Boolean
            get() = (cash + later).any(::isChanged)

        /** Whether [given] is the cash that the change on the receipt goes with, also when its name could not be read. */
        private fun isChanged(given: BigDecimal): Boolean = change.any { back -> back.signum() > 0 && given.isSame(total + back) }

        private fun BigDecimal.isSame(other: BigDecimal) = compareTo(other) == 0
    }

    private companion object {
        val TIMES_MORE = BigDecimal(5)

        fun List<BigDecimal>.sum(): BigDecimal = fold(BigDecimal.ZERO, BigDecimal::add)
    }
}
