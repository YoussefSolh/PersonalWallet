package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class CsvTableTest {

    private fun rows(text: String): List<List<String>> = CsvTable.read(text).let { table -> (0 until table.size).map { table.cells(it) } }

    private fun failure(text: String): ImportFailure = assertThrows(ImportException::class.java) { CsvTable.read(text) }.failure

    @Test
    fun `every separator is found, also next to decimal commas`() {
        assertThat(CsvTable.read("a,b,c\n1,2,3\n").separator).isEqualTo(',')
        assertThat(CsvTable.read("Date;Text;Amount\n1.1.2026;Tea, milk;-1,50\n2.1.2026;Bus;-2,40\n").separator).isEqualTo(';')
        assertThat(CsvTable.read("Date\tText\tAmount\n1.1.2026\tTea, milk\t1,234.50\n").separator).isEqualTo('\t')
        assertThat(CsvTable.read("Date|Text|Amount\n2026-01-01|a;b|5\n").separator).isEqualTo('|')
        assertThat(rows("sep=;\r\na;b\r\n1,5;2,5\r\n")).containsExactly(listOf("a", "b"), listOf("1,5", "2,5")).inOrder()
    }

    @Test
    fun `quotation marks hold separators, line breaks and other quotation marks`() {
        assertThat(rows("a,b\n\"x, y\",\"two\nlines\"\n\"say \"\"hi\"\"\",\"\"\n")).containsExactly(
            listOf("a", "b"), listOf("x, y", "two\nlines"), listOf("say \"hi\"", "")
        ).inOrder()
        assertThat(rows("a,b\n  \"x, y\"  , z \n")).containsExactly(listOf("a", "b"), listOf("x, y", "z")).inOrder()
    }

    @Test
    fun `a stray quotation mark stays in its cell`() {
        assertThat(rows("a,b,c\n5\" pipe,2,3\n\"Joe's, 4,5\n6,7,8\n")).containsExactly(
            listOf("a", "b", "c"), listOf("5\" pipe", "2", "3"), listOf("\"Joe's", "4", "5"), listOf("6", "7", "8")
        ).inOrder()
    }

    @Test
    fun `lines are counted as an editor does`() {
        val table = CsvTable.read("title,x\r\n\r\n\"one\r\ntwo\",1\r\n,,\r\nlast,2")
        assertThat((0 until table.size).map { table.line(it) }).containsExactly(1, 3, 6).inOrder()
        assertThat(CsvTable.read("a,b\rc,d\re,f").let { old -> (0 until old.size).map { old.line(it) to old.cells(it)[0] } })
            .containsExactly(1 to "a", 2 to "c", 3 to "e").inOrder()
    }

    @Test
    fun `text without columns is no table`() {
        assertThat(failure("Dear Sir,\nthank you for your letter\nof last week\n")).isEqualTo(ImportFailure.NOT_A_TABLE)
        assertThat(failure("word\nword\n")).isEqualTo(ImportFailure.NOT_A_TABLE)
    }

    @Test
    fun `whatever is written as a table is read back the same`() {
        val random = Random(42)
        val pieces = listOf("a", "Б", "عربي", "汉", "😀", "\"", "\"\"", ",", ";", "\t", "|", "\n", "\r\n", " ", "'", "=", "0", "1.5", "-")
        repeat(300) { round ->
            val separator = ",;\t|"[round % 4]
            val lineBreak = listOf("\n", "\r\n", "\r")[round % 3]
            val width = random.nextInt(2, 8)
            val table = List(random.nextInt(3, 30)) {
                List(width) { column ->
                    // A name in the first column, so that no row is empty
                    val text = (0 until random.nextInt(0, 6)).joinToString("") { pieces[random.nextInt(pieces.size)] }
                    (if (column == 0) "x$text" else text).trim { it.isWhitespace() || it == '\uFEFF' }
                }
            }
            val text = table.joinToString(lineBreak) { row -> row.joinToString(separator.toString()) { "\"" + it.replace("\"", "\"\"") + "\"" } }
            assertThat(rows(text)).isEqualTo(table)
        }
    }

    @Test
    fun `plain cells are read back without quotation marks too`() {
        val random = Random(1)
        repeat(200) { round ->
            val separator = ",;\t|"[round % 4]
            val width = random.nextInt(2, 6)
            val table = List(20) { List(width) { column -> (if (column == 0) "r" else "") + "word5 ü".take(random.nextInt(0, 8)).trim() } }
            assertThat(rows(table.joinToString("\n") { it.joinToString(separator.toString()) })).isEqualTo(table)
        }
    }

    @Test
    fun `a hundred thousand rows are read and more are refused`() {
        val row = "2026-01-01,Shop,-1.50\n"
        val table = CsvTable.read("Date,Text,Amount\n" + row.repeat(ImportLimits.MAX_ROWS))
        assertThat(table.size).isEqualTo(ImportLimits.MAX_ROWS + 1)
        assertThat(table.cells(table.size - 1)).containsExactly("2026-01-01", "Shop", "-1.50").inOrder()
        assertThat(failure(row.repeat(ImportLimits.MAX_ROWS * 2))).isEqualTo(ImportFailure.TOO_MANY_ROWS)
    }

    @Test(timeout = 20_000)
    fun `files made to be difficult end soon`() {
        val size = ImportLimits.MAX_BYTES / 4
        // One endless row, nothing but quotation marks, quotation marks that never close, one endless cell
        assertThat(CsvTable.read("a,b\n" + ",x".repeat(size / 2)).cells(1)).hasSize(ImportLimits.MAX_COLUMNS)
        CsvTable.read("a,b\n" + "\"".repeat(size))
        CsvTable.read("a,b\n" + "\"a,".repeat(size / 3))
        runCatching { CsvTable.read("a,b\n" + "\"a,\"b\n".repeat(size / 6)) }
        assertThat(CsvTable.read("a,b\n" + "x".repeat(size) + ",1").cells(1)[0]).hasLength(ImportLimits.MAX_CELL_LENGTH)
    }
}
