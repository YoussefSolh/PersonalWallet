package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.math.BigDecimal

class CurrencyTest {

    private fun currency(code: String, rate: String, decimals: Int = 2, isDefault: Boolean = false) = Currency(
        code = code, name = code, symbol = code, exchangeRateToDefault = BigDecimal(rate), decimals = decimals, isDefault = isDefault
    )

    private val usd = currency("USD", "1", isDefault = true)
    private val eur = currency("EUR", "0.92")
    private val jpy = currency("JPY", "151.37", decimals = 0)
    private val kwd = currency("KWD", "0.30715", decimals = 3)

    @Test
    fun `an amount is converted to the decimals of the other currency`() {
        val cases = listOf(
            Triple("100.00", usd to eur, "92.00"),
            Triple("100.00", eur to usd, "108.70"),
            Triple("1.00", usd to jpy, "151"),
            Triple("1", jpy to usd, "0.01"),
            Triple("10000", jpy to kwd, "20.291"),
            Triple("1.000", kwd to jpy, "493"),
            Triple("1.005", kwd to usd, "3.27"),
            Triple("-100.00", usd to kwd, "-30.715"),
            Triple("0", usd to jpy, "0")
        )
        for ((amount, pair, expected) in cases) {
            val (from, to) = pair
            assertWithMessage("$amount ${from.code} in ${to.code}")
                .that(from.convert(BigDecimal(amount), to)).isEqualTo(BigDecimal(expected))
        }
    }

    /** Rounding on the way, in the default currency, would make 0.004 of it nothing. */
    @Test
    fun `it is rounded once, at the end`() {
        val tiny = currency("AAA", "250000")
        val other = currency("BBB", "125000")
        assertThat(tiny.convert(BigDecimal("1000.00"), other)).isEqualTo(BigDecimal("500.00"))
    }

    @Test
    fun `within one currency nothing is touched, not even decimals it no longer has`() {
        assertThat(jpy.convert(BigDecimal("12.50"), jpy)).isEqualTo(BigDecimal("12.50"))
        val unknown = currency("XYZ", "0")
        assertThat(unknown.convert(BigDecimal("7"), unknown)).isEqualTo(BigDecimal("7"))
    }

    private val pounds = currency("LBP", "15000").copy(secondRate = BigDecimal("89500"))

    @Test
    fun `the rate that is switched on converts, in both directions`() {
        val hundred = BigDecimal("100.00")
        assertThat(usd.convert(hundred, pounds)).isEqualTo(BigDecimal("1500000.00"))
        val second = pounds.copy(usesSecondRate = true)
        assertThat(usd.convert(hundred, second)).isEqualTo(BigDecimal("8950000.00"))
        assertThat(second.convert(BigDecimal("8950000"), usd)).isEqualTo(BigDecimal("100.00"))
        // Switched on without there being one, or on the default currency, it changes nothing
        assertThat(eur.copy(usesSecondRate = true).rateInUse).isEqualTo(eur.exchangeRateToDefault)
        assertThat(eur.copy(usesSecondRate = true, secondRate = BigDecimal.ZERO).rateInUse).isEqualTo(eur.exchangeRateToDefault)
        assertThat(usd.copy(usesSecondRate = true, secondRate = BigDecimal.TEN).rateInUse).isEqualTo(BigDecimal.ONE)
    }

    @Test
    fun `both rates are offered when they make a difference, whichever is switched on`() {
        val both = BigDecimal("150000.00") to BigDecimal("895000.00")
        assertThat(usd.convertAtBoth(BigDecimal.TEN, pounds)).isEqualTo(both)
        assertThat(usd.convertAtBoth(BigDecimal.TEN, pounds.copy(usesSecondRate = true))).isEqualTo(both)
        assertThat(pounds.convertAtBoth(BigDecimal("15000"), usd)).isEqualTo(BigDecimal("1.00") to BigDecimal("0.17"))
        // Too little to tell them apart, only one rate, and one that nobody knows
        assertThat(pounds.convertAtBoth(BigDecimal("10"), usd)).isNull()
        assertThat(usd.convertAtBoth(BigDecimal.TEN, eur)).isNull()
        assertThat(pounds.convertAtBoth(BigDecimal.TEN, currency("XYZ", "0"))).isNull()
    }

    @Test
    fun `without a rate nobody knows, in either direction`() {
        val unknown = currency("XYZ", "0")
        assertThat(unknown.hasRate).isFalse()
        assertThat(unknown.convert(BigDecimal.TEN, usd)).isNull()
        assertThat(usd.convert(BigDecimal.TEN, unknown)).isNull()
        assertThat(eur.convert(BigDecimal.TEN, unknown)).isNull()
        // The default currency is what the others are counted from, whatever its row says
        assertThat(currency("USD", "0", isDefault = true).hasRate).isTrue()
    }
}
