package com.youssefsolh.personalwallet.domain.pdf

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.exporting.ExportExample
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.exporting.PlainWords
import com.youssefsolh.personalwallet.domain.exporting.WalletNames
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** What goes into the report on paper, from a real database. */
@RunWith(RobolectricTestRunner::class)
class WritePdfReportUseCaseTest {

    @get:Rule
    val time = FixedTime()

    private val app = ExportExample(ApplicationProvider.getApplicationContext(), time)

    @Before
    fun fill() = runBlocking { app.fill() }

    @After
    fun close() = app.close()

    /** What would be on the paper. */
    private class Written : PdfReportTarget {
        lateinit var summary: PdfSummary
        val rows = ArrayList<PdfTransaction>()
        var portions = 0

        override fun begin(summary: PdfSummary) {
            this.summary = summary
        }

        override fun add(transactions: List<PdfTransaction>) {
            portions++
            rows += transactions
        }

        fun wallet(name: String) = summary.wallets.single { it.name == name }
    }

    private val year2025 = ReportBuckets.Range(time.at("2025-01-01"), time.at("2026-01-01") - 1)
    private val year2026 = ReportBuckets.Range(time.at("2026-01-01"), time.at("2027-01-01") - 1)

    private suspend fun report(choice: PdfChoice, now: Long = time.at("2026-12-24T17:00")) =
        Written().also { app.writePdfReport(choice, PlainWords, it, now) }

    private fun PdfWallet.numbers() = listOf(opening, moneyIn, moneyOut, closing).map { it.stripTrailingZeros().toPlainString() }

    @Test
    fun `every wallet has the balances that its history leads to`() = runBlocking<Unit> {
        val history = app.allTransactions()
        for (period in listOf(year2025, year2026, ReportBuckets.Range(time.at("2025-05-12"), time.at("2025-07-02T09:00")))) {
            val paper = report(PdfChoice(period, withTransactions = true))
            val names = WalletNames(app.allWallets(), "")
            for (wallet in app.allWallets()) {
                fun effectOf(transactions: List<Transaction>) = transactions.changesByWallet()[wallet.id] ?: BigDecimal.ZERO
                val before = wallet.openingBalance + effectOf(history.filter { it.timestamp < period.start })
                val after = wallet.openingBalance + effectOf(history.filter { it.timestamp <= period.end })
                val line = paper.summary.wallets.singleOrNull { it.name == names.of(wallet.id) }
                if (line == null) {
                    // Nothing to tell: it was empty and stayed that way
                    assertThat(before.compareTo(after)).isEqualTo(0)
                    continue
                }
                assertWithMessage("${wallet.name} at the start").that(line.opening).isEquivalentAccordingToCompareTo(before)
                assertWithMessage("${wallet.name} at the end").that(line.closing).isEquivalentAccordingToCompareTo(after)
                assertThat(line.opening + line.moneyIn - line.moneyOut).isEquivalentAccordingToCompareTo(line.closing)
                val listed = paper.rows.flatMap { it.changes }.filter { it.wallet == line.name }.fold(BigDecimal.ZERO) { sum, it -> sum + it.amount }
                assertWithMessage("${wallet.name} in the list").that(line.opening + listed).isEquivalentAccordingToCompareTo(line.closing)
            }
        }
    }

    @Test
    fun `the numbers of one wallet, worked out by hand`() = runBlocking<Unit> {
        // 100.00, then -12.50 -3.05 -100 in 2025, +40 from the wallet that was deleted later, -30 lent to the other wallet
        assertThat(report(PdfChoice(year2025)).wallet("Cash").numbers()).isEqualTo(listOf("100", "40", "145.55", "-5.55"))
    }

    @Test
    fun `income and spending are those of the reports in the app`() = runBlocking<Unit> {
        val paper = report(PdfChoice(year2025, ReportGranularity.YEAR))
        val report = app.report(year2025.start, year2025.end).getOrThrow()
        assertThat(paper.summary.report).isEqualTo(report)
        assertThat(paper.summary.previous).isNull()
        assertThat(report(PdfChoice(year2026, ReportGranularity.YEAR)).summary.previous?.isPartial).isTrue()
        // Without the wish for it there is no list
        assertThat(paper.rows).isEmpty()
        assertThat(paper.summary.transactionCount).isEqualTo(report(PdfChoice(year2025, withTransactions = true)).rows.size)
    }

    @Test
    fun `a report about one wallet says nothing about the others`() = runBlocking<Unit> {
        val paper = report(PdfChoice(year2025, walletIds = setOf("bank"), withTransactions = true))
        assertThat(paper.summary.chosenNames).containsExactly("Bank; \"old\", main")
        assertThat(paper.summary.wallets.map { it.name }).containsExactly("Bank; \"old\", main")
        assertThat(paper.rows.flatMap { it.changes }.map { it.wallet }.toSet()).containsExactly("Bank; \"old\", main")
        val own = app.allTransactions().filter { it.timestamp in year2025.start..year2025.end && "bank" in listOf(it.fromWalletId, it.toWalletId) }
        assertThat(paper.rows).hasSize(own.size)
        // The salary of 1800 and the rent of 700.25 euros. A transfer is neither, also when only one end of it is in here
        val inEuros = BigDecimal("1800") - BigDecimal("700.25")
        assertThat(paper.summary.report.net).isEquivalentAccordingToCompareTo(inEuros)
    }

    @Test
    fun `what the rows say`() = runBlocking<Unit> {
        val rows = report(PdfChoice(year2025, withTransactions = true)).rows
        assertThat(rows.map { it.time }).isInOrder()

        val transfer = rows.single { it.description == "旅行 🍜" }
        assertThat(transfer.categories.map { it.category }).containsExactly("Transfer")
        assertThat(transfer.changes.map { "${it.wallet} ${it.amount} ${it.unit.symbol}" })
            .containsExactly("Bank; \"old\", main -250.00 €", "大阪 Trip 41230 ¥").inOrder()

        assertThat(rows.single { it.time == time.at("2025-03-01T00:00") }.categories).containsExactly(PdfShare("Bread, rolls"))
        assertThat(rows.single { it.description == "Until Friday" }.categories).containsExactly(PdfShare("OPEN_TRANSFER_DEBT"))
        // The wallet is gone, its name is not
        assertThat(rows.single { it.description == "Before it was closed" }.changes.map { it.wallet }).containsExactly("Old account", "Cash").inOrder()
        assertThat(rows.none { row -> row.toString().contains(ExportExample.SECRET) }).isTrue()
    }

    @Test
    fun `a split transaction is one row with its parts`() = runBlocking<Unit> {
        app.database.transactionDao().insertTransaction(
            Transaction(
                id = "split", amount = BigDecimal("55"), type = TransactionType.EXPENSE, description = "Supermarket", categoryId = "expense_groceries",
                fromWalletId = "cash", toWalletId = null, timestamp = time.at("2024-05-05"), originalCurrency = "USD",
                parts = listOf(TransactionPart("expense_groceries", BigDecimal("40")), TransactionPart("bakery", BigDecimal("15"), "Cake"))
            ).toEntity("alex")
        )
        val year = ReportBuckets.Range(time.at("2024-01-01"), time.at("2025-01-01") - 1)
        val row = report(PdfChoice(year, withTransactions = true)).rows.single()
        assertThat(row.categories.map { Triple(it.category, it.amount, it.description) })
            .containsExactly(Triple("Groceries", BigDecimal("40"), ""), Triple("Bakery", BigDecimal("15"), "Cake")).inOrder()
        assertThat(row.changes.single().amount).isEqualTo(BigDecimal("-55"))
    }

    @Test
    fun `a wallet that did not exist yet is not in it`() = runBlocking<Unit> {
        val bank = app.allWallets().first { it.id == "points" }
        app.database.walletDao().insertWallet(bank.copy(id = "new", name = "New", balance = BigDecimal("300"), createdAt = time.at("2026-05-01")).toEntity("alex"))
        assertThat(report(PdfChoice(year2025)).summary.wallets.map { it.name }).doesNotContain("New")
        assertThat(report(PdfChoice(year2026)).summary.wallets.map { it.name }).contains("New")
    }

    @Test
    fun `a long history comes in portions, stops at the last day, and can be cancelled`() = runBlocking<Unit> {
        val day = time.at("2023-06-01")
        app.database.transactionDao().insertTransactions(
            List(1_200) { index ->
                Transaction(
                    id = "many$index", amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "", categoryId = "expense_food",
                    // Many at the same moment, as after an import
                    fromWalletId = "cash", toWalletId = null, timestamp = day + index / 700, originalCurrency = "USD"
                ).toEntity("alex")
            }
        )
        val choice = PdfChoice(ReportBuckets.Range(day, day + 1), withTransactions = true)
        val steps = ArrayList<Float>()
        val paper = Written().also { app.writePdfReport(choice, PlainWords, it, day) { step -> steps += step } }
        assertThat(paper.rows).hasSize(1_200)
        assertThat(paper.portions).isEqualTo(3)
        assertThat(steps).isInOrder()
        assertThat(steps.last()).isEqualTo(1f)

        val stopped = Written()
        val outcome = runCatching {
            coroutineScope { app.writePdfReport(choice, PlainWords, stopped, day) { cancel() } }
        }
        assertThat(outcome.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
        assertThat(stopped.rows).hasSize(500)
    }

    @Test
    fun `a credit card is paid with a transfer, and only what was bought with it is spent`() = runBlocking<Unit> {
        val cash = app.allWallets().first { it.id == "cash" }
        app.wallets.insertWallet(
            cash.copy(id = "card", name = "Card", kind = WalletKind.CARD, currency = "EUR", balance = BigDecimal.ZERO, openingBalance = BigDecimal.ZERO)
        )
        val day = time.at("2024-02-02")
        fun entry(id: String, amount: String, type: TransactionType, category: String, from: String, to: String? = null) = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = id, categoryId = category, fromWalletId = from, toWalletId = to, timestamp = day
        )
        app.add(entry("shoes", "80", TransactionType.EXPENSE, "expense_shopping", "card")).getOrThrow()
        app.add(entry("bill", "30", TransactionType.TRANSFER, SystemCategories.TRANSFER, "bank", "card")).getOrThrow()

        val year = ReportBuckets.Range(time.at("2024-01-01"), time.at("2025-01-01") - 1)
        val paper = report(PdfChoice(year, withTransactions = true))
        assertThat(paper.wallet("Card").numbers()).isEqualTo(listOf("0", "30", "80", "-50"))
        assertThat(paper.wallet("Card").isCard).isTrue()
        assertThat(paper.summary.report.totalExpense).isEquivalentAccordingToCompareTo(BigDecimal("80"))
        assertThat(paper.rows.single { it.description == "bill" }.changes.map { it.wallet }).containsExactly("Bank; \"old\", main", "Card").inOrder()
    }

    @Test
    fun `income and spending by category add up to the totals`() = runBlocking<Unit> {
        fun List<CategorySpending>.sum() = fold(BigDecimal.ZERO) { sum, category -> sum + category.totalAmount }
        val day = time.at("2024-02-02")
        app.categories.insertCategory(Category("overtime", "Overtime", "", "#000000", TransactionType.INCOME, isCustom = true, parentId = "income_salary"))
        val cash = app.allWallets().first { it.id == "cash" }
        val empty = cash.copy(name = "Card", kind = WalletKind.CARD, currency = "EUR", balance = BigDecimal.ZERO, openingBalance = BigDecimal.ZERO)
        app.wallets.insertWallet(empty.copy(id = "card"))
        fun income(id: String, to: String, category: String, amount: String, parts: List<TransactionPart> = emptyList()) = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.INCOME, description = id, categoryId = category, fromWalletId = null,
            toWalletId = to, timestamp = day, parts = parts
        )
        val payslip = listOf(
            TransactionPart("income_salary", BigDecimal("1700")), TransactionPart("overtime", BigDecimal("250")), TransactionPart("income_gift", BigDecimal("50"))
        )
        app.add(income("payslip", "bank", "income_salary", "2000", payslip)).getOrThrow()
        app.add(income("refund", "card", "income_refund", "15")).getOrThrow()

        val year2024 = ReportBuckets.Range(time.at("2024-01-01"), time.at("2025-01-01") - 1)
        val all = report(PdfChoice(year2024)).summary.report
        assertThat(all.incomeCategories.map { it.categoryId to it.totalAmount.toInt() })
            .containsExactly("income_salary" to 1950, "income_gift" to 50, "income_refund" to 15).inOrder()
        assertThat(all.incomeCategories.first().parts.map { it.categoryId to it.totalAmount.toInt() })
            .containsExactly("income_salary" to 1700, "overtime" to 250).inOrder()
        assertThat(all.incomeCategories.map { it.transactionCount }).containsExactly(1, 1, 1)
        assertThat(all.categories).isEmpty()

        // What came into the card alone
        val card = report(PdfChoice(year2024, walletIds = setOf("card"))).summary.report
        assertThat(card.incomeCategories.map { it.categoryId to it.share }).containsExactly("income_refund" to 1.0)

        for (period in listOf(year2024, year2025, year2026)) {
            for (wallets in listOf(null, setOf("bank"), setOf("cash", "card"), setOf("osaka"))) {
                val report = report(PdfChoice(period, walletIds = wallets)).summary.report
                assertWithMessage("Income of $wallets").that(report.incomeCategories.sum()).isEquivalentAccordingToCompareTo(report.totalIncome)
                assertWithMessage("Spending of $wallets").that(report.categories.sum()).isEquivalentAccordingToCompareTo(report.totalExpense)
            }
        }
    }

    @Test
    fun `countries that print on Letter get Letter`() {
        assertThat(listOf("US", "ca", "MX").map(Paper::of).toSet())
            .containsExactly(Paper.LETTER)
        assertThat(listOf("DE", "BR", "", "EG").map(Paper::of).toSet())
            .containsExactly(Paper.A4)
    }

    @Test
    fun `corrected balances are in the list and in no total`() = runBlocking<Unit> {
        val paper = report(PdfChoice(year2026, withTransactions = true))
        val adjustments = app.allTransactions().filter { it.categoryId in SystemCategories.notInReports && it.timestamp in year2026.start..year2026.end }
        assertThat(adjustments).isNotEmpty()
        assertThat(paper.rows.size).isEqualTo(paper.summary.transactionCount)
        assertThat(paper.summary.report.categories.map { it.categoryId }.intersect(SystemCategories.notInReports)).isEmpty()
    }
}
