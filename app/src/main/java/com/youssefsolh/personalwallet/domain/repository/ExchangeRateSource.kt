package com.youssefsolh.personalwallet.domain.repository

import java.math.BigDecimal

/** Where current exchange rates come from. */
interface ExchangeRateSource {
    /** Units of each currency for one unit of a common currency, by ISO code. */
    suspend fun latestRates(): Result<Map<String, BigDecimal>>
}
