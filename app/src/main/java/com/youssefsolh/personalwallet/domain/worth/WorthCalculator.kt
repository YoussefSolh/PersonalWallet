package com.youssefsolh.personalwallet.domain.worth

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

/** Where something belongs on the page about everything the user has. */
enum class WorthKind { WALLET, GOAL, BELONGING, LENT, CIRCLE, CARD, LOAN, BORROWED }

/** What something gained or lost on a day. */
data class WorthChange(val day: Long, val amount: BigDecimal)

/** One thing that the user has or owes, with everything that is known about how it became so. */
data class Holding(
    val id: String,
    val name: String,
    val kind: WorthKind,
    val currency: String,
    /** What it is worth now. Below zero when it is owed. */
    val amount: BigDecimal,
    /** From its first day on, which begins with what it was worth then. */
    val changes: List<WorthChange>,
    /** The day a value is from that the user has entered. */
    val valuedOn: Long? = null,
    /** That day is so long ago that the value may be wrong by now. */
    val isOld: Boolean = false
)

/** A [Holding] with what it counts for. */
data class WorthLine(
    val holding: Holding,
    /** In the default currency. Null without an exchange rate: then nobody knows, and it is in no sum. */
    val inDefault: BigDecimal?
)

data class WorthPoint(val day: Long, val amount: BigDecimal)

/** Everything the user has, less everything that is owed. All sums are in the default currency at today's rates. */
data class Worth(
    val unit: MoneyUnit,
    /** What the user has, and what is owed, both the largest first. What is worth nothing is in neither. */
    val own: List<WorthLine>,
    val owe: List<WorthLine>,
    val ownSum: BigDecimal,
    /** Above zero when something is owed. */
    val oweSum: BigDecimal,
    /** The codes of currencies nobody knows the worth of. */
    val withoutRate: List<String>,
    /** The ends of the months since anything is known, and today. Empty until there are two. */
    val line: List<WorthPoint>
) {
    val total: BigDecimal get() = ownSum - oweSum
}

/**
 * Adds up everything the user has and owes. Each thing is there once, so nothing can count twice: a savings goal is a wallet,
 * a card that is owed on is one below zero, and a loan is only what is left of it, while its money is wherever it went.
 *
 * What stands in the way of an exact line is the past itself: it begins for each thing on the day the app got to know it,
 * and it is converted at today's rates, so that it shows what the user did and not what currencies did.
 */
object WorthCalculator {
    /** Ten years of months. */
    private const val MOST_POINTS = 120
    private val ZERO = BigDecimal.ZERO

    fun of(holdings: List<Holding>, currencies: List<Currency>, today: Long): Worth {
        val byCode = currencies.associateBy { it.code }
        val default = currencies.firstOrNull { it.isDefault }
        fun convert(amount: BigDecimal, currency: String): BigDecimal? = default?.let { byCode[currency]?.convert(amount, it) }

        val lines = holdings.filter { it.amount.signum() != 0 }.map { WorthLine(it, convert(it.amount, it.currency)) }
        val (own, owe) = lines.partition { it.holding.amount.signum() > 0 }
        val ownSum = own.sum()
        val oweSum = owe.sum().negate()
        return Worth(
            unit = default?.unit ?: MoneyUnit(symbol = ""),
            own = own.largestFirst(),
            owe = owe.largestFirst(),
            ownSum = ownSum,
            oweSum = oweSum,
            withoutRate = lines.filter { it.inDefault == null }.map { it.holding.currency }.distinct().sorted(),
            line = line(holdings.filter { convert(BigDecimal.ONE, it.currency) != null }, today, ownSum - oweSum, ::convert)
        )
    }

    private fun List<WorthLine>.sum(): BigDecimal = fold(ZERO) { sum, line -> sum + (line.inDefault ?: ZERO) }

    /** What can't be compared comes last. */
    private fun List<WorthLine>.largestFirst() = sortedByDescending { it.inDefault?.abs() ?: BigDecimal.ONE.negate() }

    private fun line(holdings: List<Holding>, today: Long, now: BigDecimal, convert: (BigDecimal, String) -> BigDecimal?): List<WorthPoint> {
        val first = holdings.mapNotNull { holding -> holding.changes.minOfOrNull { it.day } }.minOrNull() ?: return emptyList()
        val ends = monthEndsBefore(today).takeWhile { it >= first }.take(MOST_POINTS).toList().reversed()
        if (ends.isEmpty()) return emptyList()
        val sums = Array(ends.size) { ZERO }
        for (holding in holdings) {
            val changes = holding.changes.sortedBy { it.day }
            var amount = ZERO
            var next = 0
            ends.forEachIndexed { index, day ->
                while (next < changes.size && changes[next].day <= day) amount += changes[next++].amount
                sums[index] += convert(amount, holding.currency) ?: ZERO
            }
        }
        // The last point is the number on the page, whatever is written down for a later day
        return ends.mapIndexed { index, day -> WorthPoint(day, sums[index]) } + WorthPoint(today, now)
    }

    /** The last days of the months before the one of [today], the latest first. */
    private fun monthEndsBefore(today: Long): Sequence<Long> {
        val month = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = today * LocalDays.DAY_MILLIS
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return generateSequence {
            (month.timeInMillis.floorDiv(LocalDays.DAY_MILLIS) - 1).also { month.add(Calendar.MONTH, -1) }
        }
    }
}
