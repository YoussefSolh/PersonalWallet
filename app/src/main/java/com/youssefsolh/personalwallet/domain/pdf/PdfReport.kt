package com.youssefsolh.personalwallet.domain.pdf

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import java.math.BigDecimal

/** What the user wants to have in the report. */
data class PdfChoice(
    val period: ReportBuckets.Range,
    /** Whether [period] is a week, a month or a year, or null for free dates. It decides what it is compared with. */
    val unit: ReportGranularity? = null,
    /** The wallets and savings goals it is about, or null for all there are. */
    val walletIds: Set<String>? = null,
    /** Whether every single transaction is listed after the totals. */
    val withTransactions: Boolean = false,
    /** What the user wants to stand at the top, or empty. */
    val title: String = ""
)

/** Everything the report says before it lists the transactions. */
class PdfSummary(
    val choice: PdfChoice,
    val madeAt: Long,
    /** Income and spending as the app's reports have them. */
    val report: Report,
    /** The period before, when there was anything in it. */
    val previous: PeriodTotals?,
    val wallets: List<PdfWallet>,
    /** The names of the wallets that were chosen, or empty when it is about all. */
    val chosenNames: List<String>,
    /** How many transactions there are to list, also those that are neither income nor spending. */
    val transactionCount: Int
)

/** What happened in a wallet, in its own currency. [opening] plus [moneyIn] less [moneyOut] is [closing]. */
data class PdfWallet(
    val name: String,
    val unit: MoneyUnit,
    val opening: BigDecimal,
    /** Transfers from and to other wallets are in here and in [moneyOut]. */
    val moneyIn: BigDecimal,
    val moneyOut: BigDecimal,
    val closing: BigDecimal,
    /** For a credit card the balances are below zero as long as something is owed. */
    val isCard: Boolean = false
)

/** One transaction in the list. */
data class PdfTransaction(
    val time: Long,
    /** What the user wrote about it, or empty. */
    val description: String,
    /** One, or several with their amounts when it is split. */
    val categories: List<PdfShare>,
    /** What changed in which wallet: one, or both sides of a transfer. */
    val changes: List<PdfChange>
)

data class PdfShare(
    val category: String,
    val description: String = "",
    /** Null when the transaction is not split: then it is the whole amount. */
    val amount: BigDecimal? = null
)

data class PdfChange(
    /** Empty for the user's part of a bill that somebody else has paid. */
    val wallet: String,
    /** Negative for money that left the wallet. */
    val amount: BigDecimal,
    val unit: MoneyUnit
)

/** Takes in a report from top to bottom. */
interface PdfReportTarget {
    fun begin(summary: PdfSummary)

    /** The next ones, the oldest first. There can be too many of them to hold them all. */
    fun add(transactions: List<PdfTransaction>)
}
