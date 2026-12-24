package com.youssefsolh.personalwallet.domain.util

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * How amounts are written in a language and a country: the digits, the separators, and the
 * places of the symbol and the minus.
 *
 * It is read off an amount that the system has written, because the system knows this for every
 * country. The app then writes amounts itself, so that a list, a field someone types in and the
 * reading of what was typed can't differ from each other.
 */
data class MoneyStyle(
    val decimalSeparator: Char,
    /** Null where nothing separates the thousands. */
    val groupingSeparator: Char?,
    private val zero: Char = '0',
    /** How many digits the last group has and the ones before it: 3 and 2 in India, else 3 and 3. */
    private val lastGroup: Int = 3,
    private val otherGroups: Int = 3,
    /** How many digits must be left for the first group. With 2, "1234" is written without a separator. */
    private val firstGroup: Int = 1,
    private val minus: Char = '-',
    /** The minus stands between the symbol and the number, as in "€ -5,00". */
    private val minusAtNumber: Boolean = false,
    val symbolFirst: Boolean = true,
    private val hasGap: Boolean = false,
    /** The language is written from right to left. Numbers are not, in any language. */
    val rightToLeft: Boolean = false
) {
    /** The plain text of a number the way it is shown, and which places in the two belong together. */
    class Shown(
        val text: String,
        /** For every place in the plain text (before each character, and at the end) the same place in [text]. */
        private val places: IntArray,
        /** Where each character of the plain text went. */
        private val characters: IntArray
    ) {
        fun toShown(place: Int): Int = places[place.coerceIn(places.indices)]

        /** Next to a separator both sides belong to the same place in the plain text. */
        fun toPlain(place: Int): Int = characters.count { it < place }
    }

    /**
     * Writes a plain number, such as "-1234.5", with the digits and separators of this style.
     * The number may be unfinished, as it is while someone types: "1234." or "-".
     */
    fun show(plain: String): Shown {
        val start = if (plain.startsWith('-')) 1 else 0
        val point = plain.indexOf('.').let { if (it < 0) plain.length else it }
        val places = IntArray(plain.length + 1)
        val characters = IntArray(plain.length)
        val text = StringBuilder(plain.length + plain.length / 2)
        plain.forEachIndexed { index, char ->
            // Behind the digit in front of a separator, not behind the separator: that is where
            // the cursor is expected after typing the digit
            places[index] = text.length
            if (index > start && index < point && isGroupStart(digits = point - start, left = point - index)) {
                text.append(groupingSeparator)
            }
            characters[index] = text.length
            text.append(
                when (char) {
                    '-' -> minus
                    '.' -> decimalSeparator
                    else -> zero + (char - '0')
                }
            )
        }
        places[plain.length] = text.length
        return Shown(text.toString(), places, characters)
    }

    private fun isGroupStart(digits: Int, left: Int): Boolean =
        groupingSeparator != null && digits >= lastGroup + firstGroup &&
            left >= lastGroup && (left - lastGroup) % otherGroups == 0

    /** The symbol for a place of its own next to a number, with the gap that belongs between them. */
    fun besideNumber(symbol: String): String =
        symbol.trim().let { mark -> if (symbolFirst) mark + gapBeside(mark) else gapBeside(mark) + mark }

    /** Only a sign like "$" stands right next to the number: "$5", but "Rp 5" and "S/ 5". */
    private fun gapBeside(mark: String): String {
        val side = if (symbolFirst) mark.last() else mark.first()
        return if (hasGap || side.category != CharCategory.CURRENCY_SYMBOL) NO_BREAK_SPACE else ""
    }

    /**
     * Puts an amount together from its [number] (a plain one without a minus), a [sign] and the
     * [symbol].
     */
    fun compose(number: String, sign: Char?, symbol: String): String {
        val digits = show(number).text
        val shownSign = (if (sign == '-') minus else sign)?.toString().orEmpty()
        val mark = symbol.trim()
        if (mark.isEmpty()) return if (rightToLeft) leftToRight(shownSign + digits) else shownSign + digits

        val gap = gapBeside(mark)
        return when {
            // Each piece keeps its own direction. Without that the sign, the symbol and the number
            // would each find a place of their own: "-$84.30" becomes "$84.30-". One direction for
            // the whole amount is not enough: Android then mixes up the second amount in a line
            rightToLeft -> {
                val amount = leftToRight(shownSign + digits)
                val pieces = if (symbolFirst) ownDirection(mark) + gap + amount else amount + gap + ownDirection(mark)
                RIGHT_TO_LEFT_START + pieces + ISOLATE_END
            }
            else -> {
                val shownMark = if (mark.any { it.isRightToLeft() }) ownDirection(mark) else mark
                when {
                    !symbolFirst -> shownSign + digits + gap + shownMark
                    minusAtNumber -> shownMark + gap + shownSign + digits
                    else -> shownSign + shownMark + gap + digits
                }
            }
        }
    }

    companion object {
        private val RIGHT_TO_LEFT_LANGUAGES = setOf("ar", "fa", "he", "iw", "ur", "ps", "ckb", "sd", "ug", "yi", "ji", "dv")
        private const val NO_BREAK_SPACE = "\u00A0"
        private const val LEFT_TO_RIGHT_START = "\u2066"
        private const val RIGHT_TO_LEFT_START = "\u2067"
        private const val OWN_DIRECTION_START = "\u2068"
        private const val ISOLATE_END = "\u2069"

        /** Stands for the symbol while the style is read off: the general sign for a currency. */
        private const val ANY_CURRENCY = "\u00A4"

        /** What a minus looks like, depending on the language. */
        internal const val MINUS_SIGNS = "-\u2212\u2010\u2011\u2012\u2013\uFE63\uFF0D"

        /** Invisible characters that some languages put into numbers to keep them in order. */
        internal fun isInvisible(char: Char): Boolean = char.category == CharCategory.FORMAT

        /** Read off once for each language and country: it takes longer than writing hundreds of amounts. */
        private val known = ConcurrentHashMap<Locale, MoneyStyle>()

        fun of(locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): MoneyStyle =
            known.getOrPut(locale) { readFrom(locale) }

        private fun readFrom(locale: Locale): MoneyStyle {
            val format = NumberFormat.getCurrencyInstance(locale)
            if (format is DecimalFormat) {
                format.decimalFormatSymbols = format.decimalFormatSymbols.apply { currencySymbol = ANY_CURRENCY }
            }
            format.minimumFractionDigits = 2
            format.maximumFractionDigits = 2
            return read(
                long = format.format(BigDecimal("1234567890.12")),
                short = format.format(BigDecimal("-1234.56")),
                rightToLeft = locale.language in RIGHT_TO_LEFT_LANGUAGES
            )
        }

        /** [long] is 1234567890.12 and [short] is -1234.56 with some symbol, as the system has written them. */
        internal fun read(long: String, short: String, rightToLeft: Boolean): MoneyStyle {
            val amount = long.filterNot(::isInvisible)
            val number = numberIn(amount)
            // Digits that take two characters each, in a script that few languages are written in
            if (number.isEmpty()) return MoneyStyle(decimalSeparator = '.', groupingSeparator = ',', rightToLeft = rightToLeft)
            val separators = number.filterNot { it.isDigit() }
            // From the end: the decimals, the last group, and one like all the others
            val groups = number.split(*separators.toCharArray()).map { it.length }.asReversed()

            val front = amount.substringBefore(number)
            val symbolFirst = front.isNotBlank()
            val negative = short.filterNot(::isInvisible)
            val minus = negative.indexOfFirst { it in MINUS_SIGNS }
            return MoneyStyle(
                decimalSeparator = separators.lastOrNull() ?: '.',
                groupingSeparator = separators.firstOrNull().takeIf { separators.length > 1 },
                zero = number.first() - number.first().digitToInt(),
                lastGroup = groups.getOrElse(1) { 3 },
                otherGroups = if (groups.size > 3) groups[2] else 3,
                firstGroup = if (numberIn(negative).count { !it.isDigit() } > 1) 1 else 2,
                minus = if (minus < 0) '-' else negative[minus],
                minusAtNumber = symbolFirst && minus > 0 && minus < negative.indexOfFirst { it.isDigit() },
                symbolFirst = symbolFirst,
                hasGap = (if (symbolFirst) front.last() else amount.substringAfter(number).firstOrNull())?.isWhitespace() == true,
                rightToLeft = rightToLeft
            )
        }

        /** From the first digit to the last one. */
        private fun numberIn(text: String): String = text.dropWhile { !it.isDigit() }.dropLastWhile { !it.isDigit() }

        private fun leftToRight(text: String) = LEFT_TO_RIGHT_START + text + ISOLATE_END

        private fun ownDirection(text: String) = OWN_DIRECTION_START + text + ISOLATE_END
    }
}

/**
 * A letter of a script such as Arabic or Hebrew. Not by the directionality that Kotlin offers: that
 * fails for the invisible marks around a text that keeps its own direction, which newer versions of
 * Java and Android know.
 */
internal fun Char.isRightToLeft(): Boolean = when (Character.getDirectionality(this)) {
    Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
    else -> false
}
