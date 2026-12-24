package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class MoneyFormatterTest {

    private val amount = BigDecimal("1234.5")

    @Test
    fun `each language writes money its own way, with the wallet's symbol`() {
        assertThat(MoneyFormatter.format(amount, "€", Locale.US)).isEqualTo("€1,234.50")
        val german = MoneyFormatter.format(amount, "€", Locale.GERMANY).replace('\u00A0', ' ')
        assertThat(german).isEqualTo("1.234,50 €")
    }

    @Test
    fun `in a right-to-left language an amount is one piece written from left to right`() {
        val signed = MoneyFormatter.formatSigned(amount, "$", incoming = false, locale = Locale.forLanguageTag("ar-LB"))

        assertThat(signed.first()).isEqualTo('\u2066')
        assertThat(signed.last()).isEqualTo('\u2069')
        assertThat(signed[1]).isEqualTo('-')
        assertThat(signed.count { it == '\u2066' }).isEqualTo(1)
        assertThat(signed.any { it in "\u200E\u200F\u061C" }).isFalse()
        assertThat(signed).contains("$")
    }

    @Test
    fun `an amount without a symbol leaves no space behind`() {
        assertThat(MoneyFormatter.format(BigDecimal.ZERO, "", Locale.FRANCE)).isEqualTo("0,00")
    }
}
