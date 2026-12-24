package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Locale
import kotlin.random.Random

class FileAmountsTest {

    private fun read(text: String, sign: Char = '.'): String = when (val amount = AmountReader(sign).read(text)) {
        is FileAmount.Number -> amount.value.toPlainString()
        else -> amount.toString()
    }

    private fun sign(vararg texts: String, threeDecimals: Boolean = false) = AmountReader.findDecimalSign(texts.asSequence(), threeDecimals)

    @Test
    fun `numbers with a decimal point`() {
        assertThat(read("12.50")).isEqualTo("12.50")
        assertThat(read("-1,234.56")).isEqualTo("-1234.56")
        assertThat(read("1,234,567")).isEqualTo("1234567")
        assertThat(read("12,34,567.00")).isEqualTo("1234567.00")
        assertThat(read("1 234.56")).isEqualTo("1234.56")
        assertThat(read("1\u00A0234\u202F567.8")).isEqualTo("1234567.8")
        assertThat(read("1'234.50")).isEqualTo("1234.50")
        assertThat(read(".5")).isEqualTo("0.5")
        assertThat(read("7.")).isEqualTo("7")
        assertThat(read("0")).isEqualTo("0")
        assertThat(read("0.30000000000000004")).isEqualTo("0.30000000000000004")
    }

    @Test
    fun `numbers with a decimal comma`() {
        assertThat(read("12,50", ',')).isEqualTo("12.50")
        assertThat(read("-1.234,56", ',')).isEqualTo("-1234.56")
        assertThat(read("1.234", ',')).isEqualTo("1234")
        assertThat(read("1 234 567,8", ',')).isEqualTo("1234567.8")
        assertThat(read("1.234.567", ',')).isEqualTo("1234567")
    }

    @Test
    fun `a minus in every place and of every kind`() {
        for (text in listOf("-5.00", "5.00-", "\u22125.00", "–5.00", "- 5.00", "(5.00)", "-$5.00", "$-5.00", "$ (5.00)", "5.00 DR", "5.00 Dr.", "-5.00 €")) {
            assertThat(text to read(text)).isEqualTo(text to "-5.00")
        }
        for (text in listOf("5.00", "+5.00", "$5.00", "5.00 $", "USD 5.00", "5.00 CR", "5.00 Cr.", " 5.00 ")) {
            assertThat(text to read(text)).isEqualTo(text to "5.00")
        }
    }

    @Test
    fun `currency signs with points of their own`() {
        assertThat(read("Rs.500")).isEqualTo("500")
        assertThat(read("Rs. 1,500.50")).isEqualTo("1500.50")
        assertThat(read("د.إ. 20.25")).isEqualTo("20.25")
        assertThat(read("20.25 руб.")).isEqualTo("20.25")
        assertThat((AmountReader(',').read("5,00 €") as FileAmount.Number).mark).isEqualTo("€")
        assertThat((AmountReader('.').read("USD 5") as FileAmount.Number).mark).isEqualTo("USD")
    }

    @Test
    fun `digits and separators of other scripts`() {
        assertThat(read("١٬٢٣٤٫٥٦")).isEqualTo("1234.56")
        assertThat(read("-٥٠")).isEqualTo("-50")
        assertThat(read("१,२३,४५६.७८")).isEqualTo("123456.78")
        assertThat(read("৫০০")).isEqualTo("500")
        assertThat(read("\u200F-\u200E12.5")).isEqualTo("-12.5")
    }

    @Test
    fun `numbers with an exponent`() {
        assertThat(read("2.6117089E7")).isEqualTo("26117089")
        assertThat(read("-1.0E7")).isEqualTo("-10000000")
        assertThat(read("1.5E-2")).isEqualTo("0.015")
        assertThat(read("1E999")).isEqualTo("TooLarge")
        assertThat(read("9.9E15")).isEqualTo("TooLarge")
    }

    @Test
    fun `numbers that are too large, and cells without any`() {
        assertThat(read("999999999999999")).isEqualTo("999999999999999")
        assertThat(read("1000000000000000")).isEqualTo("TooLarge")
        assertThat(read("9".repeat(50))).isEqualTo("TooLarge")
        for (text in listOf("", " ", "-", "--", "—", "n/a", "N/A", "€")) assertThat(text to read(text)).isEqualTo(text to "Empty")
        for (text in listOf("9".repeat(500), "12-34", "1.2.3", "1,2.5", "12,5", "5 10", "abc12x3", "10:30", "2026-01-05", "1.234,5")) {
            assertThat(text to read(text)).isEqualTo(text to "Unreadable")
        }
    }

    @Test
    fun `random text never breaks the reader`() {
        val random = Random(9)
        val pieces = listOf("1", "234", ".", ",", " ", "-", "(", ")", "E", "e5", "+", "٫", "٬", "٣", "'", "$", "CR", "د.إ", "😀", "\u200F", "000")
        repeat(20_000) {
            val text = (0 until random.nextInt(0, 10)).joinToString("") { pieces[random.nextInt(pieces.size)] }
            read(text, '.')
            read(text, ',')
            sign(text)
        }
    }

    @Test
    fun `the decimal sign comes from all rows together`() {
        assertThat(sign("1,500", "12.50").let { it.sign to it.isSure }).isEqualTo('.' to true)
        assertThat(sign("1.500", "12,50").let { it.sign to it.isSure }).isEqualTo(',' to true)
        assertThat(sign("1.234.567").let { it.sign to it.isSure }).isEqualTo(',' to true)
        assertThat(sign("1.234,50").let { it.sign to it.isSure }).isEqualTo(',' to true)
        assertThat(sign("5", "17", "2500").let { it.sign to it.isSure }).isEqualTo('.' to true)
        assertThat(sign("0,125").let { it.sign to it.isSure }).isEqualTo(',' to true)
        assertThat(sign("", "Total").isSure).isTrue()
    }

    @Test
    fun `where only thousands could be meant, or dinars, the user is asked`() {
        val thousands = sign("1,500", "250", "2,000")
        assertThat(thousands.sign to thousands.isSure).isEqualTo('.' to false)
        assertThat(thousands.example).isEqualTo("1,500")
        assertThat(sign("1.500", threeDecimals = true).let { it.sign to it.isSure }).isEqualTo('.' to false)
        // A program that separates thousands does so everywhere
        assertThat(sign("1.500", "2500").sign).isEqualTo('.')
    }

    @Test
    fun `amounts as people write them in many countries are read back`() {
        val random = Random(21)
        for (tag in listOf("en-US", "en-IN", "de-DE", "fr-FR", "de-CH", "pt-BR", "ru-RU", "ar-EG", "hi-IN", "bn-BD", "id-ID", "es-MX", "zh-CN")) {
            val format = NumberFormat.getNumberInstance(Locale.forLanguageTag(tag)) as DecimalFormat
            format.minimumFractionDigits = 2
            format.maximumFractionDigits = 2
            val amounts = List(50) { BigDecimal(random.nextLong(-99_999_999_99, 99_999_999_99)).movePointLeft(2) }
            val texts = amounts.map { format.format(it) }
            val guess = AmountReader.findDecimalSign(texts.asSequence(), threeDecimals = false)
            val reader = AmountReader(guess.sign)
            assertThat(tag to guess.isSure).isEqualTo(tag to true)
            assertThat(texts.map { (reader.read(it) as FileAmount.Number).value }).isEqualTo(amounts)
        }
    }
}
