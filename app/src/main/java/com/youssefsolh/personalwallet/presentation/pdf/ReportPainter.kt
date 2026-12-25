package com.youssefsolh.personalwallet.presentation.pdf

import android.content.Context
import android.graphics.Canvas
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.pdf.ReportPages
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.pdf.Paper
import com.youssefsolh.personalwallet.domain.pdf.PdfShare
import com.youssefsolh.personalwallet.domain.pdf.PdfSummary
import com.youssefsolh.personalwallet.domain.pdf.PdfTransaction
import com.youssefsolh.personalwallet.domain.pdf.PdfWallet
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.screen.captionRes
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.util.Locale
import javax.inject.Inject

/**
 * Lays a report out on pages: the totals with a chart, spending by category, the wallets, and the
 * transactions. It looks the same whatever the phone is set to, dark letters on white.
 */
class ReportPainter(context: Context, override val paper: Paper) : ReportPages {

    // Outside an activity the language chosen in the app has to be asked for
    @Inject constructor(@ApplicationContext context: Context) :
        this(ContextCompat.getContextForLanguage(context), Paper.of(Locale.getDefault(Locale.Category.FORMAT).country))

    private val words = PdfWords(context)
    private val sheet = Sheet(paper, words.isRightToLeft)
    private lateinit var footer: String

    override val count: Int get() = sheet.pageCount

    override fun draw(canvas: Canvas, index: Int) {
        sheet.draw(canvas, index)
        val page = words.text(R.string.pdf_page, formatCount(index + 1), formatCount(count))
        sheet.drawFooter(canvas, footer, page)
    }

    override fun begin(summary: PdfSummary) {
        val report = summary.report
        val period = words.period(summary.choice.period)
        val title = summary.choice.title.takeIf { it.isNotBlank() }?.let(words::own) ?: words.text(R.string.pdf_report)
        footer = "$title · $period"
        sheet.text(title, Look.TITLE, mostLines = 3)
        sheet.text(period, Look.PERIOD, above = 2)
        if (summary.chosenNames.isNotEmpty()) {
            val names = formatList(summary.chosenNames.map(::ownDirection))
            sheet.text(words.text(R.string.pdf_only_wallets, names), Look.TEXT, above = 6, mostLines = 6)
        }
        sheet.text(words.text(R.string.pdf_made, words.day(summary.madeAt), words.text(R.string.app_name)), Look.NOTE, above = 6)
        totals(report, summary.previous)
        steps(report)
        categories(report.incomeCategories, R.string.reports_income_categories_title, report.totalIncome, report)
        categories(report.categories, R.string.reports_categories_title, report.totalExpense, report)
        wallets(summary.wallets)
        if (summary.choice.withTransactions) startTransactions(summary)
    }

    /** What came in, what went out and what is left, next to each other. */
    private fun totals(report: Report, previous: PeriodTotals?) {
        val now = previous?.soFar
        sheet.figures(
            listOf(
                figure(R.string.reports_income, report.totalIncome, now?.income, previous?.income, report),
                figure(R.string.reports_expenses, report.totalExpense, now?.expense, previous?.expense, report),
                Figure(words.text(R.string.reports_net), words.amount(report.net, report.unit), emptyList())
            )
        )
        if (previous != null) {
            val compared = if (previous.isPartial) R.string.reports_compared_partial else R.string.reports_compared
            sheet.text(words.text(compared), Look.NOTE, above = 6)
        }
        if (report.hasConvertedAmounts) sheet.text(words.text(R.string.reports_converted_note, report.currencyCode), Look.NOTE, above = 4)
        if (report.withoutRate.isNotEmpty()) {
            sheet.text(words.text(R.string.without_rate_note, formatList(report.withoutRate)), Look.NOTE, above = 4)
        }
    }

    private fun figure(
        @StringRes label: Int,
        amount: BigDecimal,
        /** Of the same days as [before], when the period is still going on. */
        soFar: BigDecimal?,
        before: BigDecimal?,
        report: Report
    ) = Figure(
        label = words.text(label),
        amount = words.amount(amount, report.unit),
        notes = if (before == null) {
            emptyList()
        } else {
            listOfNotNull(words.change(soFar ?: amount, before), words.text(R.string.pdf_before, words.amount(before, report.unit)))
        }
    )

    /** Income and spending over the period, as a chart and as the numbers it is made of. */
    private fun steps(report: Report) {
        val income = words.text(R.string.reports_income)
        val expenses = words.text(R.string.reports_expenses)
        if (report.transactionCount == 0) {
            sheet.text(words.text(R.string.pdf_nothing), Look.TEXT, above = 20)
            return
        }
        sheet.heading(words.text(R.string.reports_trend_title), words.text(report.granularity.captionRes(), report.currencyCode), Sheet.CHART_HEIGHT)
        val bars = report.buckets.map {
            Bars(words.step(it.start, report.granularity, report.buckets.size), it.income, it.expense)
        }
        sheet.chart(bars, words, income, expenses)

        // Steps are named without the year unless the period has more than one
        val manyYears = ReportBuckets.unitContaining(report.startDate, ReportGranularity.YEAR).end < report.endDate
        sheet.table(
            listOf(
                Column(words.text(R.string.reports_table_period), share = 1.4f),
                Column(income, isAmount = true),
                Column(expenses, isAmount = true),
                Column(words.text(R.string.reports_net), isAmount = true)
            ),
            above = 12
        )
        for (step in report.buckets) {
            val name = words.period(ReportBuckets.Range(step.start, step.end), manyYears)
            val amounts = listOf(step.income, step.expense, step.income - step.expense)
            sheet.row(listOf(Cell(name)) + amounts.map { Cell(words.amount(it, report.unit)) }, hasTotalNext = step === report.buckets.last())
        }
        totalRow(listOf(report.totalIncome, report.totalExpense, report.net).map { words.amount(it, report.unit) })
        sheet.endTable()
    }

    private fun totalRow(amounts: List<String>) =
        sheet.row(listOf(Cell(words.text(R.string.pdf_total), Look.STRONG)) + amounts.map { Cell(it, Look.STRONG) })

    private fun categories(categories: List<CategorySpending>, @StringRes title: Int, sum: BigDecimal, report: Report) {
        if (categories.isEmpty()) return
        sheet.heading(words.text(title))
        sheet.table(
            listOf(
                Column(words.text(R.string.export_column_category), share = 2.6f),
                Column(words.text(R.string.wallet_transactions), isAmount = true),
                Column(words.text(R.string.pdf_share), share = 0.8f, isAmount = true),
                Column(words.text(R.string.export_column_amount), share = 1.4f, isAmount = true)
            )
        )
        for (main in categories) {
            val hasParts = main.parts.isNotEmpty()
            spending(words.category(main), main, report, if (hasParts) Look.STRONG else Look.TEXT)
            for (part in main.parts) {
                val name = if (part.categoryId == main.categoryId) words.text(R.string.reports_category_rest) else words.category(part)
                spending(name, part, report, Look.QUIET, indent = 12)
            }
        }
        val total = words.amount(sum, report.unit)
        totalRow(listOf("", "", total))
        sheet.endTable()
    }

    private fun spending(name: String, spending: CategorySpending, report: Report, look: Look, indent: Int = 0) = sheet.row(
        listOf(
            Cell(name, look, indent = indent),
            Cell(formatCount(spending.transactionCount), look),
            Cell(words.percent(spending.share), look),
            Cell(words.amount(spending.totalAmount, report.unit), look)
        ),
        isPart = indent > 0
    )

    private fun wallets(all: List<PdfWallet>) {
        val (cards, wallets) = all.partition { it.isCard }
        balances(wallets, R.string.pdf_wallets, R.string.pdf_wallets_note, R.string.pdf_wallet_start, R.string.pdf_wallet_end)
        // People think of a card by what they owe
        val owed = cards.map { it.copy(opening = it.opening.negate(), closing = it.closing.negate()) }
        balances(owed, R.string.pdf_cards, R.string.pdf_cards_note, R.string.pdf_card_start, R.string.pdf_card_end)
    }

    private fun balances(wallets: List<PdfWallet>, @StringRes title: Int, @StringRes note: Int, @StringRes start: Int, @StringRes end: Int) {
        if (wallets.isEmpty()) return
        sheet.heading(words.text(title), words.text(note))
        sheet.table(
            listOf(
                Column(words.text(if (wallets.first().isCard) R.string.card_title else R.string.export_column_wallet), share = 1.5f),
                Column(words.text(start), isAmount = true),
                Column(words.text(R.string.pdf_wallet_in), isAmount = true),
                Column(words.text(R.string.pdf_wallet_out), isAmount = true),
                Column(words.text(end), isAmount = true)
            )
        )
        for (wallet in wallets) {
            val amounts = listOf(wallet.opening, wallet.moneyIn, wallet.moneyOut).map { Cell(words.amount(it, wallet.unit)) }
            sheet.row(listOf(Cell(words.own(wallet.name))) + amounts + Cell(words.amount(wallet.closing, wallet.unit), Look.STRONG))
        }
        sheet.endTable()
    }

    private fun startTransactions(summary: PdfSummary) {
        if (summary.transactionCount == 0) return
        sheet.heading(words.text(R.string.wallet_transactions), words.text(R.string.pdf_transactions_note))
        sheet.table(
            listOf(
                Column(words.text(R.string.export_column_date), share = 0.95f),
                Column(words.text(R.string.export_column_description), share = 2f),
                Column(words.text(R.string.export_column_category), share = 1.35f),
                Column(words.text(R.string.export_column_wallet), share = 1.2f),
                Column(words.text(R.string.export_column_amount), share = 1.25f, isAmount = true)
            )
        )
    }

    override fun add(transactions: List<PdfTransaction>) {
        for (transaction in transactions) {
            if (transaction.changes.isEmpty()) continue
            val shares = transaction.categories.map { sharesOf(it, transaction.changes.first().unit) }
            val changes = transaction.changes.map { Cell(words.own(it.wallet)) to Cell(words.amount(it.amount, it.unit)) }
            sheet.row(
                listOf(
                    Cell(words.day(transaction.time), isWhole = true),
                    transaction.description.takeIf { it.isNotBlank() }?.let { Cell(words.own(it), mostLines = 4) },
                    shares.first().first(),
                    changes.first().first,
                    changes.first().second
                ),
                // A transfer changes two wallets, each with an amount of its own
                more = shares.first().drop(1).map(::onlyCategory) +
                    changes.drop(1).map { (wallet, amount) -> listOf(null, null, null, wallet, amount) }
            )
            shares.drop(1).forEach { lines -> sheet.row(onlyCategory(lines.first()), lines.drop(1).map(::onlyCategory), isPart = true) }
        }
    }

    private fun onlyCategory(cell: Cell): List<Cell?> = listOf(null, null, cell, null, null)

    /** A category, and when the transaction is split how much of it: on a line of its own where both don't fit on one. */
    private fun sharesOf(share: PdfShare, unit: MoneyUnit): List<Cell> {
        val name = words.share(share)
        val amount = share.amount ?: return listOf(Cell(name))
        val both = words.shareWithAmount(share, unit)
        return if (sheet.isShort(both, CATEGORY_COLUMN)) listOf(Cell(both)) else listOf(Cell(name), Cell(words.amount(amount, unit), isWhole = true))
    }

    private companion object {
        /** Where the category stands in the list of transactions. */
        const val CATEGORY_COLUMN = 2
    }
}
