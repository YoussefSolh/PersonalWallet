package com.youssefsolh.personalwallet.data.exporting

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import com.youssefsolh.personalwallet.testutil.LocaleRule
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone

class CsvTableWriterTest {

    @get:Rule
    val region = LocaleRule()

    // 15 Mar 2026 10:30:05 UTC
    private val moment = 1_773_570_605_000L

    private fun write(style: CsvStyle, vararg cells: ExportCell, zone: String = "UTC"): String {
        val out = StringBuilder()
        val writer = CsvTableWriter(out, style, TimeZone.getTimeZone(zone))
        writer.addHeadings(listOf("Date", "What"))
        writer.addRow(cells.toList())
        return out.toString()
    }

    private fun row(vararg cells: ExportCell, style: CsvStyle = CsvStyle.WITH_POINT) = write(style, *cells).lines()[1]

    private fun text(value: String) = ExportCell.Text(value)
    private fun number(value: String, decimals: Int = 2) = ExportCell.Number(BigDecimal(value), decimals)

    @Test
    fun `a file starts with a byte order mark and ends its lines as the standard says`() {
        assertThat(write(CsvStyle.WITH_POINT, text("a"), text("b"))).isEqualTo("\uFEFFDate,What\r\na,b\r\n")
        assertThat(write(CsvStyle(';', ','), text("a"), text("b"))).isEqualTo("\uFEFFDate;What\r\na;b\r\n")
    }

    @Test
    fun `days and times are the same in every language, where the phone is`() {
        assertThat(row(ExportCell.Day(moment), ExportCell.Time(moment))).isEqualTo("2026-03-15,10:30:05")
        val inTokyo = write(CsvStyle.WITH_POINT, ExportCell.Day(moment + 6 * 3_600_000), ExportCell.Time(moment + 6 * 3_600_000), zone = "Asia/Tokyo")
        assertThat(inTokyo.lines()[1]).isEqualTo("2026-03-16,01:30:05")
    }

    @Test
    fun `dates and numbers do not follow the device's language`() {
        // Arabic formats dates and amounts with Eastern Arabic digits by default
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        assertThat(row(ExportCell.Day(moment), ExportCell.Time(moment), number("-1234.5"))).isEqualTo("2026-03-15,10:30:05,-1234.50")
        Locale.setDefault(Locale.forLanguageTag("hi-IN-u-nu-deva"))
        assertThat(row(ExportCell.Day(moment), ExportCell.Time(moment), number("-1234.5"))).isEqualTo("2026-03-15,10:30:05,-1234.50")
    }

    @Test
    fun `numbers have the decimals of their currency and nothing between the thousands`() {
        assertThat(row(number("1234567"), number("-0.5"), number("1500", 0), number("2.5", 3), number("0"), number("1.255")))
            .isEqualTo("1234567.00,-0.50,1500,2.500,0.00,1.255")
        assertThat(row(number("1234567.891", 3), number("-0.5"), style = CsvStyle(';', ','))).isEqualTo("1234567,891;-0,50")
        assertThat(row(number("0.0000111", 0), number("1E+2", 0))).isEqualTo("0.0000111,100")
    }

    @Test
    fun `a minus is a part of a number, and the beginning of a formula in a text`() {
        assertThat(row(number("-5"), text("-5 off"), text("=1+1"))).isEqualTo("-5.00,'-5 off,'=1+1")
    }

    @Test
    fun `whatever is in a text, it stays in its cell`() {
        assertThat(write(CsvStyle(';', ','), text("a;b"), text("one\ntwo"), text("say \"hi\", Sam"), ExportCell.Empty))
            .isEqualTo("\uFEFFDate;What\r\n\"a;b\";\"one\ntwo\";\"say \"\"hi\"\", Sam\";\r\n")
    }
}
