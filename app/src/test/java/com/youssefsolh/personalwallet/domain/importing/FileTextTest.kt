package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.charset.Charset
import kotlin.random.Random

class FileTextTest {

    private val arabic = "التاريخ,الوصف,المبلغ\n01/02/2026,فاتورة الكهرباء والماء,-150\n02/02/2026,راتب شهر يناير,4000\n"
    private val russian = "Дата;Описание;Сумма\n01.02.2026;Продукты в магазине;-150\n02.02.2026;ЗАРПЛАТА;4000\n"
    private val french = "Date;Libellé;Montant\n01/02/2026;Café de la gare à Sète;-4,50 €\n02/02/2026;Salaire;1 800,00 €\n"
    private val chinese = "日期,摘要,金额\n2026-02-01,超市购物,-86\n2026-02-02,工资收入,9000\n2026-02-03,地铁充值,-50\n2026-02-04,水果店铺,-12\n"

    private fun failure(bytes: ByteArray): ImportFailure =
        assertThrows(ImportException::class.java) { FileText.decode(bytes) }.failure

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun `UTF-8 with and without its mark`() {
        for (text in listOf(arabic, russian, french, chinese, "Date,Amount\n2026-01-01,5\n")) {
            assertThat(FileText.decode(text.toByteArray())).isEqualTo(text)
            assertThat(FileText.decode(bytes(0xEF, 0xBB, 0xBF) + text.toByteArray())).isEqualTo(text)
        }
    }

    @Test
    fun `UTF-16 in both byte orders, with and without its mark`() {
        for (text in listOf(arabic, russian, french, chinese)) {
            assertThat(FileText.decode(bytes(0xFF, 0xFE) + text.toByteArray(Charsets.UTF_16LE))).isEqualTo(text)
            assertThat(FileText.decode(bytes(0xFE, 0xFF) + text.toByteArray(Charsets.UTF_16BE))).isEqualTo(text)
            assertThat(FileText.decode(text.toByteArray(Charsets.UTF_16LE))).isEqualTo(text)
            assertThat(FileText.decode(text.toByteArray(Charsets.UTF_16BE))).isEqualTo(text)
        }
    }

    @Test
    fun `the old Windows character sets are told apart`() {
        assertThat(FileText.decode(french.toByteArray(Charset.forName("windows-1252")))).isEqualTo(french)
        assertThat(FileText.decode(arabic.toByteArray(Charset.forName("windows-1256")))).isEqualTo(arabic)
        assertThat(FileText.decode(russian.toByteArray(Charset.forName("windows-1251")))).isEqualTo(russian)
        assertThat(FileText.decode(russian.uppercase().toByteArray(Charset.forName("windows-1251")))).isEqualTo(russian.uppercase())
        assertThat(FileText.decode(chinese.toByteArray(Charset.forName("GB18030")))).isEqualTo(chinese)
    }

    @Test
    fun `a single foreign word is enough`() {
        val header = "Date,Payee,Amount\n2026-01-01,"
        assertThat(FileText.decode((header + "Продукты").toByteArray(Charset.forName("windows-1251")))).endsWith("Продукты")
        assertThat(FileText.decode((header + "البقالة").toByteArray(Charset.forName("windows-1256")))).endsWith("البقالة")
        assertThat(FileText.decode((header + "Épicerie").toByteArray(Charset.forName("windows-1252")))).endsWith("Épicerie")
    }

    @Test
    fun `the user can say what the letters are`() {
        val bytes = "Coût".toByteArray(Charset.forName("windows-1252"))
        assertThat(FileText.decode(bytes, Alphabet.LATIN)).isEqualTo("Coût")
        assertThat(FileText.decode(bytes, Alphabet.CYRILLIC)).isEqualTo("Coыt")
    }

    @Test
    fun `a letter that was cut in half does not turn the rest into another alphabet`() {
        val bytes = arabic.toByteArray()
        assertThat(FileText.decode(bytes + bytes(0xD8))).startsWith(arabic)
    }

    @Test
    fun `other kinds of files are named for what they are`() {
        val zip = bytes(0x50, 0x4B, 0x03, 0x04)
        assertThat(failure(zip + "....[Content_Types].xml....".toByteArray())).isEqualTo(ImportFailure.SPREADSHEET)
        assertThat(failure(zip + "mimetypeapplication/vnd.oasis.opendocument.spreadsheet".toByteArray())).isEqualTo(ImportFailure.SPREADSHEET)
        assertThat(failure(zip + "....backup.json{....photos/1.jpg".toByteArray())).isEqualTo(ImportFailure.OWN_BACKUP)
        assertThat(failure(zip + "holiday.jpg".toByteArray())).isEqualTo(ImportFailure.NOT_A_TABLE)
        assertThat(failure(bytes(0xD0, 0xCF, 0x11, 0xE0) + ByteArray(100))).isEqualTo(ImportFailure.SPREADSHEET)
        assertThat(failure("%PDF-1.7 ...".toByteArray())).isEqualTo(ImportFailure.PDF)
        assertThat(failure("<html><table><tr><td>Date</td></tr></table></html>".toByteArray())).isEqualTo(ImportFailure.SPREADSHEET)
        assertThat(failure("""{ "wallets": [], "transactions": [] }""".toByteArray())).isEqualTo(ImportFailure.OWN_BACKUP)
        // Locked with a password
        assertThat(failure("locked wallet backup".toByteArray() + byteArrayOf(1, 0, 7, -95, 32, 17))).isEqualTo(ImportFailure.OWN_BACKUP)
        assertThat(failure("""{ "a": 1 }""".toByteArray())).isEqualTo(ImportFailure.NOT_A_TABLE)
        assertThat(failure(ByteArray(0))).isEqualTo(ImportFailure.EMPTY)
        assertThat(failure(" \r\n \r\n".toByteArray())).isEqualTo(ImportFailure.EMPTY)
    }

    @Test
    fun `pictures and programs are no text`() {
        val random = Random(7)
        repeat(50) {
            assertThat(failure(bytes(0xFF, 0xD8, 0xFF, 0xE0) + random.nextBytes(5_000))).isEqualTo(ImportFailure.NOT_A_TABLE)
        }
    }
}
