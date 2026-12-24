package com.youssefsolh.personalwallet.data.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.TimeZone

/** The parts of a CSV file. Whole files are in CsvTableWriterTest and in the tests of the exports. */
class CsvFormatTest {

    private val utc = TimeZone.getTimeZone("UTC")

    // 15 Mar 2026 10:30:05 UTC
    private val moment = 1_773_570_605_000L

    @Test
    fun `quotes, commas and line breaks are escaped`() {
        assertThat(CsvFormat.text("plain")).isEqualTo("plain")
        assertThat(CsvFormat.text("a,b")).isEqualTo("\"a,b\"")
        assertThat(CsvFormat.text("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"")
        assertThat(CsvFormat.text("two\nlines")).isEqualTo("\"two\nlines\"")
        assertThat(CsvFormat.text("")).isEmpty()
    }

    @Test
    fun `text that a spreadsheet would run as a formula is made plain text`() {
        assertThat(CsvFormat.text("=HYPERLINK(\"http://example.com\")")).isEqualTo("\"'=HYPERLINK(\"\"http://example.com\"\")\"")
        assertThat(CsvFormat.text("+1 for lunch")).isEqualTo("'+1 for lunch")
        assertThat(CsvFormat.text("-5 refund")).isEqualTo("'-5 refund")
        assertThat(CsvFormat.text("@home")).isEqualTo("'@home")
        // In the middle of the text these characters are harmless
        assertThat(CsvFormat.text("a=b")).isEqualTo("a=b")
    }

    @Test
    fun `a formula after a separator is made plain text as well`() {
        // Excel in many languages ends a cell at every semicolon, others at a tab or a bar
        assertThat(CsvFormat.text("Lunch;=cmd|'/C calc'!A0;")).isEqualTo("\"Lunch;'=cmd|'/C calc'!A0;\"")
        for (separator in listOf(";", "; ", ";;", "\t", "|", "\n", "\r\n", ";\u00A0", ";\u200B")) {
            for (sign in listOf("=", "+", "-", "@")) {
                assertThat(CsvFormat.text("Lunch${separator}${sign}1").trim('"')).isEqualTo("Lunch${separator}'${sign}1")
            }
        }
        // A quotation mark in front does not hide it
        assertThat(CsvFormat.text("Lunch;\"=1+1;")).isEqualTo("\"Lunch;\"\"'=1+1;\"")
        assertThat(CsvFormat.text("Lunch,=1")).isEqualTo("\"Lunch,'=1\"")
        assertThat(CsvFormat.text("Lunch, =1")).isEqualTo("\"Lunch, '=1\"")
        assertThat(CsvFormat.text(" \t =1").trim('"')).isEqualTo(" \t '=1")
    }

    @Test
    fun `the wide signs of Chinese and Japanese keyboards count as well`() {
        assertThat(CsvFormat.text("＝1＋1")).isEqualTo("'＝1＋1")
        for (sign in listOf("＝", "＋", "－", "＠")) {
            assertThat(CsvFormat.text(sign + "SUM(A1)")).isEqualTo("'" + sign + "SUM(A1)")
            assertThat(CsvFormat.text("午餐;" + sign + "1")).isEqualTo("\"午餐;'" + sign + "1\"")
        }
    }

    @Test
    fun `ordinary texts stay as they were typed`() {
        val texts = listOf(
            "2+2 rooms @home", "a=b", "T-shirt - blue", "C++ course", "alex@example.com", "Bus | tram", "Tea; coffee", "50% off",
            "Lunch, -5 coupon", "Dinner, @Home", "Tickets, +1 guest", "He said \"-5\"", "💰=🍕", "قهوة + شاي", "½ - ¼", ""
        )
        for (text in texts) {
            val field = CsvFormat.text(text)
            val content = if (field.startsWith("\"")) field.drop(1).dropLast(1).replace("\"\"", "\"") else field
            assertThat(content).isEqualTo(text)
        }
    }

    @Test(timeout = 5_000)
    fun `a text of nothing but separators takes no longer than any other`() {
        assertThat(CsvFormat.text("\t".repeat(1_000_000))).hasLength(1_000_002)
    }

    @Test
    fun `the file name is safe whatever the wallet is called`() {
        assertThat(CsvFormat.fileName("Everyday account", detailed = false, now = moment, timeZone = utc))
            .isEqualTo("transactions_Everyday_account_20260315_103005.csv")
        assertThat(CsvFormat.fileName("../../etc/passwd", detailed = true, now = moment, timeZone = utc))
            .isEqualTo("transactions_detailed_etc_passwd_20260315_103005.csv")
        assertThat(CsvFormat.fileName("💰", detailed = false, now = moment, timeZone = utc))
            .isEqualTo("transactions_wallet_20260315_103005.csv")
    }

    @Test
    fun `a very long wallet name is cut short in the file name`() {
        val name = CsvFormat.fileName("a".repeat(200), detailed = false, now = moment, timeZone = utc)
        assertThat(name).isEqualTo("transactions_" + "a".repeat(40) + "_20260315_103005.csv")
    }
}
