package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import java.math.BigDecimal

/** Two rates that differ by less than this share are the same one, divided and multiplied again. */
private val SAME_RATE = BigDecimal("1E-15")

/**
 * The rates of this currency, counted from another default currency than so far. [there] and [here] are one
 * currency as it is seen from the old default and from the new one; when it is the new default itself, [here]
 * says so.
 *
 * Whatever is converted afterwards gives what it gave before. If the rate in use of [there] is its second one, that
 * takes a second rate for this currency as well: its first one goes with the first one of [there], which is what
 * online rates are compared with. A second rate that was not in use gives way then, there is room for one only.
 *
 * Only the numbers are changed, and whether the second one is in use. They can be too large to store.
 */
fun Currency.countedFrom(there: Currency, here: Currency): Currency {
    fun BigDecimal.moved(from: BigDecimal, to: BigDecimal): BigDecimal =
        multiply(to).divide(from, Currency.RATE_PRECISION).stripTrailingZeros()

    val inUse = rateInUse.moved(there.rateInUse, here.rateInUse)
    val first = if (there.firstRate.signum() > 0 && here.firstRate.signum() > 0) {
        firstRate.moved(there.firstRate, here.firstRate)
    } else {
        inUse
    }
    val spare = when {
        // The two rates between the old and the new default are the same two, seen from the other side
        isDefault && here.isDefault -> there.secondRate?.takeIf { it.signum() > 0 }?.let { BigDecimal.ONE.moved(it, BigDecimal.ONE) }
        else -> secondRate?.takeIf { it.signum() > 0 }?.moved(there.rateInUse, here.rateInUse)
    }
    return when {
        !inUse.isSameRateAs(first) -> copy(exchangeRateToDefault = first, secondRate = inUse, usesSecondRate = true)
        spare == null || spare.isSameRateAs(first) -> copy(exchangeRateToDefault = first, secondRate = null, usesSecondRate = false)
        else -> copy(exchangeRateToDefault = first, secondRate = spare, usesSecondRate = false)
    }
}

private fun BigDecimal.isSameRateAs(other: BigDecimal): Boolean = (this - other).abs() <= maxOf(this, other) * SAME_RATE

/** Fails when the app could not read one of the rates again. */
fun Currency.requireStorableRates(): Currency {
    exchangeRateToDefault.requireStorable()
    secondRate?.requireStorable()
    return this
}
