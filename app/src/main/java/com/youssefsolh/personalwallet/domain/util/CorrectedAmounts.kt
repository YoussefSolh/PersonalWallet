package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * What this transaction is in another currency once its amount is corrected to [amount], when its own
 * amount was [converted] in that currency. It keeps the rate it was recorded at, which may be the
 * bank's rather than the app's.
 *
 * An amount that was rounded only tells roughly at which rate. A small one tells next to nothing:
 * 1,000 Lebanese pounds are 0.01 dollars, but 1,000,000 are not 10.00. So when one of the app's own rates, that
 * of the day or one of today's, leads to [converted], then it is the one, with all its digits. Otherwise
 * somebody has typed what arrived, and the two amounts are all there is to go by.
 *
 * [from] is the currency of the transaction and [to] the other one, null when the app does not have it
 * any more. The result has so many [decimals].
 */
fun Transaction.atRecordedRate(amount: BigDecimal, converted: BigDecimal, from: Currency?, to: Currency?, decimals: Int): BigDecimal {
    if (amount.compareTo(this.amount) == 0) return converted
    if (from != null && to != null) {
        val ofItsDay = from.copy(exchangeRateToDefault = exchangeRate, isDefault = false, secondRate = null) to to.copy(isDefault = true)
        val known = listOfNotNull(ofItsDay.takeIf { to.code == defaultCurrency }, from to to) + listOf(false, true).map { second ->
            from.copy(usesSecondRate = second) to to.copy(usesSecondRate = second)
        }
        known.firstOrNull { (one, other) -> one.convert(this.amount, other)?.compareTo(converted) == 0 }
            ?.let { (one, other) -> one.convert(amount, other) }
            ?.let { return it }
    }
    return converted.multiply(amount).divide(this.amount, decimals, RoundingMode.HALF_UP)
}
