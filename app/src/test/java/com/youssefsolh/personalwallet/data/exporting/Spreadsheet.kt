package com.youssefsolh.personalwallet.data.exporting

import com.google.common.truth.Truth.assertWithMessage
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.util.zip.ZipInputStream

/**
 * A table as a spreadsheet has it after opening the file. It is read by the letter of RFC 4180, and
 * anything that a program could read in another way fails the test.
 */
class Spreadsheet(private val name: String, text: String, private val separator: Char, private val decimalSign: Char) {

    val headings: List<String>
    val rows: List<Map<String, String>>

    init {
        assertWithMessage("$name starts with a byte order mark").that(text.startsWith("\uFEFF")).isTrue()
        val lines = split(text.drop(1))
        headings = lines.first()
        assertWithMessage("$name has a name above every column").that(headings.filter { it.isBlank() }).isEmpty()
        assertWithMessage("$name has different columns").that(headings).containsNoDuplicates()
        lines.forEachIndexed { index, line -> assertWithMessage("$name, line $index").that(line).hasSize(headings.size) }
        rows = lines.drop(1).map { headings.zip(it).toMap() }
    }

    private fun split(text: String): List<List<String>> {
        val lines = ArrayList<List<String>>()
        var line = ArrayList<String>()
        var position = 0
        while (position < text.length) {
            val cell = StringBuilder()
            if (text[position] == '"') {
                position++
                while (text[position] != '"' || text.getOrNull(position + 1) == '"') {
                    if (text[position] == '"') position++
                    cell.append(text[position++])
                }
                position++
            } else {
                while (text[position] != separator && text[position] != '\r') {
                    check(text[position] != '"' && text[position] != '\n') { "$name has a stray sign after $cell" }
                    cell.append(text[position++])
                }
            }
            line.add(cell.toString())
            if (text[position] == separator) {
                position++
            } else {
                check(text.startsWith("\r\n", position)) { "$name does not end a line after $cell" }
                position += 2
                lines.add(line)
                line = ArrayList()
            }
        }
        check(line.isEmpty()) { "$name does not end with a line end" }
        return lines
    }

    /** What the spreadsheet adds up. An empty cell counts nothing. */
    fun number(row: Map<String, String>, heading: String): BigDecimal {
        val cell = row.getValue(heading)
        if (cell.isEmpty()) return BigDecimal.ZERO
        assertWithMessage("$name, $heading").that(cell).matches("-?[0-9]+([$decimalSign][0-9]+)?")
        return BigDecimal(cell.replace(decimalSign, '.'))
    }

    fun sumWhere(heading: String, equals: String, sumOf: String): BigDecimal =
        rows.filter { it.getValue(heading) == equals }.fold(BigDecimal.ZERO) { sum, row -> sum + number(row, sumOf) }

    companion object {
        /** The files in a ZIP archive, in their order. */
        fun unpack(archive: ByteArray): Map<String, ByteArray> = LinkedHashMap<String, ByteArray>().apply {
            ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    check(put(entry.name, zip.readBytes()) == null) { "${entry.name} is there twice" }
                }
            }
        }
    }
}
