package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal

/**
 * Income and spending for a period, with every amount in the default currency.
 *
 * Transfers between wallets and balance adjustments are not part of a report: neither
 * is money earned or spent.
 */
data class Report(
    /** First and last millisecond of the period. */
    val startDate: Long,
    val endDate: Long,
    val currencyCode: String,
    val currencySymbol: String,
    val totalIncome: BigDecimal,
    val totalExpense: BigDecimal,
    /** Spending per category, largest first. */
    val categories: List<CategorySpending>,
    /** The period cut into equal steps of [granularity], oldest first, including empty ones. */
    val buckets: List<ReportBucket>,
    val granularity: ReportGranularity,
    /** True when some amounts were converted from another currency, at today's rates. */
    val hasConvertedAmounts: Boolean = false,
    /** How many income and expense transactions the period has. */
    val transactionCount: Int = 0
) {
    val net: BigDecimal get() = totalIncome - totalExpense

    val isEmpty: Boolean get() = transactionCount == 0
}

/** What came in and went out during a period, for comparing it with another one. */
data class PeriodTotals(
    val income: BigDecimal,
    val expense: BigDecimal,
    /** True when only the first part of the period was added up. */
    val isPartial: Boolean
)

/** What was spent in one category during a report's period. */
data class CategorySpending(
    val categoryId: String,
    /** Null when the category no longer exists. */
    val category: Category?,
    val totalAmount: BigDecimal,
    val transactionCount: Int,
    /** This category's part of all spending in the period, from 0 to 1. */
    val share: Double
)

/** Income and spending during one step of a report's period. */
data class ReportBucket(
    /** First and last millisecond of the step. */
    val start: Long,
    val end: Long,
    val income: BigDecimal,
    val expense: BigDecimal
)

/** The size of the steps a report's period is cut into. */
enum class ReportGranularity { DAY, WEEK, MONTH, YEAR }
