package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class StoredNumbersTest {

    private fun assertRefused(text: String) {
        assertThrows(text.take(80), IllegalArgumentException::class.java) { parseOutsideNumber(text) }
    }

    @Test
    fun `numbers a person has are read exactly`() {
        for (text in listOf("0", "0.00", "12.50", "-250.75", "1500000", "999999999999999.99", "0.0000111731843575418994", "1E+5")) {
            assertThat(parseOutsideNumber(text)).isEqualTo(BigDecimal(text))
        }
        // As the first versions wrote them, by way of a Double
        assertThat(parseOutsideNumber("0.30000000000000004")).isEqualTo(BigDecimal("0.30000000000000004"))
        assertThat(parseOutsideNumber("1.0E7")).isEqualTo(BigDecimal("1.0E7"))
    }

    @Test
    fun `a short text for an enormous number is refused`() {
        for (text in listOf("1E+20000000", "1E+300000", "-1E+999999999", "1E+19", "1E+2147483648", "0E+999999999", "9".repeat(19))) {
            assertRefused(text)
        }
    }

    @Test
    fun `a number with absurdly many decimals is refused`() {
        for (text in listOf("1E-20000000", "1E-41", "0E-999999999", "0." + "0".repeat(45) + "1")) assertRefused(text)
    }

    @Test
    fun `what is no number is refused`() {
        for (text in listOf("", " ", "abc", "NaN", "Infinity", "1,5", "0x10", "1 000")) assertRefused(text)
    }

    /** Java alone needs minutes for this many digits. */
    @Test(timeout = 5_000)
    fun `a very long number is refused for its length, before it is worked out`() {
        assertRefused("7".repeat(10_000_000))
        assertRefused("0." + "0".repeat(10_000_000) + "1")
    }

    @Test
    fun `the largest and smallest numbers that can be stored come back as they were`() {
        val limits = listOf(
            "9".repeat(18) + "." + "9".repeat(40),
            "-" + "9".repeat(18) + "." + "9".repeat(40),
            "0." + "0".repeat(39) + "1",
            "1E-40",
            "1E+17",
            "9".repeat(18)
        ).map { BigDecimal(it) }
        for (number in limits) {
            assertThat(number.isStorable()).isTrue()
            assertThat(number.requireStorable()).isEqualTo(number)
            assertThat(parseOutsideNumber(number.toString())).isEqualTo(number)
        }
        assertThat(BigDecimal("1E+18").isStorable()).isFalse()
        assertThat(BigDecimal("1E-41").isStorable()).isFalse()
    }

    @Test
    fun `texts are cut without splitting an emoji`() {
        assertThat("Pocket".cutTo(10)).isEqualTo("Pocket")
        assertThat("Pocket money".cutTo(6)).isEqualTo("Pocket")
        assertThat("money \uD83D\uDCB0".cutTo(8)).isEqualTo("money \uD83D\uDCB0")
        assertThat("money \uD83D\uDCB0".cutTo(7)).isEqualTo("money ")
    }
}
