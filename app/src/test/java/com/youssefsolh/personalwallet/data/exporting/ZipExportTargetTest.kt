package com.youssefsolh.personalwallet.data.exporting

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

class ZipExportTargetTest {

    // 15 Mar 2026 10:30:05 UTC. An archive knows even seconds only
    private val moment = 1_773_570_604_000L

    private fun write(block: suspend (ZipExportTarget) -> Unit): ByteArray = runBlocking {
        ByteArrayOutputStream().also { out -> ZipExportTarget(out, CsvStyle.WITH_POINT, moment).also { block(it) }.finish() }.toByteArray()
    }

    private fun entries(archive: ByteArray): List<ZipEntry> = ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
        generateSequence { zip.nextEntry?.also { zip.readBytes() } }.toList()
    }

    @Test
    fun `tables and texts are files with names in any language`() {
        val archive = write { target ->
            target.addTable("المعاملات", listOf("التاريخ", "المبلغ")) { addRow -> addRow(listOf(ExportCell.Text("a"), ExportCell.Text("b"))) }
            target.addText("使用说明", "one\ntwo")
        }
        val files = Spreadsheet.unpack(archive).mapValues { it.value.toString(Charsets.UTF_8) }
        assertThat(files).containsExactly("المعاملات.csv", "\uFEFFالتاريخ,المبلغ\r\na,b\r\n", "使用说明.txt", "\uFEFFone\r\ntwo")
        assertThat(entries(archive).map { it.time }.toSet()).containsExactly(moment)
    }

    @Test
    fun `the archive says that its names are in UTF-8`() {
        val archive = write { it.addText("使用说明", "x") }
        // The flags of the first file, in the seventh and eighth byte. Bit 11 is for UTF-8
        assertThat(archive[7].toInt() and 0x08).isEqualTo(0x08)
    }

    @Test
    fun `pictures lie in their folder as they are`() {
        val picture = ByteArray(5_000) { (it * 31).toByte() }
        val archive = write { target ->
            target.addPicture("Photos", "2026-03-15 Lunch.jpg", picture)
            target.addText("Read me", "x")
        }
        assertThat(entries(archive).first().method).isEqualTo(ZipEntry.STORED)
        assertThat(Spreadsheet.unpack(archive).getValue("Photos/2026-03-15 Lunch.jpg")).isEqualTo(picture)
        assertThat(Spreadsheet.unpack(archive).keys).containsExactly("Photos/2026-03-15 Lunch.jpg", "Read me.txt").inOrder()
    }
}
