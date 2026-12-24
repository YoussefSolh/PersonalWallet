package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.NOW
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.utc
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/** Files made to break the app or to keep it busy. They end in a result or a message, and soon. */
class DifficultFilesTest {

    /** Goes all the way to the preview, as the app does. Null when the file was refused with a message. */
    private fun import(bytes: ByteArray): ImportPlan? = try {
        val file = OpenedFile.open(bytes, null, emptyList(), NOW, utc, Locale.US)
        val reading = file.findReading()
        file.sample(reading)
        if (reading.isComplete) {
            val content = file.read(reading)
            ImportPlanner(
                content, reading, ImportSurroundings(emptyList(), DefaultCategories.getDefaultCategories(), emptyList(), emptyList()),
                ImportSamples.builtInNames, "file.csv", NOW, utc
            ).plan(ImportChoices())
        } else {
            null
        }
    } catch (e: ImportException) {
        null
    }

    private val headers = listOf(
        "Date,Type,Amount,Category,Description,Wallet",
        "DATE,TYPE,FROM ACCOUNT,TO ACCOUNT / TO CATEGORY,AMOUNT,CURRENCY,AMOUNT 2,CURRENCY 2,TAGS,NOTES",
        "account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective",
        "date,account,category,amount,currency,converted amount,currency,description",
        "Split transaction,Date,Payee,Income,Expense,Category,Notes,Account",
        "Date,Text,Amount"
    )

    @Test(timeout = 60_000)
    fun `cells full of the same sign do not take long`() {
        val fillers = listOf(" ", "\t", "\r", " (", "(", "[", "'", ";'", "' ", "-", "0", "1,", ".", "→ ", "\u0301", "\uFDFA", "\u200F", "😀")
        for (header in headers) {
            for (filler in fillers) {
                val cell = "\"x" + filler.repeat(19_000 / filler.length) + "\nx\""
                val names = header.split(',')
                val row = names.joinToString(",") { name ->
                    when {
                        name.equals("date", ignoreCase = true) -> "2026-01-05"
                        name.startsWith("amount", ignoreCase = true) || name == "Expense" -> "-1"
                        else -> cell
                    }
                }
                import((header + "\n" + (row + "\n").repeat(3) + cell + "," + cell + "\n").toByteArray())
            }
        }
    }

    @Test(timeout = 60_000)
    fun `long cells above the table do not take long`() {
        val cell = "(".repeat(19_000)
        import((List(40) { List(20) { cell }.joinToString(",") }.joinToString("\n") + "\nDate,Text,Amount\n2026-01-05,x,-1\n").toByteArray())
    }

    @Test(timeout = 60_000)
    fun `whatever is in a file, the app gets to an end`() {
        val random = Random(2)
        val pieces = listOf(
            ",", ";", "\t", "|", "\n", "\r\n", "\"", "'", "2026-01-05", "05/01/2026", "Jan 5", "-12.50", "1,5", "1.234,50", "9999999999999999999", "1E400",
            "Date", "Amount", "Type", "Wallet", "Transfer", "Income", "To 'x'", "EUR", "$", "\u0000", "\uFEFF", "é", "ل", "д", "余额", "😀", " ", "=", "-", "NaN"
        )
        repeat(3_000) { round ->
            val text = (0 until random.nextInt(1, 200)).joinToString("") { pieces[random.nextInt(pieces.size)] }
            val start = if (round % 2 == 0) headers[round % headers.size] + "\n" else ""
            val charset = listOf(Charsets.UTF_8, Charsets.UTF_16, Charsets.UTF_16LE, Charsets.ISO_8859_1)[round % 4]
            import((start + text).toByteArray(charset))
            import(random.nextBytes(random.nextInt(1, 300)))
        }
    }

    @Test(timeout = 60_000)
    fun `twenty megabytes of anything end soon`() {
        fun file(row: String) = ("Date,Text,Amount\n" + row.repeat(ImportLimits.MAX_BYTES / row.length - 1)).toByteArray()
        assertThat(import(file("2026-01-05,Tea,-1\n"))).isNull()
        assertThat(import(file("2026-01-05," + "Tea ".repeat(100) + ",-1\n"))?.expenseCount).isAtLeast(50_000)
        import(file(","))
        import(file("\""))
        import(file("\n"))
        import(file("2026-01-05"))
    }
}
