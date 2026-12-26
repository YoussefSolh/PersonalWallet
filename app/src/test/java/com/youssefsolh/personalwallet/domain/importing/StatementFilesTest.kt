package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.util.Limits
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Locale

/** OFX and QIF files as banks write them, and as somebody could write them who wants to do harm. */
class StatementFilesTest {

    private fun open(text: String) = open(text.trimIndent().toByteArray())
    private fun open(bytes: ByteArray) = OpenedFile.open(bytes, null, emptyList(), ImportSamples.NOW, ImportSamples.utc, Locale.UK)
    private fun content(file: OpenedFile) = file.read(file.findReading())
    private fun linesOf(text: String) = ImportSamples.lines(content(open(text)))

    private fun failure(text: String): ImportFailure = assertThrows(ImportException::class.java) { open(text) }.failure

    private val old = """
        OFXHEADER:100
        DATA:OFXSGML
        VERSION:102
        SECURITY:NONE
        ENCODING:USASCII
        CHARSET:1252

        <OFX>
        <SIGNONMSGSRSV1><SONRS><STATUS><CODE>0<SEVERITY>INFO</STATUS><DTSERVER>20260405</SONRS></SIGNONMSGSRSV1>
        <BANKMSGSRSV1><STMTTRNRS><TRNUID>1
        <STMTRS><CURDEF>EUR
        <BANKACCTFROM><BANKID>123<ACCTID>DE001234567890<ACCTTYPE>CHECKING</BANKACCTFROM>
        <BANKTRANLIST><DTSTART>20260401<DTEND>20260405
        <STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20260402120000[-5:EST]<TRNAMT>-12.50<FITID>1<NAME>Marks &amp; Sons<MEMO>Card 4711</STMTTRN>
        <STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20260404000000<TRNAMT>+1800,00<FITID>2<NAME>Salary</STMTTRN>
        </BANKTRANLIST>
        <LEDGERBAL><BALAMT>2287.50<DTASOF>20260405</LEDGERBAL>
        <AVAILBAL><BALAMT>9999.00<DTASOF>20260405</AVAILBAL>
        </STMTRS></STMTTRNRS></BANKMSGSRSV1>
        </OFX>
    """

    @Test
    fun `an OFX file of the old kind, without closing marks`() {
        val file = open(old)
        val reading = file.findReading()
        assertThat(reading.isSure).isTrue()
        assertThat(reading.app).isNull()
        assertThat(reading.isCurrencyKnown).isTrue()
        val content = file.read(reading)
        assertThat(ImportSamples.lines(content)).containsExactly(
            "2026-04-02 EXPENSE 12.50 EUR | Marks & Sons – Card 4711", "2026-04-04 INCOME 1800.00 EUR | Salary"
        ).inOrder()
        assertThat(content.balances.values.single().toPlainString()).isEqualTo("2287.50")
    }

    @Test
    fun `an OFX file in XML, in any letters`() {
        val text = """<?xml version="1.0" encoding="UTF-8"?><?OFX OFXHEADER="200" VERSION="211"?><OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS>
            <CURDEF>USD</CURDEF><BANKTRANLIST><STMTTRN><TRNTYPE>POS</TRNTYPE><DTPOSTED>20260402</DTPOSTED><TRNAMT>-3.20</TRNAMT>
            <NAME>قهوة &#65;&lt;b&gt;</NAME></STMTTRN></BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>"""
        assertThat(linesOf(text)).containsExactly("2026-04-02 EXPENSE 3.20 USD | قهوة A<b>")
        assertThat(ImportSamples.lines(content(open(text.toByteArray(Charsets.UTF_16))))).hasSize(1)
    }

    @Test
    fun `the character set of an old file is found`() {
        val text = old.trimIndent().replace("Salary", "Café à la crème")
        assertThat(ImportSamples.lines(content(open(text.toByteArray(charset("windows-1252"))))).last()).endsWith("Café à la crème")
    }

    @Test
    fun `two accounts are told apart by the end of their numbers`() {
        val second = old.trimIndent().lines().dropWhile { !it.startsWith("<STMTRS>") }.takeWhile { !it.startsWith("</OFX>") }.joinToString("\n")
            .replace("DE001234567890", "DE001234560001").replace("2287.50", "50.00")
        val content = content(open(old.trimIndent().replace("</OFX>", "$second\n</OFX>")))
        assertThat(content.entries.map { it.wallet.name }.distinct()).containsExactly("7890", "0001")
        assertThat(content.balances.mapKeys { it.key.name }.mapValues { it.value.toPlainString() }).containsExactly("7890", "2287.50", "0001", "50.00")
    }

    @Test
    fun `a QIF file`() {
        val text = """
            !Account
            NEveryday
            TBank
            ^
            !Type:Bank
            D25/3'26
            T-1,012.50
            PRent
            MMarch
            LHousing:Rent
            ^
            D1/4/2026
            U20.00
            T20.00
            PMoney back
            L[Savings]
            ^
            !Type:Cat
            NFood
            D
            ^
        """
        assertThat(linesOf(text)).containsExactly(
            "2026-03-25 EXPENSE 1012.50 GBP | Housing | Rent – March", "2026-04-01 INCOME 20.00 GBP | Money back"
        ).inOrder()
    }

    @Test
    fun `a file with nothing but deposits holds no expenses`() {
        assertThat(linesOf("<OFX><STMTTRN><DTPOSTED>20260404<TRNAMT>1800.00<NAME>Salary</STMTTRN></OFX>")).containsExactly("2026-04-04 INCOME 1800.00 GBP | Salary")
        val qif = open("!Type:Bank\nD25/03/2026\nT1800.00\nPSalary\n^\n")
        assertThat(ImportSamples.lines(content(qif)).single()).contains("INCOME")
        // So nobody is asked about it either
        assertThat(qif.findReading().dependsOnMinus).isFalse()
    }

    @Test
    fun `a QIF file whose dates can mean two things is asked about`() {
        assertThat(open("!Type:CCard\nD03/04/2026\nT-5.00\nPTea\n^\n").findReading().isDateOrderSure).isFalse()
    }

    @Test
    fun `definitions and references are refused, never followed`() {
        assertThat(failure("""<?xml version="1.0"?><!DOCTYPE a [<!ENTITY x "xxxx"><!ENTITY y "&x;&x;">]><OFX><STMTTRN><NAME>&y;</STMTTRN></OFX>"""))
            .isEqualTo(ImportFailure.NOT_A_TABLE)
        assertThat(failure("""<OFX><!DOCTYPE a SYSTEM "file:///etc/passwd"><STMTTRN></STMTTRN></OFX>""")).isEqualTo(ImportFailure.NOT_A_TABLE)
        // One that is not defined stays what it is, and so does one inside another
        val text = "<OFX><STMTTRN><DTPOSTED>20260402<TRNAMT>-1.00<NAME>&x; &amp;lt; &#0; &#xD800;</STMTTRN></OFX>"
        assertThat(linesOf(text)).containsExactly("2026-04-02 EXPENSE 1.00 GBP | &x; &lt; &#0; &#xD800;")
    }

    @Test
    fun `text can't leave its cell`() {
        val content = content(open("<OFX><STMTTRN><DTPOSTED>20260402<TRNAMT>-1.00<NAME>a\",\"b\n2026-01-01,5,\"c</STMTTRN></OFX>"))
        assertThat(content.entries).hasSize(1)
        assertThat(content.entries.single().description).isEqualTo("a\",\"b 2026-01-01,5,\"c")
    }

    @Test
    fun `nothing in it, and other pages`() {
        assertThat(failure("<OFX></OFX>")).isEqualTo(ImportFailure.EMPTY)
        assertThat(failure("!Type:Invst\nD1/4/2026\nT5\n^")).isEqualTo(ImportFailure.EMPTY)
        assertThat(failure("<html><table><tr><td>OFX</td></tr></table></html>")).isEqualTo(ImportFailure.SPREADSHEET)
    }

    @Test(timeout = 30_000)
    fun `files made to take forever`() {
        val size = 8 * 1024 * 1024
        assertThat(failure("<OFX>" + "<".repeat(size))).isEqualTo(ImportFailure.EMPTY)
        assertThat(failure("<OFX>" + "<A>".repeat(size / 3))).isEqualTo(ImportFailure.EMPTY)
        assertThat(failure("<OFX>" + "<STMTTRN></STMTTRN>".repeat(ImportLimits.MAX_ROWS + 1))).isEqualTo(ImportFailure.TOO_MANY_ROWS)
        val long = "<OFX><STMTTRN><DTPOSTED>20260402<TRNAMT>-1.00<NAME>" + "&amp".repeat(size / 4) + "</STMTTRN></OFX>"
        assertThat(content(open(long)).entries.single().description.length).isAtMost(Limits.DESCRIPTION_LENGTH)
        assertThat(failure("!Type:Bank\n" + "D1/4/2026\nT1\n^\n".repeat(ImportLimits.MAX_ROWS + 1))).isEqualTo(ImportFailure.TOO_MANY_ROWS)
    }

    @Test
    fun `pending lines of a bank are marked`() {
        val content = content(open("Date,Description,Amount,State\n02/04/2026,Lidl,-5.00,COMPLETED\n30/04/2026,Aldi,-6.00,Pending\n30/04/2026,PENDING - Shell,-7.00,\n"))
        assertThat(content.entries.map { it.isPending }).containsExactly(false, true, true).inOrder()
    }
}
