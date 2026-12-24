package com.youssefsolh.personalwallet.data.exporting

import com.youssefsolh.personalwallet.data.util.CsvFormat
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import com.youssefsolh.personalwallet.domain.exporting.ExportTarget
import java.io.OutputStream
import java.io.Writer
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A ZIP archive with a CSV file for each table. The names of the files are in the user's language;
 * the archive says itself that they are in UTF-8.
 */
class ZipExportTarget(
    out: OutputStream,
    private val style: CsvStyle,
    /** What the files in the archive have for their time. */
    private val time: Long
) : ExportTarget {

    private val zip = ZipOutputStream(out)

    override suspend fun addTable(name: String, headings: List<String>, write: suspend (addRow: (List<ExportCell>) -> Unit) -> Unit) =
        addFile("$name.csv") { writer ->
            val table = CsvTableWriter(writer, style)
            table.addHeadings(headings)
            write(table::addRow)
        }

    override suspend fun addText(name: String, text: String) = addFile("$name.txt") { writer ->
        // Simple editors on Windows need both to show a text as it is meant
        writer.append(CsvFormat.BYTE_ORDER_MARK).append(text.replace("\n", "\r\n"))
    }

    /** A JPEG file does not get any smaller, so it goes in as it is. */
    override suspend fun addPicture(folder: String, name: String, picture: ByteArray) {
        zip.putNextEntry(
            entry("$folder/$name").apply {
                method = ZipEntry.STORED
                size = picture.size.toLong()
                compressedSize = size
                crc = CRC32().apply { update(picture) }.value
            }
        )
        zip.write(picture)
        zip.closeEntry()
    }

    /** To be called last. Does not close the stream. */
    fun finish() = zip.finish()

    private inline fun addFile(name: String, write: (Writer) -> Unit) {
        zip.putNextEntry(entry(name))
        val writer = zip.bufferedWriter()
        write(writer)
        writer.flush()
        zip.closeEntry()
    }

    private fun entry(name: String) = ZipEntry(name).apply { time = this@ZipExportTarget.time }
}
