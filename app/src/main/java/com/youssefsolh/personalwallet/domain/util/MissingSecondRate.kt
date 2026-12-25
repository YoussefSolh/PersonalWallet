package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import java.math.BigDecimal
import java.math.MathContext

/**
 * A currency is counted with its online rate, while the default currency is worth less than that in truth: other
 * currencies use a second rate for it. The two do not go together, and totals are wrong without anybody noticing.
 */
data class MissingSecondRate(
    /** The second rate that goes with those of the others. Null when the rates that are stored do not tell. */
    val suggestion: BigDecimal?
)

private val PRECISE = MathContext(15)

/** As many digits as an online rate has. */
private val SUGGESTED = MathContext(10)

/** By how much two second rates may differ from each other and still be one, divided and multiplied again. */
private val ALIKE = BigDecimal("1E-12")

/** Banks take some percent for themselves. A second rate of the default currency is further away than that. */
private val CLEARLY_LESS = BigDecimal("0.9")

/** What somebody types has no more digits. */
private const val TYPED_DIGITS = 10

/**
 * Whether [currency], which can be new, lacks a second rate next to these currencies. Null when nothing is wrong. A rate
 * that the user has typed is taken at its word.
 *
 * Nowhere is it stored that a second rate is about the default currency and not about the other one, for the default
 * currency has no rate itself. It shows in the numbers: at the second rate, one unit of the default currency is worth
 * less of the other currencies. With a second rate of the other currency it would be worth more.
 */
fun List<Currency>.missingSecondRate(currency: Currency): MissingSecondRate? {
    if (currency.isDefault || !currency.hasRate || currency.isManualRate || currency.hasSecondRate && currency.usesSecondRate) return null
    val others = filter { !it.isDefault && it.code != currency.code && it.hasSecondRate && it.usesSecondRate && it.firstRate.signum() > 0 }
    val lower = others.filter { it.secondShare < BigDecimal.ONE }
    val telling = lower.filter { one ->
        one.isSecondRateTurnedAround || one.secondShare <= CLEARLY_LESS ||
            lower.any { it !== one && (it.secondShare - one.secondShare).abs() <= ALIKE }
    }
    if (telling.isEmpty()) return null

    val turnedAround = telling.filter { it.isSecondRateTurnedAround }.ifEmpty { telling }
    // Only rates of one day can be compared with each other
    val day = currency.onlineSince?.let { LocalDays.number(it) }
    val shares = turnedAround.map { other -> other.secondShare.takeIf { day != null && other.onlineSince?.let(LocalDays::number) == day } }
    val share = shares.first()?.takeIf { first -> shares.all { it != null && (it - first).abs() <= ALIKE } }
    return MissingSecondRate(share?.let { (currency.firstRate * it).round(SUGGESTED).stripTrailingZeros() }?.takeIf { it.signum() > 0 && it.isStorable() })
}

private val Currency.secondShare: BigDecimal get() = rateInUse.divide(firstRate, PRECISE)

/** It was typed for the default currency, seen from this one, and turned around when the default changed. */
private val Currency.isSecondRateTurnedAround: Boolean
    get() = rateInUse.stripTrailingZeros().precision() > TYPED_DIGITS &&
        BigDecimal.ONE.divide(rateInUse, PRECISE).stripTrailingZeros().precision() <= TYPED_DIGITS
