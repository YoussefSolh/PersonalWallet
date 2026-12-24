package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class MoneyFormatterTest {

    private val amount = BigDecimal("1234.5")

    private fun format(value: String, unit: MoneyUnit, locale: Locale = Locale.US) = MoneyFormatter.format(BigDecimal(value), unit, locale)

    @Test
    fun `each language writes money its own way, with the wallet's symbol`() {
        assertThat(MoneyFormatter.format(amount, MoneyUnit("€"), Locale.US)).isEqualTo("€1,234.50")
        val german = MoneyFormatter.format(amount, MoneyUnit("€"), Locale.GERMANY).replace('\u00A0', ' ')
        assertThat(german).isEqualTo("1.234,50 €")
    }

    // The symbol used to stand on the right of the number in Arabic too, as in English turned around
    @Test
    fun `in a right-to-left language the number is written from left to right and the symbol comes after it`() {
        val signed = MoneyFormatter.formatSigned(amount, MoneyUnit("$"), incoming = false, locale = Locale.forLanguageTag("ar-LB"))

        // The whole amount runs from right to left, the number in it from left to right
        assertThat(signed.first()).isEqualTo('\u2067')
        assertThat(signed.last()).isEqualTo('\u2069')
        val number = signed.substringAfter('\u2066').substringBefore('\u2069')
        assertThat(number.first()).isEqualTo('-')
        assertThat(number.drop(1).all { it.isDigit() || it in "\u066B\u066C" }).isTrue()
        assertThat(signed.any { it in "\u200E\u200F\u061C" }).isFalse()
        assertThat(signed.indexOf('$')).isGreaterThan(signed.indexOf(number))
    }

    @Test
    fun `an amount without a symbol leaves no space behind`() {
        assertThat(MoneyFormatter.format(BigDecimal.ZERO, MoneyUnit(""), Locale.FRANCE)).isEqualTo("0,00")
    }

    @Test
    fun `every currency has its own number of decimals`() {
        val written = mapOf(
            "JPY" to "1,235", "IDR" to "1,235", "USD" to "1,234.50", "KWD" to "1,234.500", "BHD" to "1,234.500"
        )
        for ((code, text) in written) {
            val value = amount.setScale(CurrencyDecimals.of(code), java.math.RoundingMode.HALF_UP)
            assertWithMessage(code).that(MoneyFormatter.format(value, MoneyUnit("", CurrencyDecimals.of(code)), Locale.US)).isEqualTo(text)
        }
    }

    @Test
    fun `an amount with more decimals than usual is shown in full, never rounded`() {
        // From before the currency was written without decimals
        assertThat(format("1500.50", MoneyUnit("Rp", 0))).isEqualTo("Rp\u00A01,500.50")
        assertThat(format("1500.5", MoneyUnit("Rp", 0))).isEqualTo("Rp\u00A01,500.50")
        assertThat(format("1500.00", MoneyUnit("Rp", 0))).isEqualTo("Rp\u00A01,500")
        assertThat(format("1.255", MoneyUnit("$", 2))).isEqualTo("$1.255")
        assertThat(format("-0.0001", MoneyUnit("$", 2))).isEqualTo("-$0.0001")
        assertThat(format("1E+3", MoneyUnit("$", 2))).isEqualTo("$1,000.00")
    }

    @Test
    fun `money in and money out have their sign in front`() {
        assertThat(MoneyFormatter.formatSigned(amount, MoneyUnit("$"), incoming = true, locale = Locale.US)).isEqualTo("+$1,234.50")
        assertThat(MoneyFormatter.formatSigned(amount.negate(), MoneyUnit("$"), incoming = false, locale = Locale.US)).isEqualTo("-$1,234.50")
    }

    @Test
    fun `the plain text is for fields and files`() {
        val texts = listOf("84.3" to 2, "84.30" to 0, "1500.00" to 0, "1.5" to 3, "-1234567.891" to 2, "0" to 2, "0.000" to 0)
            .map { (value, decimals) -> MoneyFormatter.plain(BigDecimal(value), decimals) }
        assertThat(texts).containsExactly("84.30", "84.30", "1500", "1.500", "-1234567.891", "0.00", "0").inOrder()
    }
}
