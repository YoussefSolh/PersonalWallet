package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal

/**
 * An online exchange rate that is so far from the saved one that one of the two must be wrong.
 * It was not saved. The user is shown both and decides.
 */
data class SkippedRate(
    val code: String,
    /** The default currency at that time, which [rate] is counted from. */
    val baseCode: String,
    /** How many units of [code] equal one unit of [baseCode], as in [Currency.exchangeRateToDefault]. */
    val rate: BigDecimal
)
