package com.youssefsolh.personalwallet.data.exporting

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportEverythingUseCase
import com.youssefsolh.personalwallet.domain.exporting.ExportPeriod
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.exporting.range
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.shares
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.presentation.exporting.TranslatedExportWords
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.put
import java.io.File
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The file with everything, made from a real database and opened the way a spreadsheet does. */
@RunWith(RobolectricTestRunner::class)
class ExportRoomTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val app = ExportExample(context, time)
    private val folder = File(context.cacheDir, "exports")

    private val words get() = TranslatedExportWords(context)
    private fun BigDecimal.plain() = stripTrailingZeros().toPlainString()

    @Before
    fun setUp() = runBlocking { app.fill() }

    @After
    fun tearDown() {
        app.close()
        folder.deleteRecursively()
        File(context.noBackupFilesDir, "photos").deleteRecursively()
    }

    private suspend fun export(choice: ExportChoice = ExportChoice(), onStep: (Float) -> Unit = {}): ExportedFile =
        app.exporter(words).export(choice, onStep).getOrThrow()

    private fun ExportedFile.unpack() = Spreadsheet.unpack(file.readBytes())

    private fun Map<String, ByteArray>.table(table: ExportTable): Spreadsheet =
        Spreadsheet(table.name, getValue(words.of(table) + ".csv").toString(Charsets.UTF_8), separator = ',', decimalSign = '.')

    /** What the user would type into the spreadsheet: the sums of both columns with amounts. */
    private fun Spreadsheet.changeOf(wallet: String) =
        sumWhere("Wallet", equals = wallet, sumOf = "Amount") + sumWhere("Other wallet", equals = wallet, sumOf = "Amount in other wallet")

    @Test
    fun `the amounts of every wallet and the starting balance add up to the balance the app shows`() = runBlocking<Unit> {
        val files = export().unpack()
        val transactions = files.table(ExportTable.TRANSACTIONS)
        val shown = app.allWallets()
        val rows = files.table(ExportTable.WALLETS).rows.map { it.getValue("Wallet") to it } +
            files.table(ExportTable.GOALS).rows.map { it.getValue("Savings goal") to it }

        assertThat(rows.map { it.first }).containsExactly(
            "Cash", "Bank; \"old\", main", "Cash (EUR)", "大阪 Trip", "'=Dinar", "Points", "🏖️ Holiday", "🚲 Bicycle"
        ).inOrder()
        assertThat(rows).hasSize(shown.size)
        for ((name, row) in rows) {
            val wallet = shown.single { (it.name == name.removePrefix("'") || name == "Cash (EUR)" && it.id == "cash2") && it.currency == row["Currency"] }
            val starting = BigDecimal(row.getValue("Starting balance"))
            assertWithMessage(name).that(starting).isEquivalentAccordingToCompareTo(wallet.openingBalance)
            assertWithMessage(name).that(starting + transactions.changeOf(name)).isEquivalentAccordingToCompareTo(wallet.balance)
            assertWithMessage(name).that(BigDecimal(row.getValue("Current balance"))).isEquivalentAccordingToCompareTo(wallet.balance)
        }
        // Some of them did change
        assertThat(rows.count { (name, _) -> transactions.changeOf(name).signum() != 0 }).isAtLeast(6)
    }

    @Test
    fun `with a period the balances before and after it add up as well`() = runBlocking<Unit> {
        val now = time.at("2026-06-15T12:00")
        val history = app.allTransactions()
        for (period in listOf(ExportPeriod.LAST_YEAR, ExportPeriod.THIS_YEAR)) {
            val range = checkNotNull(period.range(Periods(), now))
            val files = export(ExportChoice(period = range)).unpack()
            val transactions = files.table(ExportTable.TRANSACTIONS)
            val until = history.filter { it.timestamp <= range.end }.changesByWallet()
            assertThat(transactions.rows.size).isEqualTo(history.filter { it.timestamp in range.start..range.end }.sumOf { it.shares.size })
            assertThat(transactions.rows).isNotEmpty()

            for ((name, id) in listOf("Cash" to "cash", "Bank; \"old\", main" to "bank", "Cash (EUR)" to "cash2", "大阪 Trip" to "osaka", "Points" to "points")) {
                val row = files.table(ExportTable.WALLETS).rows.single { it["Wallet"] == name }
                val wallet = app.allWallets().single { it.id == id }
                val before = BigDecimal(row.getValue("Balance at the start of the period"))
                val after = BigDecimal(row.getValue("Balance at the end of the period"))
                assertWithMessage("$name, $period").that(before + transactions.changeOf(name)).isEquivalentAccordingToCompareTo(after)
                assertWithMessage("$name, $period").that(after)
                    .isEquivalentAccordingToCompareTo(wallet.openingBalance + (until[id] ?: BigDecimal.ZERO))
            }
        }
    }

    @Test
    fun `every part of a transaction has one row, and nothing of what was deleted, replaced or is somebody else's`() = runBlocking<Unit> {
        val exported = export()
        val files = exported.unpack()
        val transactions = files.table(ExportTable.TRANSACTIONS)
        val history = app.allTransactions()
        val count = history.sumOf { it.shares.size }
        assertThat(count).isGreaterThan(history.size)
        assertThat(transactions.rows).hasSize(count)
        assertThat(exported.summary.rows[ExportTable.TRANSACTIONS]).isEqualTo(count)
        assertThat(transactions.rows.map { it.getValue("Date") + it.getValue("Time") }).isInOrder()

        // The codes of some transactions are random, and can have any three digits in them
        val code = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
        val text = files.values.joinToString("\n") { it.toString(Charsets.UTF_8) }.replace(code, "")
        for (word in listOf(ExportExample.SECRET, "Deleted again", "Goes with its wallet", "666")) assertThat(text).doesNotContain(word)
        // The wallet is gone and so are its expenses, but the transfer from it is a part of another wallet's history
        assertThat(files.table(ExportTable.WALLETS).rows.map { it["Wallet"] }).doesNotContain("Old account")
        val transfer = transactions.rows.single { it["Description"] == "Before it was closed" }
        assertThat(listOf("Wallet", "Amount", "Other wallet", "Amount in other wallet").map(transfer::getValue))
            .containsExactly("Cash", "40.00", "Old account", "-40.00").inOrder()
        // So is the goal that was deleted, and the one that was finished
        assertThat(transactions.rows.map { it["Other wallet"] }).containsAtLeast("🎸 Guitar", "🚲 Bicycle")
        assertThat(files.table(ExportTable.GOALS).rows.map { it["Savings goal"] to it["Finished"] })
            .containsExactly("🏖️ Holiday" to "No", "🚲 Bicycle" to "Yes")
        // A category that was deleted keeps its name in the history as well
        assertThat(transactions.rows.map { it["Category"] }).contains("Cigars")
        assertThat(files.table(ExportTable.CATEGORIES).rows.map { it["Category"] }).doesNotContain("Cigars")
    }

    @Test
    fun `one kind of transaction adds up to what the app's reports say`() = runBlocking<Unit> {
        val transactions = export().unpack().table(ExportTable.TRANSACTIONS)
        val counted = app.allTransactions().filter { it.type != TransactionType.TRANSFER && it.categoryId !in SystemCategories.notInReports }
        for ((type, word) in listOf(TransactionType.INCOME to "Income", TransactionType.EXPENSE to "Expense")) {
            for (currency in listOf("USD", "EUR", "JPY", "KWD", "PTS")) {
                val expected = counted.filter { it.type == type && it.originalCurrency == currency }.fold(BigDecimal.ZERO) { sum, entry -> sum + entry.amount }
                val sum = transactions.rows.filter { it["Type"] == word && it["Currency"] == currency }
                    .fold(BigDecimal.ZERO) { all, row -> all + transactions.number(row, "Amount") }
                assertWithMessage("$word $currency").that(sum.abs()).isEquivalentAccordingToCompareTo(expected)
            }
        }
    }

    @Test
    fun `texts come out as they were typed, and a transfer has both amounts`() = runBlocking<Unit> {
        val rows = export().unpack().table(ExportTable.TRANSACTIONS).rows
        fun row(description: String) = rows.single { it["Description"] == description }
        assertThat(row("Milk; \"fresh\", and eggs").values).containsExactly(
            "2025-02-28", "23:59:00", "Expense", "Cash", "-12.50", "USD", "Groceries", "", "Milk; \"fresh\", and eggs", "", "", "", "-12.50", "USD", "", "", "t01"
        ).inOrder()
        assertThat(row("March\nand a bonus")["Amount"]).isEqualTo("1800.00")
        assertThat(row("'=SUM(A1:A9)")["Category"] to row("'=SUM(A1:A9)")["Subcategory"]).isEqualTo("Bakery" to "Bread, rolls")
        assertThat(row("旅行 🍜").values).containsExactly(
            "2025-06-30", "17:45:00", "Transfer", "Bank; \"old\", main", "-250.00", "EUR", "Transfer", "", "旅行 🍜", "大阪 Trip", "41230", "JPY", "-312.50", "USD", "",
            "Holiday 2027", "t06"
        ).inOrder()
        assertThat(row("Until Friday")["Category"]).isEqualTo("Debt")
        assertThat(rows.count { it["Category"] == "Debt, settled" } to rows.count { it["Category"] == "Debt settlement" }).isEqualTo(1 to 1)
        // Yen are written without decimals and dinars with three
        assertThat(row("قهوة، شاي")["Amount"]).isEqualTo("-1.125")
        // Recorded in the currency that was the default one on that day; points have no rate
        assertThat(row("After the default currency has changed")["Default currency"]).isEqualTo("EUR")
        assertThat(row("After the default currency has changed")["Amount in default currency"]).isEqualTo("-0.32")
        assertThat(row("Old books")["Amount in default currency"]).isEmpty()
    }

    @Test
    fun `the other tables hold what the app has`() = runBlocking<Unit> {
        val files = export().unpack()
        assertThat(files.keys).containsExactly(
            "Transactions.csv", "Wallets.csv", "Savings goals.csv", "Budgets.csv", "Bills and recurring.csv", "Debts.csv", "Debt payments.csv",
            "Categories.csv", "Currencies.csv", "Read me.txt"
        ).inOrder()
        assertThat(files.table(ExportTable.BUDGETS).rows.map { listOf(it["Category"], it["Subcategory"], it["Limit"], it["Currency"], it["Period"]) }).containsExactly(
            listOf("Groceries", "", "250.00", "EUR", "Month"), listOf("All spending", "", "300.00", "EUR", "Week"),
            listOf("Transportation", "'+Chilli", "40.00", "USD", "Two weeks")
        )
        assertThat(files.table(ExportTable.RECURRING).rows.map { listOf(it["Description"], it["Wallet"], it["Amount"], it["Other wallet"], it["Next date"], it["Paused"]) })
            .containsExactly(
                listOf("Rent", "Bank; \"old\", main", "-700.25", "", "2026-12-31", "No"), listOf("", "Bank; \"old\", main", "1800.00", "", "2026-12-31", "No"),
                listOf("Aside", "Bank; \"old\", main", "-50.00", "🏖️ Holiday", "2026-12-31", "Yes")
            )
        assertThat(files.table(ExportTable.DEBTS).rows.map { listOf(it["Person"], it["Type"], it["Amount"], it["Paid back"], it["Still open"], it["Wallet"]) })
            .containsExactly(
                listOf("Sam", "I lent", "50.00", "25.00", "25.00", "Bank; \"old\", main"), listOf("Kim", "I borrowed", "7.000", "7.000", "0.000", "'=Dinar"),
                listOf("Alex", "I borrowed", "12.00", "0.00", "12.00", "")
            ).inOrder()
        assertThat(files.table(ExportTable.DEBT_PAYMENTS).rows.map { listOf(it["Person"], it["Date"], it["Amount"], it["Wallet"]) }).containsExactly(
            listOf("Sam", "2026-02-14", "20.50", "Cash (EUR)"), listOf("Sam", "2026-02-20", "4.50", ""), listOf("Kim", "2026-03-30", "7.000", "'=Dinar")
        ).inOrder()
        val categories = files.table(ExportTable.CATEGORIES).rows.map { listOf(it["Category"], it["Subcategory"], it["Type"]) }
        assertThat(categories).containsAtLeast(
            listOf("Bakery", "", "Expense"), listOf("Bakery", "Bread, rolls", "Expense"), listOf("Transportation", "'+Chilli", "Expense"), listOf("Flea market", "", "Income")
        )
        assertThat(categories.map { it[0] }).containsNoneOf("Balance adjustment", "Money lent", "Transfer")
        assertThat(files.table(ExportTable.CURRENCIES).rows.map { listOf(it["Code"], it["Exchange rate"], it["Default currency"]) }).containsExactly(
            listOf("EUR", "1", "Yes"), listOf("JPY", "187.50", "No"), listOf("KWD", "0.38375", "No"), listOf("PTS", "", "No"), listOf("USD", "1.25", "No")
        ).inOrder()
    }

    @Test
    fun `a file about one wallet says nothing about the others`() = runBlocking<Unit> {
        val files = export(ExportChoice(walletIds = setOf("cash2"))).unpack()
        val transactions = files.table(ExportTable.TRANSACTIONS)
        // Seen from this wallet, so a sum over one column is enough
        assertThat(transactions.rows.map { it["Wallet"] }.toSet()).containsExactly("Cash (EUR)")
        val wallet = files.table(ExportTable.WALLETS).rows.single()
        assertThat(BigDecimal(wallet.getValue("Starting balance")) + transactions.sumWhere("Wallet", "Cash (EUR)", "Amount"))
            .isEquivalentAccordingToCompareTo(app.allWallets().single { it.id == "cash2" }.balance)
        assertThat(files).doesNotContainKey("Budgets.csv")
        assertThat(files.table(ExportTable.GOALS).rows).isEmpty()
        assertThat(files.table(ExportTable.DEBTS).rows.map { it["Person"] }).containsExactly("Sam")
        assertThat(files.table(ExportTable.RECURRING).rows).isEmpty()
        assertThat(files.table(ExportTable.CATEGORIES).rows).isEmpty()
        assertThat(files.getValue("Read me.txt").toString(Charsets.UTF_8)).contains("Only about: Cash (EUR).")
    }

    @Test
    fun `photos lie in a folder of their own as pictures, and the table names them`() = runBlocking<Unit> {
        suspend fun attach(photo: Attachment) = app.database.attachmentDao().insert(photo.toEntity("alex"))
        val receipt = "a picture".toByteArray()
        attach(app.photoStore.put(receipt, "t01"))
        attach(app.photoStore.put("another".toByteArray(), "t01"))
        attach(app.photoStore.put("a contract".toByteArray(), "d1"))
        // One of a deleted entry, one whose file is not here, and one that does not fit its key
        attach(app.photoStore.put("deleted".toByteArray(), "t14"))
        attach(app.photoStore.put("lost".toByteArray(), "t02").also { app.photoStore.delete(it.fileName) })
        attach(app.photoStore.put("damaged".toByteArray(), "t03").copy(checksum = "something else"))

        val exported = export(ExportChoice(withPhotos = true))
        val files = exported.unpack()
        assertThat(files.filterKeys { it.startsWith("Photos/") }.mapValues { it.value.toString(Charsets.UTF_8) }).containsExactly(
            "Photos/2025-02-28 Milk fresh and eggs.jpg", "a picture", "Photos/2025-02-28 Milk fresh and eggs 2.jpg", "another",
            "Photos/2026-02-01 Sam Concert front row.jpg", "a contract"
        )
        assertThat(exported.summary.photoCount to exported.summary.missingPhotoCount).isEqualTo(3 to 2)
        // The table still tells which entries had one
        assertThat(files.table(ExportTable.TRANSACTIONS).rows.mapNotNull { it["Photos"]?.ifEmpty { null } }).containsExactly(
            "2025-02-28 Milk fresh and eggs.jpg, 2025-02-28 Milk fresh and eggs 2.jpg", "2025-03-01 =SUM(A1 A9).jpg", "2025-03-09 March and a bonus.jpg"
        )
        assertThat(files.table(ExportTable.DEBTS).rows.map { it["Photos"] }).containsExactly("2026-02-01 Sam Concert front row.jpg", "", "").inOrder()
        val text = files.getValue("Read me.txt").toString(Charsets.UTF_8)
        assertThat(text).contains("The folder “Photos” has the pictures.")
        assertThat(text).contains("Photos that couldn't be included: 2.")

        // Without the switch nothing is said about photos
        val without = export().unpack()
        assertThat(without.keys.filter { it.endsWith(".jpg") }).isEmpty()
        assertThat(without.table(ExportTable.TRANSACTIONS).headings).doesNotContain("Photos")
    }

    @Test
    fun `where decimals follow a comma the columns are separated by semicolons`() = runBlocking<Unit> {
        Locale.setDefault(Locale.forLanguageTag("es-ES"))
        val files = export().unpack()
        val transactions = Spreadsheet("Transactions", files.getValue("Transactions.csv").toString(Charsets.UTF_8), separator = ';', decimalSign = ',')
        val wallets = Spreadsheet("Wallets", files.getValue("Wallets.csv").toString(Charsets.UTF_8), separator = ';', decimalSign = ',')
        val cash = wallets.rows.single { it["Wallet"] == "Cash" }
        assertThat(wallets.number(cash, "Starting balance") + transactions.changeOf("Cash"))
            .isEquivalentAccordingToCompareTo(app.allWallets().single { it.id == "cash" }.balance)
        assertThat(transactions.rows.first()["Amount"]).isEqualTo("-12,50")
        assertThat(files.getValue("Read me.txt").toString(Charsets.UTF_8)).contains("“;” separates the columns, “,” comes before the decimals")
    }

    @Test
    fun `in an app without anything the tables are empty and not missing`() = runBlocking<Unit> {
        val empty = ExportExample(context, time)
        try {
            val files = empty.exporter(words).export(ExportChoice()) {}.getOrThrow().unpack()
            assertThat(files).hasSize(ExportTable.entries.filterNot { it.isOnlyForUsers }.size + 1)
            for (table in ExportTable.entries.filterNot { it.isOnlyForUsers }) assertWithMessage(table.name).that(files.table(table).rows).isEmpty()
        } finally {
            empty.close()
        }
    }

    private suspend fun addMany(count: Int) {
        val start = time.at("2000-01-01")
        (0 until count).chunked(1_000).forEach { numbers ->
            app.database.importDao().insertTransactions(
                numbers.map { number ->
                    Transaction(
                        id = "many $number", amount = BigDecimal(number % 900 + 100).movePointLeft(2), type = TransactionType.EXPENSE,
                        description = "Entry number $number", categoryId = "expense_food", fromWalletId = "cash", toWalletId = null,
                        // Several at the same moment, as an import can bring them
                        timestamp = start + number / 3 * 60_000L
                    ).toEntity("alex")
                }
            )
        }
    }

    @Test(timeout = 180_000)
    fun `a hundred thousand transactions all arrive, each once`() = runBlocking<Unit> {
        addMany(100_000)
        val steps = ArrayList<Float>()
        val began = System.nanoTime()
        val exported = export(onStep = steps::add)
        println("100,000 transactions exported in ${(System.nanoTime() - began) / 1_000_000} ms, ${exported.file.length() / 1024} KB")
        assertThat(steps).isInOrder()
        assertThat(steps.size).isAtLeast(100_000 / ExportEverythingUseCase.PAGE)

        val rows = exported.unpack().table(ExportTable.TRANSACTIONS).rows
        assertThat(rows.size).isEqualTo(app.allTransactions().sumOf { it.shares.size })
        val numbers = rows.mapNotNull { it.getValue("Description").removePrefix("Entry number ").toIntOrNull() }
        assertThat(numbers).hasSize(100_000)
        assertThat(numbers.toSet()).hasSize(100_000)
    }

    @Test
    fun `cancelled, it leaves nothing behind, and the app goes on working`() = runBlocking<Unit> {
        addMany(5_000)
        lateinit var job: Job
        job = launch(Dispatchers.Default) { export(onStep = { step -> if (step > 0.3f) job.cancel() }) }
        job.join()
        assertThat(job.isCancelled).isTrue()
        assertThat(folder.walk().filter { it.isFile }.toList()).isEmpty()
        assertThat(folder.list().orEmpty()).isEmpty()

        // The database is free again
        assertThat(app.wallets.getWalletById("cash")).isNotNull()
        assertThat(export().file.length()).isGreaterThan(0L)
    }
}
