package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal

/**
 * What the wallets may hold in the months to come, worked out from what is known today. Everything is in the
 * default currency, at the saved exchange rates. Nobody can know it, and whoever shows it says so.
 */
data class Forecast(
    /** The moment it was worked out. */
    val now: Long,
    val unit: MoneyUnit,
    /** What there is today in the wallets that count. */
    val balance: BigDecimal,
    /** The rest of this month, and the twelve after it. */
    val months: List<ForecastMonth>,
    /** Null as long as there is no full month to take an average of. */
    val estimate: SpendingEstimate? = null,
    val isEstimateCounted: Boolean = true,
    /** Whether any recurring transaction brings money in. */
    val hasIncome: Boolean = false,
    /** The wallets that the user leaves out of the total. */
    val notCounted: List<Wallet> = emptyList(),
    /** The codes of currencies nobody knows the worth of. What is in them is missing here. */
    val withoutRate: List<String> = emptyList(),
    /** Whether there is a wallet to start from. */
    val hasWallets: Boolean = true
) {
    /** The month that ends with the least, the first one of several. */
    val lowest: ForecastMonth? = months.minByOrNull { it.balance }
}

data class ForecastMonth(
    val start: Long,
    val end: Long,
    /** What should come in. */
    val income: BigDecimal,
    /** What is planned to go out. */
    val planned: BigDecimal,
    /** What everyday spending may come to, zero when it is not counted. */
    val estimated: BigDecimal,
    /** What there is at the end of the month. */
    val balance: BigDecimal
) {
    val spent: BigDecimal get() = planned + estimated
}

/** What is spent in a month besides recurring transactions: the average of some full months. */
data class SpendingEstimate(val perMonth: BigDecimal, val start: Long, val end: Long)
