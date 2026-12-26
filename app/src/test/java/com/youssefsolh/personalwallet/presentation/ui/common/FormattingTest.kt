package com.youssefsolh.personalwallet.presentation.ui.common

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.testutil.LocaleRule
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class FormattingTest {

    @get:Rule
    val shownAmounts = ShownAmounts()

    @get:Rule
    val locale = LocaleRule()

    private val dollars = MoneyUnit("$")

    @Test
    fun `amounts are written, or all of them are hidden`() {
        val amount = BigDecimal("1234.5")
        assertThat(formatMoney(amount, dollars)).isEqualTo("$1,234.50")
        assertThat(formatSignedMoney(amount, dollars, incoming = false)).isEqualTo("-$1,234.50")
        val message = UiText.Money(amount, dollars)

        areAmountsHidden = true

        // Not even the sign: a debt is nobody's business either
        assertThat(formatMoney(amount.negate(), dollars)).isEqualTo("•••")
        assertThat(formatSignedMoney(amount, dollars, incoming = true)).isEqualTo("•••")
        assertThat(message.asString(mockk(), drawnIcons = true)).isEqualTo("•••")
        // An example and an exchange rate say nothing about anybody
        assertThat(formatOpenly(amount, dollars)).isEqualTo("$1,234.50")
        assertThat(rate("2.50")).isEqualTo("1 USD = 2.5 KWD")
    }

    @Test
    fun `where no screen is, the settings say whether an amount is hidden`() {
        assertThat(formatMoney(BigDecimal.TEN, dollars, Locale.GERMANY, hidden = true)).isEqualTo("•••")
        areAmountsHidden = true
        assertThat(formatMoney(BigDecimal.TEN, dollars, Locale.GERMANY, hidden = false)).isEqualTo("10,00\u00A0$")
    }

    /** With ordinary spaces for the ones where no line may end. */
    private fun rate(rate: String, locale: Locale = Locale.US) =
        formatRate("USD", BigDecimal(rate), "KWD", locale).replace('\u00A0', ' ')

    @Test
    fun `a rate has as many digits as one can read`() {
        assertThat(rate("0.30712345")).isEqualTo("1 USD = 0.307123 KWD")
        assertThat(rate("89500")).isEqualTo("1 USD = 89,500 KWD")
        assertThat(rate("1234567.89")).isEqualTo("1 USD = 1,234,568 KWD")
        assertThat(rate("0.0000111731843575")).isEqualTo("1 USD = 0.0000111732 KWD")
        assertThat(rate("2.50")).isEqualTo("1 USD = 2.5 KWD")
    }

    @Test
    fun `a rate is written with the digits and separators of the country`() {
        assertThat(rate("1234.5", Locale.GERMANY)).isEqualTo("1 USD = 1.234,5 KWD")
        // From right to left each number and each code needs a direction of its own
        val arabic = formatRate("USD", BigDecimal("0.25"), "KWD", Locale("ar", "EG"))
        assertThat(arabic).isEqualTo(
            "\u2067\u2066١\u2069\u00A0\u2068USD\u2069\u2069 = \u2067\u2066٠٫٢٥\u2069\u00A0\u2068KWD\u2069\u2069"
        )
    }

    @Test
    fun `of very many names a sentence only has the first ones`() {
        assertThat(formatList(listOf("Cash", "Trip"))).isEqualTo("Cash, Trip")
        val names = List(10_000) { "Wallet $it" }
        assertThat(formatList(names)).isEqualTo(names.take(20).joinToString(", ") + ", …")
    }
}
