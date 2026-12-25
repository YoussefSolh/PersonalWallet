package com.youssefsolh.personalwallet.domain.util

import java.math.BigDecimal

/**
 * Reads amounts straight to [BigDecimal], never through Double.
 *
 * People write numbers with the digits and separators of their country, of the country they come
 * from, or of the keyboard at hand. All of them are understood:
 * - with both "." and ",", the last one is the decimal separator ("1,234.50" and "1.234,50");
 * - the same one more than once is a thousands separator ("1,500,000", "12,34,567");
 * - spaces and apostrophes only ever separate thousands ("1 500", "1'500");
 * - Arabic has separators of its own, one for each purpose.
 *
 * That leaves one separator in front of three digits, as in "1,500". In a currency with fewer
 * than three decimals these can only be thousands. In one with three, such as the Kuwaiti dinar,
 * it is read the way the user's own number format writes it.
 */
object MoneyParser {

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

    /**
     * Reads an amount as a person writes it, in a currency with [decimals] decimals. The value
     * has exactly that many.
     *
     * [Reason.AMBIGUOUS_SEPARATOR] is left for a currency with three decimals and a separator
     * that is not in use where the user lives: "1.500" could then be either.
     */
    fun parse(
        input: String,
        decimals: Int,
        allowZero: Boolean = false,
        allowNegative: Boolean = false,
        style: MoneyStyle = MoneyStyle.of()
    ): Result {
        if (input.length > MAX_LENGTH) return Result.Error(Reason.TOO_LARGE)
        val text = clean(input)
        if (text.isEmpty()) return Result.Error(Reason.REQUIRED)

        val value = when (val number = readNumber(withoutSign(text)) { isDecimal(it, decimals, style) }) {
            is Result.Error -> return number
            is Result.Ok -> if (text.startsWith("-")) number.value.negate() else number.value
        }
        return when {
            value.decimalsNeeded() > decimals -> Result.Error(Reason.TOO_MANY_DECIMALS)
            value.signum() < 0 && !allowNegative -> Result.Error(Reason.NOT_POSITIVE)
            value.signum() == 0 && !allowZero -> Result.Error(Reason.NOT_POSITIVE)
            else -> Result.Ok(value.setScale(decimals))
        }
    }

    /**
     * Reads the plain text that an amount field keeps, see [AmountInput]. There "." always stands
     * in front of the decimals, whatever the language. Any other text is read like one that a
     * person has written.
     */
    fun parsePlain(
        text: String,
        decimals: Int,
        allowZero: Boolean = false,
        allowNegative: Boolean = false
    ): Result {
        if (text.length > MAX_LENGTH) return Result.Error(Reason.TOO_LARGE)
        return parse(text, decimals, allowZero, allowNegative, if (isPlain(text)) PLAIN else MoneyStyle.of())
    }

    /** The parsed value, or null when [text] is not a valid amount. */
    fun parsePlainOrNull(
        text: String,
        decimals: Int,
        allowZero: Boolean = false,
        allowNegative: Boolean = false
    ): BigDecimal? = (parsePlain(text, decimals, allowZero, allowNegative) as? Result.Ok)?.value

    /**
     * Parses an exchange rate from a field's plain text: a number above zero with as many
     * decimals as it needs.
     *
     * Three decimals are common in rates, so "1.085" is taken at its word. "89,500" is
     * still refused, because it is more likely to be thousands.
     */
    fun parseRate(input: String): Result {
        if (input.length > MAX_LENGTH) return Result.Error(Reason.TOO_LARGE)
        val text = clean(input)
        if (text.isEmpty()) return Result.Error(Reason.REQUIRED)

        val value = when (val number = readNumber(withoutSign(text)) { if (it == '.') true else null }) {
            is Result.Error -> return number
            is Result.Ok -> number.value
        }
        return when {
            value.signum() == 0 || text.startsWith("-") -> Result.Error(Reason.NOT_POSITIVE)
            value.decimalsNeeded() > Limits.STORED_DECIMALS -> Result.Error(Reason.TOO_MANY_DECIMALS)
            // Zeros at the end count as decimals too
            else -> Result.Ok(value.setScale(minOf(value.scale(), Limits.STORED_DECIMALS)))
        }
    }

    /**
     * Finds the number in a text that was pasted, such as "EGP 1,500.00", and returns it as plain
     * text: "1500.00". Null when there is none, or more than one.
     *
     * With [decimals] null it is a number with as many as it needs, such as an exchange rate.
     */
    fun toPlain(input: String, decimals: Int?, style: MoneyStyle = MoneyStyle.of()): String? {
        if (input.length > MAX_LENGTH) return null
        val text = clean(input)
        val first = text.indexOfFirst { it.isDigit() }
        if (first < 0) return null
        val front = text.substring(0, first)
        // ".5" has a separator in front, but in "Rs.500" it belongs to the symbol
        val start = if (front.lastOrNull() in DECIMAL_SEPARATORS && front.dropLast(1).none { it.isLetter() }) first - 1 else first
        val number = readNumber(text.substring(start, text.indexOfLast { it.isDigit() } + 1)) { separator ->
            // Whatever is made of it is on the screen at once, so an unclear one need not be refused
            isDecimal(separator, decimals ?: MANY_DECIMALS, style) ?: true
        }
        val sign = front.filterNot { it == ' ' }.let { if (it.startsWith("-") || it.endsWith("-")) "-" else "" }
        return (number as? Result.Ok)?.let { sign + it.value.toPlainString() }
    }

    /** Whether the text is one that [AmountInput] has written. It may be unfinished, like "12.". */
    fun isPlain(text: String): Boolean = PLAIN_TEXT.matches(text)

    /** One character of a number the way [readNumber] knows it. */
    internal fun normalize(char: Char): Char = when {
        char.isDigit() -> '0' + char.digitToInt()
        char.isWhitespace() -> ' '
        char in MoneyStyle.MINUS_SIGNS -> '-'
        char in APOSTROPHES -> '\''
        // The commas of Arabic and Adlam, and both separators of Chinese keyboards
        char == '\u060C' || char == '\u2E41' || char == '\uFF0C' -> ','
        char == '\uFF0E' -> '.'
        else -> char
    }

    private fun clean(input: String): String =
        input.filterNot(MoneyStyle::isInvisible).map(::normalize).joinToString("").trim()

    private fun withoutSign(text: String): String = text.removePrefix("-").removePrefix("+").trimStart()

    /** Whether the only separator in a number stands for decimals when three digits follow. Null when nobody can tell. */
    private fun isDecimal(separator: Char, decimals: Int, style: MoneyStyle): Boolean? = when {
        style === PLAIN -> true
        decimals < MANY_DECIMALS -> false
        separator == style.decimalSeparator -> true
        separator == style.groupingSeparator -> false
        // Where Arabic digits are used, people write "1.500" when they write a dinar and a half with others
        style.decimalSeparator == ARABIC_DECIMAL_SEPARATOR && separator == '.' -> true
        else -> null
    }

    /**
     * Reads digits and separators, without a sign. [isDecimal] is asked about a separator that
     * could be either; see there.
     */
    private fun readNumber(text: String, isDecimal: (Char) -> Boolean?): Result {
        if (text.none { it.isDigit() } || !text.all { it.isDigit() || it in DECIMAL_SEPARATORS || it in THOUSANDS_SEPARATORS }) {
            return Result.Error(Reason.INVALID)
        }
        val lastSeparator = text.indexOfLast { it in DECIMAL_SEPARATORS }
        // The same separator twice can only be separating thousands
        if (lastSeparator < 0 || text[lastSeparator] in text.substring(0, lastSeparator)) return readThousands(text)

        val separator = text[lastSeparator]
        val whole = text.substring(0, lastSeparator)
        val decimals = text.substring(lastSeparator + 1)
        if (!decimals.all { it.isDigit() }) return Result.Error(Reason.INVALID)

        if (!whole.all { it.isDigit() }) {
            if (!isGrouped(whole)) return Result.Error(Reason.INVALID)
        } else if (
            decimals.length == 3 && whole.length in 1..3 && !whole.startsWith("0") && separator != ARABIC_DECIMAL_SEPARATOR
        ) {
            if (!(isDecimal(separator) ?: return Result.Error(Reason.AMBIGUOUS_SEPARATOR))) return toNumber(whole + decimals)
        }
        return toNumber(whole.filter { it.isDigit() }, decimals)
    }

    private fun readThousands(text: String): Result =
        if (text.all { it.isDigit() } || isGrouped(text)) toNumber(text.filter { it.isDigit() }) else Result.Error(Reason.INVALID)

    private fun toNumber(wholeDigits: String, decimals: String = ""): Result {
        val whole = wholeDigits.trimStart('0').ifEmpty { "0" }
        if (whole.length > Limits.TYPED_DIGITS) return Result.Error(Reason.TOO_LARGE)
        return Result.Ok(BigDecimal(if (decimals.isEmpty()) whole else "$whole.$decimals"))
    }

    /**
     * Whether one kind of separator cuts [text] into thousands. The groups before the last may
     * have two digits, as in "12,34,567".
     */
    private fun isGrouped(text: String): Boolean {
        val separator = text.first { !it.isDigit() }
        val groups = text.split(separator)
        return separator != ARABIC_DECIMAL_SEPARATOR &&
            groups.all { group -> group.all { it.isDigit() } } &&
            groups.first().length in 1..3 &&
            groups.last().length == 3 &&
            groups.drop(1).dropLast(1).all { it.length in 2..3 }
    }

    /** From here on three digits can be decimals. */
    internal const val MANY_DECIMALS = 3

    internal const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
    private const val ARABIC_THOUSANDS_SEPARATOR = '\u066C'

    /** The ones that can stand in front of decimals, and the ones that never do. */
    internal const val DECIMAL_SEPARATORS = ".,$ARABIC_DECIMAL_SEPARATOR"
    internal const val THOUSANDS_SEPARATORS = " '$ARABIC_THOUSANDS_SEPARATOR"

    /** What Swiss formatting and keyboards write between thousands. */
    private const val APOSTROPHES = "'\u2019\u02BC\u00B4`"

    private val PLAIN_TEXT = Regex("-?[0-9]*[.]?[0-9]*")
    private val PLAIN = MoneyStyle(decimalSeparator = '.', groupingSeparator = null)
}

private operator fun String.contains(char: Char?): Boolean = char != null && indexOf(char) >= 0
