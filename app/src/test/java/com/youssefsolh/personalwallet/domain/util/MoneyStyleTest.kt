package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.util.Locale

/** The samples are what Android 14 writes. The computer these tests run on has data of its own, without Indian thousands. */
class MoneyStyleTest {

    private class Sample(
        val language: String,
        /** 1234567890.12 and -1234.56 with "¤" for the symbol. */
        val long: String,
        val short: String,
        /** 1234567.5 and -84.3 as the app should write them, without invisible marks and with plain spaces. */
        val amount: String,
        val negative: String,
        val symbol: String = "€"
    )

    private val samples = listOf(
        Sample("en-US", "\u00A41,234,567,890.12", "-\u00A41,234.56", "€1,234,567.50", "-€84.30"),
        Sample("en-IN", "\u00A41,23,45,67,890.12", "-\u00A41,234.56", "₹12,34,567.50", "-₹84.30", "₹"),
        Sample("hi-IN", "\u00A41,23,45,67,890.12", "-\u00A41,234.56", "₹12,34,567.50", "-₹84.30", "₹"),
        Sample(
            "bn-BD",
            "\u09E7,\u09E8\u09E9,\u09EA\u09EB,\u09EC\u09ED,\u09EE\u09EF\u09E6.\u09E7\u09E8\u00A4",
            "-\u09E7,\u09E8\u09E9\u09EA.\u09EB\u09EC\u00A4",
            "১২,৩৪,৫৬৭.৫০৳", "-৮৪.৩০৳", "৳"
        ),
        Sample("es-MX", "\u00A41,234,567,890.12", "-\u00A41,234.56", "$1,234,567.50", "-$84.30", "$"),
        Sample("es-ES", "1.234.567.890,12\u00A0\u00A4", "-1.234,56\u00A0\u00A4", "1.234.567,50 €", "-84,30 €"),
        Sample("fr-FR", "1\u202F234\u202F567\u202F890,12\u00A0\u00A4", "-1\u202F234,56\u00A0\u00A4", "1 234 567,50 €", "-84,30 €"),
        Sample("de-CH", "\u00A4\u00A01\u2019234\u2019567\u2019890.12", "\u00A4-1\u2019234.56", "CHF 1’234’567.50", "CHF -84.30", "CHF"),
        Sample("nl-NL", "\u00A4\u00A01.234.567.890,12", "\u00A4\u00A0-1.234,56", "€ 1.234.567,50", "€ -84,30"),
        Sample("nb-NO", "\u00A4\u00A01\u00A0234\u00A0567\u00A0890,12", "\u00A4\u00A0\u22121\u00A0234,56", "kr 1 234 567,50", "kr −84,30", "kr"),
        Sample("pt-BR", "\u00A4\u00A01.234.567.890,12", "-\u00A4\u00A01.234,56", "R$ 1.234.567,50", "-R$ 84,30", "R$"),
        Sample("id-ID", "\u00A41.234.567.890,12", "-\u00A41.234,56", "Rp 1.234.567,50", "-Rp 84,30", "Rp"),
        Sample("ru-RU", "1\u00A0234\u00A0567\u00A0890,12\u00A0\u00A4", "-1\u00A0234,56\u00A0\u00A4", "1 234 567,50 ₽", "-84,30 ₽", "₽"),
        Sample("zh-CN", "\u00A41,234,567,890.12", "-\u00A41,234.56", "¥1,234,567.50", "-¥84.30", "¥"),
        Sample("ar-AE", "\u200F1,234,567,890.12\u00A0\u00A4", "\u200F\u200E-1,234.56\u00A0\u00A4", "1,234,567.50 د.إ", "-84.30 د.إ", "د.إ"),
        Sample("ar-TN", "\u200F1.234.567.890,12\u00A0\u00A4", "\u200F\u200E-1.234,56\u00A0\u00A4", "1.234.567,50 د.ت", "-84,30 د.ت", "د.ت"),
        Sample(
            "ar-EG",
            "\u200F\u0661\u066C\u0662\u0663\u0664\u066C\u0665\u0666\u0667\u066C\u0668\u0669\u0660\u066B\u0661\u0662\u00A0\u00A4",
            "\u061C-\u200F\u0661\u066C\u0662\u0663\u0664\u066B\u0665\u0666\u00A0\u00A4",
            "١٬٢٣٤٬٥٦٧٫٥٠ ج.م", "-٨٤٫٣٠ ج.م", "ج.م"
        ),
        Sample(
            "fa-IR",
            "\u200E\u00A4\u06F1\u066C\u06F2\u06F3\u06F4\u066C\u06F5\u06F6\u06F7\u066C\u06F8\u06F9\u06F0\u066B\u06F1\u06F2",
            "\u200E\u2212\u200E\u00A4\u06F1\u066C\u06F2\u06F3\u06F4\u066B\u06F5\u06F6",
            "€۱٬۲۳۴٬۵۶۷٫۵۰", "€−۸۴٫۳۰"
        ),
        // Without a country, some versions of Android write a code instead of the symbol
        Sample("id", "XXX\u00A01.234.567.890,12", "-XXX\u00A01.234,56", "€ 1.234.567,50", "-€ 84,30")
    )

    private fun Sample.style() = MoneyStyle.read(long, short, rightToLeft = Locale.forLanguageTag(language).language in setOf("ar", "fa"))

    private fun String.readable() = filterNot(MoneyStyle::isInvisible).replace('\u00A0', ' ').replace('\u202F', ' ')

    @Test
    fun `amounts look the way people in each country write them`() {
        for (sample in samples) {
            val style = sample.style()
            assertWithMessage(sample.language).that(style.compose("1234567.50", null, sample.symbol).readable()).isEqualTo(sample.amount)
            assertWithMessage(sample.language).that(style.compose("84.30", '-', sample.symbol).readable()).isEqualTo(sample.negative)
        }
    }

    @Test
    fun `a symbol made of letters stands apart from the number`() {
        val english = samples.first().style()
        val written = listOf("$", "US$", "E£", "₹", "Rp", "KD", "S/", "zł", "CHF", " Rs. ").map { english.compose("5", null, it).readable() }
        assertThat(written).containsExactly("$5", "US$5", "E£5", "₹5", "Rp 5", "KD 5", "S/ 5", "zł 5", "CHF 5", "Rs. 5").inOrder()
    }

    @Test
    fun `from right to left the number stands in front of its symbol, with its sign to the left of it`() {
        val egypt = samples.single { it.language == "ar-EG" }.style()
        val amount = egypt.compose("84.30", '-', "ج.م")

        // One piece in the sentence around it, and in it one for the number and one for the symbol
        assertThat(amount).isEqualTo("\u2067\u2066-٨٤٫٣٠\u2069\u00A0\u2068ج.م\u2069\u2069")
        assertThat(egypt.compose("84.30", '+', "")).isEqualTo("\u2066+٨٤٫٣٠\u2069")
    }

    @Test
    fun `an Arabic symbol does not turn an English amount around`() {
        assertThat(samples.first().style().compose("84.30", '-', "ج.م")).isEqualTo("-\u2068ج.م\u2069\u00A084.30")
    }

    /** A symbol that was copied from another app can come with marks around it that nobody sees. */
    @Test
    fun `a symbol with invisible marks is a symbol like others`() {
        assertThat(samples.first().style().compose("5", null, "\u2068ج.م\u2069").readable()).isEqualTo("ج.م 5")
        assertThat("\u2066a\u2067\u2068\u2069\u200E1".none { it.isRightToLeft() }).isTrue()
        assertThat("جא".all { it.isRightToLeft() }).isTrue()
    }

    @Test
    fun `an unfinished number is shown as far as it goes`() {
        val spain = samples.single { it.language == "es-ES" }.style()
        val shown = listOf("", "-", "0", "12.", ".5", "1234", "-1234.", "1234567.8", "0005").map { spain.show(it).text }
        assertThat(shown).containsExactly("", "-", "0", "12,", ",5", "1.234", "-1.234,", "1.234.567,8", "0.005").inOrder()
    }

    @Test
    fun `the cursor stands behind the digit in front of a separator`() {
        val shown = samples.single { it.language == "en-IN" }.style().show("-1234567.8")
        assertThat(shown.text).isEqualTo("-12,34,567.8")
        // "-", "1", "2", then a comma, "3", "4", a comma, "5", "6", "7", ".", "8"
        assertThat((0..10).map { shown.toShown(it) }).containsExactly(0, 1, 2, 3, 5, 6, 8, 9, 10, 11, 12).inOrder()
        assertThat((0..12).map { shown.toPlain(it) }).containsExactly(0, 1, 2, 3, 3, 4, 5, 5, 6, 7, 8, 9, 10).inOrder()
    }

    @Test
    fun `where four digits are written without a separator, five are not`() {
        val style = MoneyStyle.read("1.234.567.890,12\u00A0\u00A4", "-1234,56\u00A0\u00A4", rightToLeft = false)
        assertThat(listOf("999", "1234", "12345", "1234567").map { style.show(it).text })
            .containsExactly("999", "1234", "12.345", "1.234.567").inOrder()
    }

    @Test
    fun `digits that are not known are written as Latin ones`() {
        assertThat(MoneyStyle.read("\u00A4", "-\u00A4", rightToLeft = false).show("1234.5").text).isEqualTo("1,234.5")
    }

    @Test
    fun `a symbol with a place of its own keeps the same distance from the number`() {
        val english = MoneyStyle.of(Locale.US)
        assertThat(english.besideNumber("$")).isEqualTo("$")
        assertThat(english.besideNumber("KD")).isEqualTo("KD\u00A0")
        val german = MoneyStyle.of(Locale.GERMANY)
        assertThat(german.besideNumber("€")).isEqualTo("\u00A0€")
    }
}
