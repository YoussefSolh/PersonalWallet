package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportBucket
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.pdf.PdfChange
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.pdf.PdfShare
import com.youssefsolh.personalwallet.domain.pdf.PdfSummary
import com.youssefsolh.personalwallet.domain.pdf.PdfTransaction
import com.youssefsolh.personalwallet.domain.pdf.PdfWallet
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import java.math.BigDecimal
import java.util.TimeZone

/** Reports on paper: an ordinary year, and one in which everything is as long as it can be. */
object PdfSamples {
    private const val DAY = 24L * 60 * 60 * 1000
    val dollars = MoneyUnit("$")
    private val yen = MoneyUnit("¥", 0)

    /** The year 2026 in UTC. */
    val year = ReportBuckets.Range(1_767_225_600_000L, 1_798_761_599_999L)

    /** 24 December 2026, 17:00 UTC. */
    const val NOW = 1_798_131_600_000L

    private fun money(amount: String) = BigDecimal(amount).setScale(2)

    private fun spending(id: String, amount: BigDecimal, total: BigDecimal, count: Int, name: String? = null, parts: List<CategorySpending> = emptyList()) =
        CategorySpending(
            categoryId = id,
            category = Category(id, name.orEmpty(), "", "#795548", TransactionType.EXPENSE),
            totalAmount = amount,
            transactionCount = count,
            share = amount.toDouble() / total.toDouble(),
            parts = parts
        )

    private val months = ReportBuckets.split(year.start, year.end, ReportGranularity.MONTH, TimeZone.getTimeZone("UTC"), 2).mapIndexed { index, range ->
        ReportBucket(range.start, range.end, income = money(if (index == 5) "4800" else "3200"), expense = money("${2100 + index * 137 % 900}.${10 + index}"))
    }
    private val income = months.fold(BigDecimal.ZERO) { sum, month -> sum + month.income }
    private val expense = months.fold(BigDecimal.ZERO) { sum, month -> sum + month.expense }
    private val food = money("9100")
    private val rent = money("14400")

    private val report = Report(
        startDate = year.start, endDate = year.end, currencyCode = "USD", unit = dollars, totalIncome = income, totalExpense = expense,
        categories = listOf(
            spending("expense_rent", rent, expense, 12),
            spending(
                "expense_groceries", food, expense, 214,
                parts = listOf(
                    spending("expense_groceries", money("6300"), expense, 160), spending("bakery", money("2800"), expense, 54, name = "Bakery")
                )
            ),
            spending("expense_transport", expense - food - rent, expense, 73)
        ),
        incomeCategories = listOf(
            spending(
                "income_salary", income - money("900"), income, 13,
                parts = listOf(
                    spending("income_salary", income - money("2500"), income, 12), spending("extra", money("1600"), income, 1, name = "Extra month")
                )
            ),
            spending("income_gift", money("900"), income, 3)
        ),
        buckets = months, granularity = ReportGranularity.MONTH, hasConvertedAmounts = true, transactionCount = 325
    )

    /** A year in which nothing came in. */
    val withoutIncome: PdfSummary
        get() = PdfSummary(
            PdfChoice(year, ReportGranularity.YEAR), NOW,
            report.copy(totalIncome = money("0"), incomeCategories = emptyList(), buckets = months.map { it.copy(income = money("0")) }),
            null, wallets, emptyList(), 0
        )

    private val wallets = listOf(
        PdfWallet("Everyday account", dollars, money("1250.40"), money("41100"), money("38912.17"), money("3438.23")),
        PdfWallet("Cash", dollars, money("80"), money("1500"), money("1534.55"), money("45.45")),
        PdfWallet("Trip to Osaka", yen, BigDecimal.ZERO, BigDecimal("152000"), BigDecimal("98400"), BigDecimal("53600")),
        PdfWallet("Blue card", dollars, money("-310"), money("2400"), money("2521.80"), money("-431.80"), isCard = true)
    )

    fun summary(title: String = "", withTransactions: Boolean = true, count: Int = 325) = PdfSummary(
        choice = PdfChoice(year, ReportGranularity.YEAR, withTransactions = withTransactions, title = title), madeAt = NOW, report = report,
        previous = PeriodTotals(money("36000"), money("31200"), isPartial = false), wallets = wallets, chosenNames = emptyList(), transactionCount = count
    )

    private val texts = listOf("Weekly shopping", "", "Bus ticket", "Coffee with Sam", "Books for school", "")
    private val kinds = listOf("Groceries", "Rent", "Transport", "Coffee", "Education", "Bakery")

    /** Of each kind of row there are several on every page. */
    fun transactions(count: Int, texts: List<String> = this.texts, kinds: List<String> = this.kinds): List<PdfTransaction> = List(count) { index ->
        val time = year.start + index * (365 * DAY / count) + DAY / 2
        val amount = money("${3 + index * 7 % 90}.${10 + index % 89}")
        when (index % 9) {
            4 -> PdfTransaction(
                time, "", listOf(PdfShare("Transfer")),
                listOf(PdfChange("Everyday account", money("-250"), dollars), PdfChange("Trip to Osaka", BigDecimal("38600"), yen))
            )
            7 -> PdfTransaction(
                time, "Supermarket",
                listOf(PdfShare("Groceries", amount = amount), PdfShare("Household", "Light bulbs", money("12.90"))),
                listOf(PdfChange("Everyday account", (amount + money("12.90")).negate(), dollars))
            )
            8 -> PdfTransaction(time, "Salary", listOf(PdfShare("Salary")), listOf(PdfChange("Everyday account", money("3200"), dollars)))
            else -> PdfTransaction(
                time, texts[index % texts.size], listOf(PdfShare(kinds[index % kinds.size])), listOf(PdfChange("Cash", amount.negate(), dollars))
            )
        }
    }

    // Everything long

    private const val LONG_NAME = "The account at the savings bank in the town where we lived before we moved to the coast"
    private const val ONE_WORD = "Donaudampfschifffahrtsgesellschaftskapitänswitwenrentenauszahlungskonto"
    private val rupiah = MoneyUnit("Rp")
    private val large = BigDecimal("123456789012345.67")

    val long: PdfSummary = report.copy(
        unit = rupiah, currencyCode = "IDR", totalIncome = large, totalExpense = large, withoutRate = listOf("LBP", "VES"),
        buckets = months.map { it.copy(income = large, expense = large.divide(BigDecimal(3), 2, java.math.RoundingMode.DOWN)) },
        categories = List(30) { spending("own$it", large, large, 12_345, name = if (it % 2 == 0) LONG_NAME else ONE_WORD) }
    ).let { report ->
        PdfSummary(
            PdfChoice(year, null, setOf("a"), withTransactions = true, title = "$LONG_NAME, $ONE_WORD"), NOW, report,
            PeriodTotals(large, large, isPartial = true, soFar = PeriodTotals(large, large, isPartial = true)),
            listOf(LONG_NAME, ONE_WORD).map { PdfWallet(it, rupiah, large.negate(), large, large, large.negate()) }, listOf(LONG_NAME, ONE_WORD), 60
        )
    }

    val longTransactions: List<PdfTransaction> = List(60) { index ->
        PdfTransaction(
            year.start + index * DAY, (if (index % 2 == 0) "$LONG_NAME, " else ONE_WORD).repeat(3),
            if (index % 5 == 0) List(6) { PdfShare(LONG_NAME, "Part", large) } else listOf(PdfShare(ONE_WORD)),
            listOf(PdfChange(LONG_NAME, large.negate(), rupiah)) + if (index % 3 == 0) listOf(PdfChange(ONE_WORD, large, rupiah)) else emptyList()
        )
    }
}
