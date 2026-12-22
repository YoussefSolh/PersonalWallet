package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class MoneyParserTest {

    private fun ok(input: String, allowZero: Boolean = false, allowNegative: Boolean = false): BigDecimal {
        val result = MoneyParser.parse(input, allowZero, allowNegative)
        assertThat(result).isInstanceOf(MoneyParser.Result.Ok::class.java)
        return (result as MoneyParser.Result.Ok).value
    }

    private fun error(input: String, allowZero: Boolean = false, allowNegative: Boolean = false): String {
        val result = MoneyParser.parse(input, allowZero, allowNegative)
        assertThat(result).isInstanceOf(MoneyParser.Result.Error::class.java)
        return (result as MoneyParser.Result.Error).message
    }

    @Test fun `plain integer`() { assertThat(ok("12")).isEqualTo(BigDecimal("12.00")) }
    @Test fun `dot decimal`() { assertThat(ok("1.50")).isEqualTo(BigDecimal("1.50")) }
    @Test fun `comma decimal`() { assertThat(ok("1,5")).isEqualTo(BigDecimal("1.50")) }
    @Test fun `leading separator`() { assertThat(ok(".5")).isEqualTo(BigDecimal("0.50")) }
    @Test fun `grouping with dot decimal`() { assertThat(ok("1,234.56")).isEqualTo(BigDecimal("1234.56")) }
    @Test fun `grouping with comma decimal`() { assertThat(ok("1.234,56")).isEqualTo(BigDecimal("1234.56")) }
    @Test fun `spaces are ignored`() { assertThat(ok(" 1 000.10 ")).isEqualTo(BigDecimal("1000.10")) }
    @Test fun `trailing zeros beyond scale are fine`() { assertThat(ok("2.500")).isEqualTo(BigDecimal("2.50")) }
    @Test fun `exact value that a double would round`() { assertThat(ok("0.10")).isEqualTo(BigDecimal("0.10")) }

    @Test fun `empty is required`() { assertThat(error("")).isEqualTo("Amount is required") }
    @Test fun `exponent rejected`() { error("1e3") }
    @Test fun `letters rejected`() { error("12a") }
    @Test fun `two decimal separators of the same kind rejected`() { error("1.2.3") }
    @Test fun `lone separator rejected`() { error(".") }
    @Test fun `too many decimals rejected`() { assertThat(error("1.234")).contains("decimal places") }
    @Test fun `zero rejected by default`() { error("0") }
    @Test fun `zero allowed when asked`() { assertThat(ok("0", allowZero = true)).isEqualTo(BigDecimal("0.00")) }
    @Test fun `negative rejected by default`() { error("-5") }
    @Test fun `negative allowed when asked`() { assertThat(ok("-5.25", allowNegative = true)).isEqualTo(BigDecimal("-5.25")) }
    @Test fun `parseOrNull returns null on error`() { assertThat(MoneyParser.parseOrNull("abc")).isNull() }
}
