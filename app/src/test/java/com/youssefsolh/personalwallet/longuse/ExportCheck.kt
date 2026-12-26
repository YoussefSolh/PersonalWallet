package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.exporting.Spreadsheet
import com.youssefsolh.personalwallet.data.exporting.ZipExportTarget
import com.youssefsolh.personalwallet.data.local.entity.tagsFromText
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportColumn
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.exporting.ExportTarget
import com.youssefsolh.personalwallet.domain.exporting.PlainWords
import com.youssefsolh.personalwallet.domain.exporting.WalletNames
import com.youssefsolh.personalwallet.domain.importing.ImportChoices
import com.youssefsolh.personalwallet.domain.importing.ImportPlanner
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.pdf.PdfReportTarget
import com.youssefsolh.personalwallet.domain.pdf.PdfSummary
import com.youssefsolh.personalwallet.domain.pdf.PdfTransaction
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.isStorable
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import kotlinx.coroutines.flow.first
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

private typealias Cells = Map<String, ExportCell>

/**
 * What somebody gets who exports everything. In a spreadsheet the amounts of a wallet add up to its
 * balance, and an empty app that imports the file comes to the same numbers.
 */
class ExportCheck(private val app: AppWithoutScreens, private val clock: PhoneClock) {

    private class Tables : ExportTarget {
        private val rows = HashMap<String, List<Cells>>()
        operator fun get(table: ExportTable): List<Cells> = rows[table.name].orEmpty()

        override suspend fun addTable(name: String, headings: List<String>, write: suspend (addRow: (List<ExportCell>) -> Unit) -> Unit) {
            val rows = ArrayList<Cells>()
            write { row ->
                assertThat(row).hasSize(headings.size)
                rows += headings.zip(row).toMap()
            }
            assertThat(this.rows.put(name, rows)).isNull()
        }

        override suspend fun addText(name: String, text: String) = Unit
        override suspend fun addPicture(folder: String, name: String, picture: ByteArray) = Unit
    }

    private fun Cells.text(column: ExportColumn): String = (getValue(column.name) as? ExportCell.Text)?.value.orEmpty()
    private fun Cells.number(column: ExportColumn): BigDecimal = (getValue(column.name) as? ExportCell.Number)?.value ?: BigDecimal.ZERO
    private fun Collection<BigDecimal>.sum(): BigDecimal = fold(BigDecimal.ZERO, BigDecimal::add)
    private fun BigDecimal.plain(): String = stripTrailingZeros().toPlainString()
    private fun Books.Row.arrived(): BigDecimal = numberOrNull("destination_amount") ?: number("amount")
    private fun amountsOf(vararg amounts: BigDecimal): List<String> = amounts.map { it.plain() }.sorted()

    /** Everything, or one stretch of days with the balances before and after it. */
    suspend fun check(random: Random) {
        val books = Books.of(app)
        val from = clock.now - random.nextLong(200) * DAY
        val period = if (random.nextBoolean()) null else ReportBuckets.Range(from, from + random.nextLong(1, 200) * DAY)
        val tables = Tables()
        app.exportEverything(ExportChoice(period), PlainWords, CsvStyle.WITH_POINT, tables, clock.now)

        val history = tables[ExportTable.TRANSACTIONS]
        val expected = books.entries.filter { period == null || it.time("timestamp") in period.start..period.end }
        // A transfer is seen from either of its ends
        assertThat(history.map { row ->
            row.getValue(ExportColumn.DATE.name) to amountsOf(row.number(ExportColumn.AMOUNT), row.number(ExportColumn.OTHER_AMOUNT))
        }).containsExactlyElementsIn(expected.flatMap { entry ->
            // One row for each part
            books.shares(entry).map { (_, amount) ->
                val left = if (entry["type"] == "INCOME") BigDecimal.ZERO else amount.negate()
                val arrived = if (entry["type"] == "EXPENSE") BigDecimal.ZERO else if (entry["type"] == "INCOME") amount else entry.arrived()
                ExportCell.Day(entry.time("timestamp")) to amountsOf(left, arrived)
            }
        })

        val wallets = tables[ExportTable.WALLETS].map { it to it.text(ExportColumn.WALLET) } +
            tables[ExportTable.GOALS].map { it to it.text(ExportColumn.GOAL) }
        val shown = wallets.map { (row, name) ->
            val before = row.number(if (period == null) ExportColumn.STARTING_BALANCE else ExportColumn.BALANCE_BEFORE)
            val after = row.number(if (period == null) ExportColumn.CURRENT_BALANCE else ExportColumn.BALANCE_AFTER)
            val changes = history.filter { it.text(ExportColumn.WALLET) == name }.map { it.number(ExportColumn.AMOUNT) } +
                history.filter { it.text(ExportColumn.OTHER_WALLET) == name }.map { it.number(ExportColumn.OTHER_AMOUNT) }
            assertWithMessage("Rows of $name").that(before + changes.sum()).isEquivalentAccordingToCompareTo(after)
            listOf(row.text(ExportColumn.CURRENCY), before.plain(), after.plain(), row.number(ExportColumn.CURRENT_BALANCE).plain())
        }
        assertThat(shown).containsExactlyElementsIn(books.wallets.map { wallet ->
            val id = wallet.text("id")
            fun balanceAt(isCounted: (Long) -> Boolean) = wallet.number("openingBalance") +
                books.entries.filter { isCounted(it.time("timestamp")) }.map { books.effect(it, id) }.sum()
            val before = balanceAt { period != null && it < period.start }
            val after = balanceAt { period == null || it <= period.end }
            listOf(wallet["currency"], before.plain(), after.plain(), wallet.number("balance").plain())
        })

        for (type in listOf("INCOME", "EXPENSE")) {
            val rows = history.filter { it.text(ExportColumn.TYPE) == type }
            val reported = books.reported(type, period?.start ?: Long.MIN_VALUE, period?.end ?: Long.MAX_VALUE)
            for (coin in books.coins.keys) {
                val sum = rows.filter { it.text(ExportColumn.CURRENCY) == coin }.map { it.number(ExportColumn.AMOUNT).abs() }.sum()
                assertWithMessage("$type in $coin").that(sum)
                    .isEquivalentAccordingToCompareTo(reported.filter { books.coinOf(it) == coin }.map { it.number("amount") }.sum())
            }
        }
        assertThat(tables[ExportTable.BUDGETS]).hasSize(books.mine("budgets").size)
        assertThat(tables[ExportTable.RECURRING]).hasSize(books.mine("recurring_transactions").size)
        assertThat(tables[ExportTable.DEBTS]).hasSize(books.mine("person_debts").size)
        assertThat(tables[ExportTable.DEBT_PAYMENTS]).hasSize(books.mine("debt_payments").size)
        assertThat(tables[ExportTable.CURRENCIES]).hasSize(books.coins.size)
        for ((table, parent) in listOf(ExportTable.CIRCLES to "savings_circles", ExportTable.LOANS to "loans", ExportTable.BELONGINGS to "belongings")) {
            assertThat(tables[table]).hasSize(books.living(parent).size)
        }
        for (loan in books.living("loans")) {
            val payments = tables[ExportTable.LOAN_PAYMENTS].filter { it.text(ExportColumn.LOAN) == loan["name"] }
            val paid = payments.map { it.number(ExportColumn.PRINCIPAL) + it.number(ExportColumn.PAID_EXTRA) }.sum()
            val row = tables[ExportTable.LOANS].single { it.text(ExportColumn.LOAN) == loan["name"] }
            assertWithMessage("Left of ${loan["name"]}").that(row.number(ExportColumn.OWED_AT_START) - paid)
                .isEquivalentAccordingToCompareTo(row.number(ExportColumn.STILL_OPEN))
        }
    }

    /** The report on paper says the same, and in it every wallet can be followed from its first balance to its last. */
    suspend fun checkPdf(random: Random) {
        val books = Books.of(app)
        val from = clock.now - random.nextLong(200) * DAY
        val period = ReportBuckets.Range(from, from + random.nextLong(1, 200) * DAY)
        val ids = books.wallets.map { it.text("id") }
        val chosen = if (random.nextBoolean()) null else ids.filter { random.nextBoolean() }.toSet()
        val paper = object : PdfReportTarget {
            lateinit var summary: PdfSummary
            val rows = ArrayList<PdfTransaction>()
            override fun begin(summary: PdfSummary) { this.summary = summary }
            override fun add(transactions: List<PdfTransaction>) { rows += transactions }
        }
        app.writePdfReport(PdfChoice(period, null, chosen, withTransactions = true), PlainWords, paper, clock.now)

        fun isShown(id: String?) = id != null && (chosen == null || id in chosen)
        val expected = books.entries.filter {
            it.time("timestamp") in period.start..period.end &&
                // What somebody else has paid is in no wallet, and only in a report about everything
                (chosen == null || isShown(it["fromWalletId"]) || isShown(it["toWalletId"]))
        }
        assertThat(paper.rows).hasSize(expected.size)
        assertThat(paper.summary.transactionCount).isEqualTo(expected.size)
        val names = WalletNames(app.exportRepository.getWalletsEvenIfDeleted(), "")
        for (id in ids.filter(::isShown)) {
            val effects = books.entriesOf(id).map { it.time("timestamp") to books.effect(it, id) }
            val opening = books.wallet(id)!!.number("openingBalance") + effects.filter { it.first < period.start }.map { it.second }.sum()
            val inside = effects.filter { it.first in period.start..period.end }.map { it.second }
            val name = names.of(id)
            val line = paper.summary.wallets.singleOrNull { it.name == name }
            if (line == null) {
                assertWithMessage("What $name did").that(inside).isEmpty()
                continue
            }
            val numbers = listOf(line.opening, line.moneyIn, line.moneyOut, line.closing).map { it.plain() }
            assertWithMessage(name).that(numbers).isEqualTo(
                listOf(opening, inside.filter { it.signum() > 0 }.sum(), inside.filter { it.signum() < 0 }.sum().negate(), opening + inside.sum())
                    .map { it.plain() }
            )
            val listed = paper.rows.flatMap { it.changes }.filter { it.wallet == name }.map { it.amount }.sum()
            assertWithMessage("Rows of $name").that(line.opening + listed).isEquivalentAccordingToCompareTo(line.closing)
        }
        val report = paper.summary.report
        for ((type, total) in listOf("INCOME" to report.totalIncome, "EXPENSE" to report.totalExpense)) {
            val counted = books.reported(type, period.start, period.end)
                .filter { chosen == null || isShown(it[if (type == "INCOME") "toWalletId" else "fromWalletId"]) }
            assertWithMessage("$type of $chosen").that(total).isEquivalentAccordingToCompareTo(books.sum(counted).first)
            val list = if (type == "INCOME") report.incomeCategories else report.categories
            assertWithMessage("$type by category of $chosen").that(list.map { it.totalAmount }.sum()).isEquivalentAccordingToCompareTo(total)
        }
    }

    /** [other] is empty. It reads the file as somebody would who picks it and changes nothing. */
    suspend fun importInto(other: AppWithoutScreens) {
        val books = Books.of(app)
        // The import has no use for a row without an amount: less than a cent can arrive for nothing, or as nothing from a deleted wallet
        val expected = books.entries.filter { entry ->
            val isSeenFromTheOther = books.wallet(entry["fromWalletId"]) == null && books.wallet(entry["toWalletId"]) != null
            (if (isSeenFromTheOther) books.effect(entry, entry.text("toWalletId")) else entry.number("amount")).signum() > 0
        }
        if (expected.isEmpty()) return
        // Converted into a currency of small units, an amount can become longer than the import reads any
        val longest = expected.maxOf { maxOf(it.number("amount"), it.arrived()) }
        if (longest >= BigDecimal.ONE.scaleByPowerOfTen(Limits.TYPED_DIGITS)) return
        for (currency in app.currencies.getAllCurrencies().first()) other.currencies.insertCurrency(currency)
        val file = OpenedFile.open(
            transactionsFile(), null, other.currencies.getAllCurrencies().first(), clock.now, TimeZone.getDefault(), Locale.US
        )
        val reading = file.findReading()
        val content = file.read(reading)
        val planner = ImportPlanner(
            content, reading, other.importSurroundings(content), builtInNames = emptyMap(), fileName = "file.csv", now = clock.now,
            zone = TimeZone.getDefault(), locale = Locale.US
        )
        val plan = planner.plan(ImportChoices(withFuture = true, withDuplicates = true))
        assertThat(plan.isReady).isTrue()
        val import = other.saveImport(plan, reading.app)
        // An imported entry is worth what its amount is worth today. For some amounts that is too much to be stored
        val worth = expected.mapNotNull { books.worth(it.number("amount"), books.coinOf(it), books.default!!.text("code")) }
        if (worth.any { !it.isStorable() }) {
            assertThat((import.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.AMOUNT_TOO_LARGE)
            return
        }
        import.getOrThrow()

        val arrived = Books.of(other)
        arrived.requireSound()
        assertThat(arrived.entries.map { arrived.describe(it) }).containsExactlyElementsIn(expected.map { books.describe(it) })
        fun changes(books: Books, entries: List<Books.Row>) = books.wallets.map { wallet ->
            wallet["currency"] to entries.map { books.effect(it, wallet.text("id")) }.sum().plain()
        }.filter { (_, change) -> change != "0" }
        assertThat(changes(arrived, arrived.entries)).containsAtLeastElementsIn(changes(books, expected))
    }

    private suspend fun transactionsFile(): ByteArray {
        val file = ByteArrayOutputStream()
        val target = ZipExportTarget(file, CsvStyle.WITH_POINT, clock.now)
        app.exportEverything(ExportChoice(), app.exportWords, CsvStyle.WITH_POINT, target, clock.now)
        target.finish()
        return Spreadsheet.unpack(file.toByteArray()).values.first()
    }

    /** Without the wallets, which have other ids there. What only changed a balance comes back as a corrected balance. */
    private fun Books.describe(entry: Books.Row): String {
        val kind = if (entry["categoryId"] in Books.NOT_REPORTED) "balance" else entry.text("type")
        val arrived = if (entry["type"] == "TRANSFER") entry.arrived().plain() else ""
        return listOf(
            // As in the table: in the night in which the clocks go back, one hour comes twice there, and nobody can tell which one it was
            Instant.ofEpochSecond(entry.time("timestamp") / 1_000).atZone(ZoneId.systemDefault()).toLocalDateTime(), kind, entry.number("amount").plain(), coinOf(entry), arrived, shares(entry).map { it.second.plain() },
            tagsFromText(entry["tags"])
        ).joinToString(" ")
    }
}
