package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class MoneyParserTest {

    private val english = MoneyStyle.of(Locale.US)

    private fun ok(
        input: String,
        allowZero: Boolean = false,
        allowNegative: Boolean = false,
        decimals: Int = 2,
        style: MoneyStyle = english
    ): BigDecimal {
        val result = MoneyParser.parse(input, decimals, allowZero, allowNegative, style)
        assertWithMessage(input).that(result).isInstanceOf(MoneyParser.Result.Ok::class.java)
        return (result as MoneyParser.Result.Ok).value
    }

    private fun error(
        input: String,
        allowZero: Boolean = false,
        allowNegative: Boolean = false,
        decimals: Int = 2,
        style: MoneyStyle = english
    ): MoneyParser.Reason {
        val result = MoneyParser.parse(input, decimals, allowZero, allowNegative, style)
        assertWithMessage(input).that(result).isInstanceOf(MoneyParser.Result.Error::class.java)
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

    // This used to be refused. A currency with two decimals has no third one, so it can only be thousands
    @Test fun `three digits behind the only separator are thousands in a currency with fewer decimals`() {
        for (decimals in 0..2) {
            for ((text, value) in mapOf("1,234" to 1234, "1.234" to 1234, "1,500" to 1500, "50,000" to 50000, "1.000" to 1000, "150.000" to 150000)) {
                assertWithMessage("$text with $decimals decimals").that(ok(text, decimals = decimals))
                    .isEqualTo(BigDecimal(value).setScale(decimals))
            }
        }
        assertThat(ok("-1,500", allowNegative = true)).isEqualTo(BigDecimal("-1500.00"))
        // Nobody writes a thousand like that
        assertThat(ok("0,500")).isEqualTo(BigDecimal("0.50"))
    }

    @Test fun `in a currency with three decimals the user's own format decides`() {
        val arabic = MoneyStyle(decimalSeparator = '\u066B', groupingSeparator = '\u066C', zero = '\u0660', rightToLeft = true)
        val dinar = listOf(
            Triple("1.250", english, "1.250"),
            Triple("1,250", english, "1250.000"),
            Triple("1,250", MoneyStyle.of(Locale.GERMANY), "1.250"),
            Triple("1.250", MoneyStyle.of(Locale.GERMANY), "1250.000"),
            Triple("1,250", MoneyStyle.of(Locale("fr", "TN")), "1.250"),
            // With Arabic digits or without
            Triple("\u0661\u066B\u0662\u0665\u0660", arabic, "1.250"),
            Triple("\u0661\u066C\u0662\u0665\u0660", arabic, "1250.000"),
            Triple("1.250", arabic, "1.250"),
            Triple("1,250.500", arabic, "1250.500")
        )
        for ((text, style, value) in dinar) {
            assertWithMessage("$text in $style").that(ok(text, decimals = 3, style = style)).isEqualTo(BigDecimal(value))
        }
        assertThat(error("1.2505", decimals = 3)).isEqualTo(MoneyParser.Reason.TOO_MANY_DECIMALS)
    }

    @Test fun `only what nobody could tell is refused as unclear`() {
        // In Tunisia and Switzerland these separators are not used at all
        assertThat(error("1.250", decimals = 3, style = MoneyStyle.of(Locale("fr", "TN")))).isEqualTo(MoneyParser.Reason.AMBIGUOUS_SEPARATOR)
        assertThat(error("1,250", decimals = 3, style = MoneyStyle.of(Locale("de", "CH")))).isEqualTo(MoneyParser.Reason.AMBIGUOUS_SEPARATOR)
        assertThat(ok("1.250,5", decimals = 3, style = MoneyStyle.of(Locale("fr", "TN")))).isEqualTo(BigDecimal("1250.500"))
    }

    @Test fun `thousands in the wrong places rejected`() {
        for (text in listOf(
            "1,5.20", "1,2,3.50", "1,500,00", "1234,567.00", ",500.00", "1,234.567,890", "1,,500",
            "12 13", "1 5000", "1'5", "1,234 567", "1 234'567", "5-3", "24.12.2026"
        )) {
            assertWithMessage(text).that(error(text)).isEqualTo(MoneyParser.Reason.INVALID)
        }
    }
    @Test fun `zero rejected by default`() { assertThat(error("0")).isEqualTo(MoneyParser.Reason.NOT_POSITIVE) }
    @Test fun `zero allowed when asked`() { assertThat(ok("0", allowZero = true)).isEqualTo(BigDecimal("0.00")) }
    @Test fun `negative rejected by default`() { assertThat(error("-5")).isEqualTo(MoneyParser.Reason.NOT_POSITIVE) }
    @Test fun `negative allowed when asked`() {
        for (text in listOf("-5.25", "\u22125.25", "- 5,25", "\u2013\u0665\u066B\u0662\u0665")) {
            assertWithMessage(text).that(ok(text, allowNegative = true)).isEqualTo(BigDecimal("-5.25"))
        }
    }

    @Test fun `an amount has at most fifteen digits before the decimal point`() {
        assertThat(ok("999999999999999.99")).isEqualTo(BigDecimal("999999999999999.99"))
        assertThat(ok("999,999,999,999,999.99")).isEqualTo(BigDecimal("999999999999999.99"))
        assertThat(ok("-999999999999999", allowNegative = true)).isEqualTo(BigDecimal("-999999999999999.00"))
        for (text in listOf("1000000000000000", "1,000,000,000,000,000", "1.000.000.000.000.000,00", "9999999999999999.5")) {
            assertThat(error(text)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
        }
        assertThat(error("-1000000000000000", allowNegative = true)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
        assertThat(MoneyParser.parsePlain("1000000000000000", 2)).isEqualTo(MoneyParser.Result.Error(MoneyParser.Reason.TOO_LARGE))
        // Zeros in front are not digits of the number
        assertThat(ok("0000000000000000000012")).isEqualTo(BigDecimal("12.00"))
    }
    @Test(timeout = 5_000) fun `a pasted text of a million digits is refused at once`() {
        for (text in listOf("7".repeat(5_000_000), "0." + "0".repeat(5_000_000), " ".repeat(5_000_000) + "5")) {
            assertThat(error(text)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
            assertThat(rateError(text)).isEqualTo(MoneyParser.Reason.TOO_LARGE)
            assertThat(MoneyParser.parsePlain(text, 2)).isEqualTo(MoneyParser.Result.Error(MoneyParser.Reason.TOO_LARGE))
            assertThat(MoneyParser.toPlain(text, 2)).isNull()
        }
    }
    @Test fun `what a form keeps of a long text is refused like all of it`() {
        assertThat(MoneyParser.shorten("1,234.50")).isEqualTo("1,234.50")
        // Cut anywhere else this would be read as 5
        val pasted = "5." + "0".repeat(200) + "9"
        assertThat(MoneyParser.shorten(pasted).length).isLessThan(150)
        assertThat(error(MoneyParser.shorten(pasted))).isEqualTo(MoneyParser.Reason.TOO_LARGE)
    }

    @Test fun `every digit and separator people have is understood`() {
        val fifteenHundredAndAHalf = listOf(
            "1500.50", "1,500.50", "1.500,50", "1 500,50", "1\u202F500,50", "1\u00A0500.50", "1\u2009500.50",
            "1'500.50", "1\u2019500.50", "1\u2019500,50",
            // Arabic, Persian, Hindi and Bengali
            "\u0661\u066C\u0665\u0660\u0660\u066B\u0665\u0660", "\u0661\u0665\u0660\u0660\u066B\u0665", "\u0661\u060C\u0665\u0660\u0660.\u0665",
            "\u06F1\u066C\u06F5\u06F0\u06F0\u066B\u06F5\u06F0",
            "\u0967,\u096B\u0966\u0966.\u096B\u0966",
            "\u09E7,\u09EB\u09E6\u09E6.\u09EB\u09E6",
            // The wide forms of Chinese keyboards, and invisible marks of right-to-left text
            "\uFF11\uFF0C\uFF15\uFF10\uFF10\uFF0E\uFF15\uFF10", "\u200F1,500.50\u200E", "+1500.5"
        )
        for (text in fifteenHundredAndAHalf) assertWithMessage(text).that(ok(text)).isEqualTo(BigDecimal("1500.50"))
        // Indian thousands
        for (text in listOf("12,34,567", "12,34,567.00", "\u0967\u0968,\u0969\u096A,\u096B\u096C\u096D", "12 34 567")) {
            assertWithMessage(text).that(ok(text)).isEqualTo(BigDecimal("1234567.00"))
        }
    }

    @Test fun `a currency without decimals takes whole amounts only`() {
        assertThat(ok("50.000", decimals = 0)).isEqualTo(BigDecimal("50000"))
        assertThat(ok("1,500,000", decimals = 0)).isEqualTo(BigDecimal("1500000"))
        assertThat(ok("12.00", decimals = 0)).isEqualTo(BigDecimal("12"))
        assertThat(error("12.5", decimals = 0)).isEqualTo(MoneyParser.Reason.TOO_MANY_DECIMALS)
    }

    @Test fun `what the formatter writes, the parser reads`() {
        val locales = listOf(
            "en-US", "en-IN", "en-EG", "es-ES", "es-MX", "es-AR", "pt-BR", "pt-PT", "fr-FR", "fr-CA", "fr-CH", "fr-TN", "de-DE",
            "de-AT", "de-CH", "ru-RU", "id-ID", "hi-IN", "bn-BD", "zh-CN", "ar-EG", "ar-AE", "ar-TN", "ar-KW", "fa-IR", "he-IL",
            "nb-NO", "sv-SE", "pl-PL", "tr-TR", "vi-VN", "ne-NP", "my-MM", "km-KH", "ja-JP"
        ).map(Locale::forLanguageTag)
        val amounts = mapOf(
            0 to listOf("0", "7", "1500", "50000", "1234567", "-1500"),
            2 to listOf("0.00", "0.05", "7.50", "1500.00", "1234567.89", "-1500.00", "-0.10"),
            3 to listOf("0.000", "0.005", "7.250", "1.500", "1500.000", "1234567.891", "-1.250"),
            4 to listOf("1.5000", "1234.5678")
        )
        for (locale in locales) {
            for ((decimals, values) in amounts) {
                for (value in values.map(::BigDecimal)) {
                    val number = MoneyFormatter.format(value, MoneyUnit("", decimals), locale)
                    assertWithMessage("$value in $locale is $number")
                        .that(ok(number, allowZero = true, allowNegative = true, decimals = decimals, style = MoneyStyle.of(locale)))
                        .isEqualTo(value)
                    // And with its symbol, as it is copied from a list
                    for (symbol in listOf("$", "US$", "Rs.", "kr", "\u062C.\u0645", "F\u00A0CFA")) {
                        val amount = MoneyFormatter.format(value, MoneyUnit(symbol, decimals), locale)
                        assertWithMessage("$value in $locale is $amount")
                            .that(MoneyParser.toPlain(amount, decimals, MoneyStyle.of(locale)))
                            .isEqualTo(value.toPlainString())
                    }
                }
            }
        }
    }

    @Test fun `the number is found in a text that was pasted`() {
        val texts = mapOf(
            "EGP 1,500.00" to "1500.00",
            "1.500,00 €" to "1500.00",
            "Rs.500" to "500",
            "Rs. 1,50,000/-" to "150000",
            "Total: 12.50 USD" to "12.50",
            "-$84.30" to "-84.30",
            "$ -84.30" to "-84.30",
            ".5" to "0.5",
            "12.3456" to "12.3456"
        )
        for ((text, plain) in texts) assertWithMessage(text).that(MoneyParser.toPlain(text, 2, english)).isEqualTo(plain)
        for (text in listOf("", "abc", "12 or 13", "24/12/2026", "0100 123 4567")) {
            assertWithMessage(text).that(MoneyParser.toPlain(text, 2, english)).isNull()
        }
    }

    @Test fun `the plain text of a field means the same in every language`() {
        val before = Locale.getDefault()
        try {
            for (locale in listOf(Locale.US, Locale.GERMANY, Locale("ar", "EG"))) {
                Locale.setDefault(locale)
                assertThat(MoneyParser.parsePlainOrNull("1.500", 3)).isEqualTo(BigDecimal("1.500"))
                // The wallet's currency was changed to one with two decimals: still one and a half
                assertThat(MoneyParser.parsePlainOrNull("1.500", 2)).isEqualTo(BigDecimal("1.50"))
                assertThat(MoneyParser.parsePlain("1.255", 2)).isEqualTo(MoneyParser.Result.Error(MoneyParser.Reason.TOO_MANY_DECIMALS))
                assertThat(MoneyParser.parsePlainOrNull("-12.", 2, allowNegative = true)).isEqualTo(BigDecimal("-12.00"))
            }
        } finally {
            Locale.setDefault(before)
        }
        // Anything else is read like something a person has written
        assertThat(MoneyParser.parsePlainOrNull("1,500", 2)).isEqualTo(BigDecimal("1500.00"))
        assertThat(MoneyParser.parsePlainOrNull("abc", 2)).isNull()
    }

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
