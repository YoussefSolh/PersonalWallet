package com.youssefsolh.personalwallet.domain.util

import java.math.BigDecimal

/**
 * Parses amounts typed by the user straight to [BigDecimal], never through Double.
 *
 * Accepts "." or "," as the decimal separator, and thousands separators where they can
 * only be that:
 * - with both, the last one is the decimal separator ("1,234.50" and "1.234,50");
 * - the same one more than once is a thousands separator ("1,500,000").
 *
 * A single separator followed by three digits ("1,500") could be either, and the two
 * readings are a factor of a thousand apart, so it is refused instead of guessed.
 */
object MoneyParser {
    const val MAX_SCALE = 2

    /**
     * Characters in the text. Nobody types a number longer than this, and working out one with
     * a million digits, pasted by mistake, would keep the screen waiting for seconds.
     */
    private const val MAX_LENGTH = 100

    sealed class Result {
        data class Ok(val value: BigDecimal) : Result()
        data class Error(val reason: Reason) : Result()
    }

    /** Why the text is not an acceptable amount. The screens turn this into a message. */
    enum class Reason { REQUIRED, INVALID, TOO_MANY_DECIMALS, AMBIGUOUS_SEPARATOR, NOT_POSITIVE, TOO_LARGE }

    /**
     * What a form keeps of a text in a field for a number: all of it, or of a very long one
     * just enough to be refused as too long. It never turns into another number.
     */
    fun shorten(input: String): String = input.take(MAX_LENGTH + 1)

    fun parse(
        input: String,
        allowZero: Boolean = false,
        allowNegative: Boolean = false
    ): Result {
        if (input.length > MAX_LENGTH) return Result.Error(Reason.TOO_LARGE)
        val text = clean(input)
        if (text.isEmpty()) return Result.Error(Reason.REQUIRED)

        val value = when (val number = readNumber(text.removePrefix("-"), dotIsDecimal = false)) {
            is Result.Error -> return number
            is Result.Ok -> if (text.startsWith("-")) number.value.negate() else number.value
        }
        return when {
            value.stripTrailingZeros().scale() > MAX_SCALE -> Result.Error(Reason.TOO_MANY_DECIMALS)
            value.signum() < 0 && !allowNegative -> Result.Error(Reason.NOT_POSITIVE)
            value.signum() == 0 && !allowZero -> Result.Error(Reason.NOT_POSITIVE)
            else -> Result.Ok(value.setScale(MAX_SCALE))
        }
    }

    /** The parsed value, or null when [input] is not a valid amount. */
    fun parseOrNull(input: String, allowZero: Boolean = false, allowNegative: Boolean = false): BigDecimal? =
        (parse(input, allowZero, allowNegative) as? Result.Ok)?.value

    /**
     * Parses an exchange rate: a number above zero with as many decimals as it needs.
     *
     * Three decimals are common in rates, so "1.085" is taken at its word. "89,500" is
     * still refused, because it is more likely to be thousands.
     */
    fun parseRate(input: String): Result {
        if (input.length > MAX_LENGTH) return Result.Error(Reason.TOO_LARGE)
        val text = clean(input)
        if (text.isEmpty()) return Result.Error(Reason.REQUIRED)

        val value = when (val number = readNumber(text.removePrefix("-"), dotIsDecimal = true)) {
            is Result.Error -> return number
            is Result.Ok -> number.value
        }
        return when {
            value.signum() == 0 || text.startsWith("-") -> Result.Error(Reason.NOT_POSITIVE)
            value.stripTrailingZeros().scale() > Limits.STORED_DECIMALS -> Result.Error(Reason.TOO_MANY_DECIMALS)
            // Zeros at the end count as decimals too
            else -> Result.Ok(value.setScale(minOf(value.scale(), Limits.STORED_DECIMALS)))
        }
    }

    /**
     * Drops spaces of every kind and the Arabic thousands separator, which are never
     * decimal separators, and turns every script's digits into 0 to 9.
     */
    private fun clean(input: String): String = buildString {
        for (char in input) {
            when {
                char.isWhitespace() || char == ARABIC_THOUSANDS_SEPARATOR -> Unit
                char == ARABIC_DECIMAL_SEPARATOR -> append('.')
                char.isDigit() -> append(char.digitToInt())
                else -> append(char)
            }
        }
    }

    /** Reads digits and separators, without a sign. */
    private fun readNumber(text: String, dotIsDecimal: Boolean): Result {
        if (text.none { it.isDigit() } || !text.all { it.isDigit() || it == '.' || it == ',' }) {
            return Result.Error(Reason.INVALID)
        }
        val lastSeparator = text.indexOfLast { it == '.' || it == ',' }
        if (lastSeparator < 0) return toNumber(text)

        val separator = text[lastSeparator]
        val whole = text.substring(0, lastSeparator)
        val decimals = text.substring(lastSeparator + 1)

        // The same separator twice can only be separating thousands
        if (separator in whole) {
            return if (isGrouped(text, separator)) toNumber(text.filter { it.isDigit() }) else Result.Error(Reason.INVALID)
        }

        val otherSeparator = if (separator == '.') ',' else '.'
        if (otherSeparator in whole) {
            if (!isGrouped(whole, otherSeparator)) return Result.Error(Reason.INVALID)
        } else if (decimals.length == 3 && whole.length in 1..3 && !whole.startsWith("0")) {
            if (separator != '.' || !dotIsDecimal) return Result.Error(Reason.AMBIGUOUS_SEPARATOR)
        }

        return toNumber(whole.filter { it.isDigit() }, decimals)
    }

    private fun toNumber(wholeDigits: String, decimals: String = ""): Result {
        val whole = wholeDigits.trimStart('0').ifEmpty { "0" }
        if (whole.length > Limits.TYPED_DIGITS) return Result.Error(Reason.TOO_LARGE)
        return Result.Ok(BigDecimal(if (decimals.isEmpty()) whole else "$whole.$decimals"))
    }

    /**
     * Whether [separator] cuts [text] into thousands. The groups before the last may have
     * two digits, as in "12,34,567".
     */
    private fun isGrouped(text: String, separator: Char): Boolean {
        val groups = text.split(separator)
        return groups.all { group -> group.all { it.isDigit() } } &&
            groups.first().length in 1..3 &&
            groups.last().length == 3 &&
            groups.drop(1).dropLast(1).all { it.length in 2..3 }
    }

    private const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
    private const val ARABIC_THOUSANDS_SEPARATOR = '\u066C'
}
