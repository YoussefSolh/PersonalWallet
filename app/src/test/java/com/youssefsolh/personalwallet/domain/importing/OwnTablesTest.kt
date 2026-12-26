package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.finder
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.lines
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.read
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/** The tables this app writes itself. Whole exports are read back in ExportAndImportTest. */
class OwnTablesTest {

    /** Unit tests run in the folder of the app module. */
    private val languages: Map<String, Map<String, String>> =
        File("src/main/res").listFiles { file -> File(file, "strings_export.xml").exists() }.orEmpty().associate { folder ->
            folder.name to listOf("strings.xml", "strings_export.xml", "strings_split.xml", "strings_photos.xml", "strings_tags.xml", "strings_export_records.xml").flatMap { name ->
                Regex("<string name=\"(\\w+)\">(.*?)</string>").findAll(File(folder, name).readText())
                    .map { it.groupValues[1] to it.groupValues[2].replace("\\'", "'") }
            }.toMap()
        }

    private val columns = listOf(
        "date" to ImportField.DATE, "time" to ImportField.TIME, "type" to ImportField.TYPE, "wallet" to ImportField.WALLET,
        "amount" to ImportField.AMOUNT, "currency" to ImportField.CURRENCY, "category" to ImportField.CATEGORY,
        "subcategory" to ImportField.SUBCATEGORY, "description" to ImportField.DESCRIPTION, "other_wallet" to ImportField.OTHER_WALLET,
        "other_amount" to ImportField.OTHER_AMOUNT, "other_currency" to ImportField.OTHER_CURRENCY, "in_default" to null,
        "default_currency" to null, "part_note" to ImportField.PART_NOTE, "tags" to ImportField.TAGS, "id" to ImportField.ENTRY_ID,
        "paid_for_all" to ImportField.PAID_FOR_ALL
    )
    private val inShortTable = setOf("date", "type", "wallet", "amount", "currency", "category", "subcategory", "description", "tags")

    private fun fields(header: List<String>): Pair<SourceApp?, Map<ImportField, Int>?> {
        val folded = header.map { ColumnNames.fold(it) }
        val format = KnownFormats.find(folded)
        return format?.app to format?.columns(folded)
    }

    @Test
    fun `the names of the columns are known in every language`() {
        assertThat(languages).hasSize(10)
        for ((language, texts) in languages) {
            for (isShort in listOf(false, true)) {
                val shown = columns.filter { !isShort || it.first in inShortTable }
                val header = shown.map { texts.getValue("export_column_" + it.first) }
                val expected = shown.withIndex().mapNotNull { (index, column) -> column.second?.let { it to index } }.toMap()
                assertWithMessage("$language: a new name has to go into OwnTables.kt").that(fields(header)).isEqualTo(SourceApp.THIS_APP to expected)
            }
            // With the photos there is one column more, and some may delete the last ones
            val header = columns.map { texts.getValue("export_column_" + it.first) } + texts.getValue("photos_title")
            assertWithMessage(language).that(fields(header).first).isEqualTo(SourceApp.THIS_APP)
            assertWithMessage(language).that(fields(header.take(11)).first).isEqualTo(SourceApp.THIS_APP)
        }
    }

    @Test
    fun `a short table from before there were tags is known too`() {
        for ((language, texts) in languages) {
            val header = columns.filter { it.first in inShortTable - "tags" }.map { texts.getValue("export_column_" + it.first) }
            assertWithMessage(language).that(fields(header).first).isEqualTo(SourceApp.THIS_APP)
        }
    }

    @Test
    fun `the word for debts is known in every language`() {
        for ((language, texts) in languages) {
            val header = columns.map { ColumnNames.fold(texts.getValue("export_column_" + it.first)) }
            val words = checkNotNull(KnownFormats.find(header)).typeWords
            assertWithMessage(language).that(words[texts.getValue("transaction_debt_open")]).isEqualTo(RowKind.BALANCE)
        }
    }

    @Test
    fun `a file with these transactions is told by its first line`() {
        fun isOwn(text: String) = OwnTables.isTransactions(text.toByteArray())
        for ((language, texts) in languages) {
            val names = columns.map { texts.getValue("export_column_" + it.first) }
            for (separator in listOf(",", ";")) {
                assertWithMessage(language).that(isOwn("\uFEFF" + names.joinToString(separator) + "\r\n")).isTrue()
            }
            assertWithMessage(language).that(isOwn(names.take(2).joinToString(",") + "\r\n")).isFalse()
        }
        assertThat(isOwn("")).isFalse()
        assertThat(isOwn("\n")).isFalse()
        assertThat(isOwn("Date,Amount")).isFalse()
        assertThat(isOwn("x".repeat(100_000) + "\n")).isFalse()
    }

    private val header = "Date,Time,Type,Wallet,Amount,Currency,Category,Subcategory,Description,Other wallet,Amount in other wallet,Currency of other wallet"

    @Test
    fun `every kind of row`() {
        val content = read(
            CsvTable.read(
                """
                $header
                2026-03-01,10:00:00,Expense,Cash,-12.50,USD,Car,Fuel,"Tank, ""full"" again",,,
                2026-03-02,10:00:00,Income,Bank,1800.00,EUR,Salary,,,,,
                2026-03-03,10:00:00,Transfer,Cash,-50.00,USD,Transfer,,Into the bank,Bank,46.20,EUR
                2026-03-04,10:00:00,Transfer,Bank,20.00,EUR,Transfer,,,Old account,-20.00,EUR
                2026-03-05,10:00:00,Transfer,Bank,3.10,EUR,Transfer,,,Old account,-1.000,KWD
                2026-03-06,10:00:00,Balance adjustment,Cash,-3.00,USD,Balance adjustment,,,,,
                2026-03-07,10:00:00,Debt,Cash,7.00,USD,Money borrowed,,Sam,,,
                2026-03-08,10:00:00,Expense,'=Main,-1.00,USD,Food,Food,'=1+1,,,
                """.trimIndent()
            )
        )
        assertThat(lines(content)).containsExactly(
            "2026-03-01 10:00 EXPENSE 12.50 USD Cash | Car > Fuel | Tank, \"full\" again",
            "2026-03-02 10:00 INCOME 1800.00 EUR Bank | Salary",
            "2026-03-03 10:00 TRANSFER 50.00 USD Cash -> Bank 46.20 EUR | Into the bank",
            // Seen from the wallet that the money reached
            "2026-03-04 10:00 TRANSFER 20.00 EUR Old account -> Bank",
            "2026-03-05 10:00 TRANSFER 1.000 KWD Old account -> Bank 3.10 EUR",
            "2026-03-06 10:00 BALANCE_DOWN 3.00 USD Cash",
            "2026-03-07 10:00 BALANCE_UP 7.00 USD Cash | Sam",
            "2026-03-08 10:00 EXPENSE 1.00 USD =Main | Food > Food | =1+1"
        ).inOrder()
        assertThat(content.unreadableCount).isEqualTo(0)
    }

    @Test
    fun `an expense without a wallet was paid by somebody else`() {
        val content = read(
            CsvTable.read(
                """
                $header,Transaction code,Paid for everyone
                2026-03-01,10:00:00,Expense,,-10.00,EUR,Food,,Dinner,,,,a,60.00
                2026-03-01,10:00:00,Expense,,-5.00,EUR,Drinks,,Dinner,,,,a,
                2026-03-02,10:00:00,Expense,Cash,-15.00,EUR,Food,,Lunch,,,,b,30.00
                """.trimIndent()
            )
        )
        val (dinner, lunch) = content.entries
        assertThat(dinner.isPaidByOthers).isTrue()
        assertThat(dinner.amount).isEqualTo(BigDecimal("15.00"))
        assertThat(dinner.sharedTotal).isEqualTo(BigDecimal("60.00"))
        assertThat(dinner.wallet.currency).isEqualTo("EUR")
        assertThat(lunch.isPaidByOthers).isFalse()
        assertThat(lunch.amount).isEqualTo(BigDecimal("15.00"))
    }

    @Test
    fun `an amount with three decimals leaves no doubt, with a point and with a comma`() {
        for ((separator, sign) in listOf("," to ".", ";" to ",")) {
            val table = CsvTable.read(
                header.replace(",", separator) + "\n" + listOf("1${sign}500", "12${sign}250").joinToString("\n") { amount ->
                    listOf("2026-03-01", "10:00:00", "Income", "Main", amount, "KWD", "Salary", "", "", "", "", "").joinToString(separator)
                }
            )
            val reading = finder(table).find()
            assertThat(reading.isSure).isTrue()
            assertThat(read(table, reading).entries.map { it.amount.toPlainString() }).containsExactly("1.500", "12.250").inOrder()
        }
    }

    @Test
    fun `nothing is rounded, and a transfer may be worth nothing in the other currency`() {
        val content = read(
            CsvTable.read(
                "$header\n2026-03-01,10:00:00,Expense,Cash,-1.255,USD,,,,,,\n2026-03-02,10:00:00,Transfer,Hanoi,-50,VND,Transfer,,,Cash,0.00,USD\n"
            )
        )
        assertThat(lines(content)).containsExactly(
            "2026-03-01 10:00 EXPENSE 1.255 USD Cash", "2026-03-02 10:00 TRANSFER 50 VND Hanoi -> Cash 0.00 USD"
        ).inOrder()
    }

    @Test
    fun `transfers in the short table of one wallet only change its balance`() {
        val content = read(
            CsvTable.read(
                """
                Date,Type,Wallet,Amount,Currency,Category,Subcategory,Description
                2026-03-03,Transfer,Cash,-50.00,USD,Transfer,,Into the bank
                2026-03-02,Transfer,Cash,20.00,USD,Transfer,,
                2026-03-01,Expense,Cash,-5.00,USD,Food & dining,,
                """.trimIndent()
            )
        )
        assertThat(lines(content)).containsExactly(
            "2026-03-03 BALANCE_DOWN 50.00 USD Cash | Into the bank", "2026-03-02 BALANCE_UP 20.00 USD Cash", "2026-03-01 EXPENSE 5.00 USD Cash | Food & dining"
        ).inOrder()
    }

    @Test
    fun `rows of one transaction become its parts, as long as they stand together`() {
        val content = read(
            CsvTable.read(
                """
                $header,Note on the part,Transaction code
                2026-03-01,10:00:00,Expense,Cash,-40.00,USD,Food,,Market,,,,,a
                2026-03-01,10:00:00,Expense,Cash,-15.00,USD,Home,Garden,Market,,,,'=Soil,a
                2026-03-01,10:00:00,Expense,Cash,-7.00,USD,Food,,Snack,,,,,b
                2026-03-01,10:00:00,Income,Cash,3.00,USD,Refund,,,,,,,b
                2026-03-01,10:00:00,Expense,Cash,-40.00,USD,Food,,Market,,,,,a
                """.trimIndent()
            )
        )
        assertThat(content.unreadableCount).isEqualTo(0)
        assertThat(content.entries.map { it.amount.toPlainString() }).containsExactly("55.00", "7.00", "3.00", "40.00").inOrder()
        assertThat(content.entries.first().parts).containsExactly(
            FilePart(FileCategory("Food"), BigDecimal("40.00")), FilePart(FileCategory("Garden", "Home"), BigDecimal("15.00"), "=Soil")
        ).inOrder()
        assertThat(content.entries.drop(1).flatMap { it.parts }).isEmpty()
    }
}
