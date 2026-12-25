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
    /** How the amounts are written. */
    val unit: MoneyUnit,
    val totalIncome: BigDecimal,
    val totalExpense: BigDecimal,
    /** Spending per main category, with its subcategories, largest first. */
    val categories: List<CategorySpending>,
    /** The same for income. */
    val incomeCategories: List<CategorySpending> = emptyList(),
    /** The period cut into equal steps of [granularity], oldest first, including empty ones. */
    val buckets: List<ReportBucket>,
    val granularity: ReportGranularity,
    /** True when some amounts were converted from another currency, at today's rates. */
    val hasConvertedAmounts: Boolean = false,
    /** How many income and expense transactions the report is about. */
    val transactionCount: Int = 0,
    /** The codes of currencies whose transactions are missing here, because they have no exchange rate. */
    val withoutRate: List<String> = emptyList()
) {
    val net: BigDecimal get() = totalIncome - totalExpense

    val isEmpty: Boolean get() = transactionCount == 0 && withoutRate.isEmpty()
}

/**
 * What a report needs to know of an income or an expense. It is much less than the whole transaction, because a
 * report of all time looks at every one there is.
 */
data class ReportEntry(
    val type: TransactionType,
    val amount: BigDecimal,
    val categoryId: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    val timestamp: Long,
    /** The currency of its wallet when it was written down. */
    val originalCurrency: String,
    /** What it is made of when it belongs to several categories, see [Transaction.parts]. */
    val parts: List<TransactionPart> = emptyList()
)

/** What came in and went out during a period, for comparing it with another one. */
data class PeriodTotals(
    val income: BigDecimal,
    val expense: BigDecimal,
    /** True when only the first part of the period was added up. */
    val isPartial: Boolean,
    /**
     * The same days of the period that is still going on, for comparing. What is written down for a
     * later day of that period is in its report, but not in here.
     */
    val soFar: PeriodTotals? = null
)

/** What was spent, or earned, in one category during a report's period. */
data class CategorySpending(
    val categoryId: String,
    /** Null when the category no longer exists. */
    val category: Category?,
    val totalAmount: BigDecimal,
    val transactionCount: Int,
    /** This category's part of all spending, or of all income, in the period, from 0 to 1. */
    val share: Double,
    /**
     * What a main category is made of, largest first: its subcategories, and under its own id what
     * was booked on none of them. Empty when there is nothing to open up.
     */
    val parts: List<CategorySpending> = emptyList()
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
