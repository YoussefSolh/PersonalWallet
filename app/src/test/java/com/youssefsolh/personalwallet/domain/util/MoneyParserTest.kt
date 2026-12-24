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

    private fun error(input: String, allowZero: Boolean = false, allowNegative: Boolean = false): MoneyParser.Reason {
        val result = MoneyParser.parse(input, allowZero, allowNegative)
        assertThat(result).isInstanceOf(MoneyParser.Result.Error::class.java)
        return (result as MoneyParser.Result.Error).reason
    }

    @Test fun `plain integer`() { assertThat(ok("12")).isEqualTo(BigDecimal("12.00")) }
    @Test fun `dot decimal`() { assertThat(ok("1.50")).isEqualTo(BigDecimal("1.50")) }
    @Test fun `comma decimal`() { assertThat(ok("1,5")).isEqualTo(BigDecimal("1.50")) }
    @Test fun `leading separator`() { assertThat(ok(".5")).isEqualTo(BigDecimal("0.50")) }
    @Test fun `grouping with dot decimal`() { assertThat(ok("1,234.56")).isEqualTo(BigDecimal("1234.56")) }
    @Test fun `grouping with comma decimal`() { assertThat(ok("1.234,56")).isEqualTo(BigDecimal("1234.56")) }
    @Test fun `spaces are ignored`() {
        assertThat(ok(" 1 000.10 ")).isEqualTo(BigDecimal("1000.10"))
        // The no-break spaces that French formatting puts between thousands
        assertThat(ok("1\u202F234,50")).isEqualTo(BigDecimal("1234.50"))
        assertThat(ok("1\u00A0234,50")).isEqualTo(BigDecimal("1234.50"))
    }
    @Test fun `trailing zeros beyond scale are fine`() {
        assertThat(ok("0.500")).isEqualTo(BigDecimal("0.50"))
        assertThat(ok("2.5000")).isEqualTo(BigDecimal("2.50"))
        assertThat(ok("1234.500")).isEqualTo(BigDecimal("1234.50"))
        assertThat(ok("1,234.500")).isEqualTo(BigDecimal("1234.50"))
    }
    @Test fun `a separator that repeats separates thousands`() {
        assertThat(ok("1,500,000")).isEqualTo(BigDecimal("1500000.00"))
        assertThat(ok("1.500.000")).isEqualTo(BigDecimal("1500000.00"))
        assertThat(ok("8,950,000.75")).isEqualTo(BigDecimal("8950000.75"))
        assertThat(ok("12,34,567.50")).isEqualTo(BigDecimal("1234567.50"))
    }
    @Test fun `a trailing separator is ignored`() { assertThat(ok("12.")).isEqualTo(BigDecimal("12.00")) }
    @Test fun `Arabic digits and separators`() {
        assertThat(ok("\u0661\u0662\u066B\u0665")).isEqualTo(BigDecimal("12.50"))
        assertThat(ok("\u0661\u066C\u0665\u0660\u0660")).isEqualTo(BigDecimal("1500.00"))
    }
    @Test fun `exact value that a double would round`() { assertThat(ok("0.10")).isEqualTo(BigDecimal("0.10")) }

    @Test fun `empty is required`() { assertThat(error("")).isEqualTo(MoneyParser.Reason.REQUIRED) }
    @Test fun `blank is required`() { assertThat(error("   ")).isEqualTo(MoneyParser.Reason.REQUIRED) }
    @Test fun `exponent rejected`() { assertThat(error("1e3")).isEqualTo(MoneyParser.Reason.INVALID) }
    @Test fun `letters rejected`() { assertThat(error("12a")).isEqualTo(MoneyParser.Reason.INVALID) }
    @Test fun `two decimal separators of the same kind rejected`() { assertThat(error("1.2.3")).isEqualTo(MoneyParser.Reason.INVALID) }
    @Test fun `lone separator rejected`() { assertThat(error(".")).isEqualTo(MoneyParser.Reason.INVALID) }
    @Test fun `lone minus rejected`() { assertThat(error("-", allowNegative = true)).isEqualTo(MoneyParser.Reason.INVALID) }
    @Test fun `too many decimals rejected`() {
        assertThat(error("0.125")).isEqualTo(MoneyParser.Reason.TOO_MANY_DECIMALS)
        assertThat(error("1.2345")).isEqualTo(MoneyParser.Reason.TOO_MANY_DECIMALS)
        assertThat(error("1234.567")).isEqualTo(MoneyParser.Reason.TOO_MANY_DECIMALS)
    }
    @Test fun `three digits after the only separator are neither thousands nor decimals`() {
        // "1,500" could mean 1500 or 1.5; refusing is safer than guessing
        for (text in listOf("1,234", "1.234", "1,500", "50,000", "1.000", "150.000")) {
            assertThat(error(text)).isEqualTo(MoneyParser.Reason.AMBIGUOUS_SEPARATOR)
        }
        assertThat(error("-1,500", allowNegative = true)).isEqualTo(MoneyParser.Reason.AMBIGUOUS_SEPARATOR)
    }
    @Test fun `thousands in the wrong places rejected`() {
        for (text in listOf("1,5.20", "1,2,3.50", "1,500,00", "1234,567.00", ",500.00", "1,234.567,890", "1,,500")) {
            assertThat(error(text)).isEqualTo(MoneyParser.Reason.INVALID)
        }
    }
    @Test fun `zero rejected by default`() { assertThat(error("0")).isEqualTo(MoneyParser.Reason.NOT_POSITIVE) }
    @Test fun `zero allowed when asked`() { assertThat(ok("0", allowZero = true)).isEqualTo(BigDecimal("0.00")) }
    @Test fun `negative rejected by default`() { assertThat(error("-5")).isEqualTo(MoneyParser.Reason.NOT_POSITIVE) }
    @Test fun `negative allowed when asked`() { assertThat(ok("-5.25", allowNegative = true)).isEqualTo(BigDecimal("-5.25")) }
    @Test fun `an amount has at most fifteen digits before the decimal point`() {
        assertThat(ok("999999999999999.99")).isEqualTo(BigDecimal("999999999999999.99"))
        assertThat(ok("999,999,999,999,999.99")).isEqualTo(BigDecimal("999999999999999.99"))
        assertThat(ok("-999999999999999", allowNegative = true)).isEqualTo(BigDecimal("-999999999999999.00"))
        for (text in listOf("1000000000000000", "1,000,000,000,000,000", "1.000.000.000.000.000,00", "9999999999999999.5")) {
            assertThat(error(text)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
        }
        assertThat(error("-1000000000000000", allowNegative = true)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
        // Zeros in front are not digits of the number
        assertThat(ok("0000000000000000000012")).isEqualTo(BigDecimal("12.00"))
    }
    @Test(timeout = 5_000) fun `a pasted text of a million digits is refused at once`() {
        for (text in listOf("7".repeat(5_000_000), "0." + "0".repeat(5_000_000), " ".repeat(5_000_000) + "5")) {
            assertThat(error(text)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
            assertThat(rateError(text)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
        }
    }
    @Test fun `what a form keeps of a long text is refused like all of it`() {
        assertThat(MoneyParser.shorten("1,234.50")).isEqualTo("1,234.50")
        // Cut anywhere else this would be read as 5
        val pasted = "5." + "0".repeat(200) + "9"
        assertThat(MoneyParser.shorten(pasted).length).isLessThan(150)
        assertThat(error(MoneyParser.shorten(pasted))).isEqualTo(MoneyParser.Reason.TOO_LARGE)
    }
    @Test fun `parseOrNull returns null on error`() { assertThat(MoneyParser.parseOrNull("abc")).isNull() }

    private fun rate(input: String): BigDecimal = (MoneyParser.parseRate(input) as MoneyParser.Result.Ok).value
    private fun rateError(input: String): MoneyParser.Reason = (MoneyParser.parseRate(input) as MoneyParser.Result.Error).reason

    @Test fun `a rate keeps all its decimals`() {
        assertThat(rate("0.92")).isEqualTo(BigDecimal("0.92"))
        assertThat(rate("0,92")).isEqualTo(BigDecimal("0.92"))
        assertThat(rate("1.085")).isEqualTo(BigDecimal("1.085"))
        assertThat(rate("0,925")).isEqualTo(BigDecimal("0.925"))
        assertThat(rate("0.0000111732")).isEqualTo(BigDecimal("0.0000111732"))
        assertThat(rate("89500")).isEqualTo(BigDecimal("89500"))
        assertThat(rate("89,500.50")).isEqualTo(BigDecimal("89500.50"))
    }
    @Test fun `a rate that may be in thousands is refused`() {
        assertThat(rateError("89,500")).isEqualTo(MoneyParser.Reason.AMBIGUOUS_SEPARATOR)
    }
    @Test fun `a rate has to be above zero`() {
        assertThat(rateError("")).isEqualTo(MoneyParser.Reason.REQUIRED)
        assertThat(rateError("0")).isEqualTo(MoneyParser.Reason.NOT_POSITIVE)
        assertThat(rateError("0,00")).isEqualTo(MoneyParser.Reason.NOT_POSITIVE)
        assertThat(rateError("-1.5")).isEqualTo(MoneyParser.Reason.NOT_POSITIVE)
        assertThat(rateError("1e5")).isEqualTo(MoneyParser.Reason.INVALID)
    }
    @Test fun `every rate that is accepted can be stored`() {
        val smallest = "0." + "0".repeat(Limits.STORED_DECIMALS - 1) + "1"
        assertThat(rate(smallest)).isEqualTo(BigDecimal(smallest))
        assertThat(rateError("0." + "0".repeat(Limits.STORED_DECIMALS) + "1")).isEqualTo(MoneyParser.Reason.TOO_MANY_DECIMALS)
        assertThat(rateError("1000000000000000")).isEqualTo(MoneyParser.Reason.TOO_LARGE)
        // Pasted from a calculator
        assertThat(rate("0.000011173184357541899441340782122905").isStorable()).isTrue()
        val manyZeros = rate("0.5" + "0".repeat(60))
        assertThat(manyZeros).isEquivalentAccordingToCompareTo(BigDecimal("0.5"))
        assertThat(manyZeros.isStorable()).isTrue()
    }
}
