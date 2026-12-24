package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Transaction
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * What [recorded], another amount of this transaction, comes to when its own amount becomes [amount].
 * So it keeps the rate it was recorded at, which may be the bank's rather than the app's.
 */
fun Transaction.inProportion(recorded: BigDecimal, amount: BigDecimal, decimals: Int): BigDecimal =
    if (amount.compareTo(this.amount) == 0) {
        recorded
    } else {
        recorded.multiply(amount).divide(this.amount, decimals, RoundingMode.HALF_UP)
    }
