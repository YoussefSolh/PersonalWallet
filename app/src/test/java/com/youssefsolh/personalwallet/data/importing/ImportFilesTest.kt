package com.youssefsolh.personalwallet.data.importing

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.exporting.ZipExportTarget
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import com.youssefsolh.personalwallet.domain.importing.FileText
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportLimits
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class ImportFilesTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val address = Uri.parse("content://files/picked")
    private var openedCount = 0
    private var readBytes = 0L

    private fun read(file: ByteArray): Result<PickedFile> = runBlocking {
        openedCount = 0
        readBytes = 0
        shadowOf(context.contentResolver).registerInputStreamSupplier(address) {
            openedCount++
            object : FilterInputStream(ByteArrayInputStream(file)) {
                override fun read(target: ByteArray, offset: Int, length: Int): Int = super.read(target, offset, length).also { readBytes += it }
            }
        }
        ImportFiles(context).read(address)
    }

    private fun archive(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((name, content) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
            }
        }
    }.toByteArray()

    private val headings = listOf("Date", "Time", "Type", "Wallet", "Amount", "Currency", "Other wallet", "Amount in other wallet")

    @Test
    fun `a file is read once and as it is`() {
        val file = "Date,Amount\n2026-03-01,-5\n".repeat(10_000).toByteArray()
        assertThat(read(file).getOrThrow().bytes).isEqualTo(file)
        assertThat(openedCount).isEqualTo(1)
        for (short in listOf("", "P", "PK", "PK\u0003")) assertThat(read(short.toByteArray()).getOrThrow().bytes).isEqualTo(short.toByteArray())
    }

    @Test
    fun `of the file with everything only the transactions are read, not the photos behind them`() {
        val out = ByteArrayOutputStream()
        runBlocking {
            ZipExportTarget(out, CsvStyle.WITH_POINT, time = 1_773_570_604_000L).apply {
                addTable("Transactions", headings) { addRow -> addRow(headings.map { ExportCell.Text(it.lowercase()) }) }
                addTable("Wallets", listOf("Wallet")) {}
                // Larger than a table may be
                addPicture("Photos", "2026-03-15 Lunch.jpg", Random(1).nextBytes(ImportLimits.MAX_BYTES + 1))
                finish()
            }
        }
        val table = read(out.toByteArray()).getOrThrow().bytes.toString(Charsets.UTF_8)
        assertThat(table).isEqualTo("\uFEFF${headings.joinToString(",")}\r\n${headings.joinToString(",").lowercase()}\r\n")
        assertThat(readBytes).isLessThan(100_000L)
    }

    @Test
    fun `any other archive is handed on, so that the user is told what it is`() {
        val several = archive("account 1.csv" to "Date,Amount\n2026-03-01,-5\n", "account 2.csv" to "Date,Amount\n2026-03-01,-7\n")
        val archives = mapOf(
            several to ImportFailure.NOT_A_TABLE,
            archive("[Content_Types].xml" to "<x/>", "xl/workbook.xml" to "<x/>") to ImportFailure.SPREADSHEET,
            archive("backup.json" to "{}", "photos/a.photo" to "x") to ImportFailure.OWN_BACKUP,
            // One that was cut short
            several.copyOf(20) to ImportFailure.NOT_A_TABLE
        )
        for ((file, failure) in archives) {
            val bytes = read(file).getOrThrow().bytes
            assertWithMessage("$failure").that(bytes).isEqualTo(file)
            val refused = runCatching { FileText.decode(bytes) }.exceptionOrNull() as ImportException
            assertThat(refused.failure).isEqualTo(failure)
        }
    }

    @Test
    fun `a file that is too large is refused before all of it is in memory`() {
        val failure = read(ByteArray(ImportLimits.MAX_BYTES * 2) { 'a'.code.toByte() }).exceptionOrNull() as ImportException
        assertThat(failure.failure).isEqualTo(ImportFailure.TOO_LARGE)
        assertThat(readBytes).isLessThan(ImportLimits.MAX_BYTES + 1_000_000L)
    }
}
