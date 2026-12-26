package com.youssefsolh.personalwallet.domain.receipt

import com.youssefsolh.personalwallet.domain.sentence.CurrencyFamilies
import com.youssefsolh.personalwallet.domain.sentence.Tokenizer.Companion.isIdeograph
import com.youssefsolh.personalwallet.domain.sentence.Tokenizer.Companion.toKey
import com.youssefsolh.personalwallet.domain.util.MoneyStyle
import java.math.BigDecimal
import java.text.Normalizer

/** What a line of a receipt is about. The first one whose words are in it names the line, so the order counts. */
internal enum class LineKind { SUBTOTAL, TAX, CHANGE, DISCOUNT, COUNT, TIP, DUE, CASH, CARD, TOTAL }

/** An amount on a line. */
internal data class LineAmount(
    val value: BigDecimal,
    /** "2 300.00" can be two thousand, or two things for three hundred each. */
    val isUnclear: Boolean = false
)

/** One line of a receipt. */
internal class ReceiptLine(
    val text: String,
    val kind: LineKind?,
    val amounts: List<LineAmount>,
    /** The currencies that the signs and codes beside its numbers can stand for, one list for each. */
    val currencies: List<List<String>>
) {
    val last: BigDecimal? get() = amounts.lastOrNull()?.value

    /** Nothing but one amount: its name may stand on the line before. */
    val isOnlyAmount: Boolean = kind == null && amounts.size == 1 && LONG_WORD.find(text) == null

    /** A name whose amount may stand on the line after. */
    val isOnlyName: Boolean = kind != null && amounts.isEmpty() && text.none { it.isDigit() }

    private companion object {
        val LONG_WORD = Regex("\\p{L}{4,}")
    }
}

/**
 * Cuts a text into lines and says what each is about. The text can come from another app, so nothing in here may take
 * long or fail, whatever is in it: it is cut to a size, and the patterns name every sign they mean, because "\d" and
 * "\w" are not the same on a phone as in a test.
 */
internal class ReceiptLines(private val decimals: Int) {

    fun of(text: String): List<ReceiptLine> = clean(text).map { line ->
        val money = line.withoutOtherNumbers()
        ReceiptLine(line, kindOf(line), amountsIn(money), currenciesIn(money))
    }

    /** The amounts of a line that is left without its dates, times and percentages. */
    private fun amountsIn(line: String): List<LineAmount> {
        if (HIDDEN_NUMBER.containsMatchIn(line)) return emptyList()
        val found = mutableListOf<LineAmount>()
        val money = line.withoutCurrencies()
        var place = 0
        while (place < money.length) {
            if (!money[place].isDigit()) {
                place++
                continue
            }
            val end = numberEnd(money, place)
            if (!isPartOfSomething(money, place, end)) {
                read(money.substring(place, end))?.let {
                    val isNegative = place > 0 && money[place - 1] in MINUS && money.getOrNull(place - 2)?.isDigit() != true
                    found += if (isNegative) it.copy(value = it.value.negate()) else it
                }
            }
            place = end
        }
        return found
    }

    /**
     * Written together with letters, a number is a code or a weight. One letter alone is a sign: a currency in front
     * of it, or the kind of tax behind it.
     */
    private fun isPartOfSomething(text: String, start: Int, end: Int): Boolean {
        val before = text.getOrNull(start - 1)
        val after = text.getOrNull(end)
        return before in PART_OF_CODE || after in PART_OF_CODE ||
            before.isJoined() && text.getOrNull(start - 2).isJoined() ||
            after.isJoined() && (text.getOrNull(end + 1).isJoined() || after?.isLowerCase() == true)
    }

    /** Arabic and Chinese put the currency right beside the number. */
    private fun Char?.isJoined() = this != null && isLetter() && !isIdeograph() && this !in '\u0600'..'\u06FF'

    private fun numberEnd(text: String, start: Int): Int {
        var end = start
        while (end < text.length) {
            val next = text.getOrNull(end + 1)
            end = when {
                text[end].isDigit() -> end + 1
                next?.isDigit() != true -> return end
                text[end] in SEPARATORS -> end + 1
                text[end] == ' ' && isThousand(text, start, end) -> end + 1
                else -> return end
            }
        }
        return end
    }

    /** Whether the space at [place] can stand between thousands: up to three digits before it, three behind. */
    private fun isThousand(text: String, start: Int, place: Int): Boolean {
        val before = text.substring(start, place).substringAfterLast(' ')
        return before.length <= 3 && before.all { it.isDigit() } &&
            (1..3).all { text.getOrNull(place + it)?.isDigit() == true } && text.getOrNull(place + 4)?.isDigit() != true
    }

    /** Only a number with exactly as many decimals as the currency has. Anything else may be a weight or a code. */
    private fun read(number: String): LineAmount? {
        val whole = if (decimals > 0) {
            val point = number.length - decimals - 1
            if (point < 1 || number[point] !in ".," || !number.substring(point + 1).all { it.isDigit() }) return null
            // The same sign can't stand for both
            number.substring(0, point).takeIf { number[point] !in it } ?: return null
        } else {
            // Without decimals only the thousands tell an amount from a number of things
            number.takeIf { it.any { sign -> !sign.isDigit() } } ?: return null
        }
        val signs = whole.filterNot { it.isDigit() }.toSet()
        if (signs.size > 1) return null
        val groups = whole.split(signs.firstOrNull() ?: ' ')
        // In India the groups before the last one have two digits
        val isGrouped = groups.size == 1 || groups.first().length in 1..3 && groups.last().length == 3 && groups.drop(1).all { it.length in 2..3 }
        val digits = groups.joinToString("")
        if (!isGrouped || digits.length > MOST_DIGITS) return null
        val value = BigDecimal(if (decimals > 0) digits + "." + number.takeLast(decimals) else digits)
        return LineAmount(value, isUnclear = ' ' in signs)
    }

    private fun currenciesIn(line: String): List<List<String>> {
        if (line.none { it.isDigit() }) return emptyList()
        val signs = CurrencySigns.signs.filter { (sign, _) -> sign.isBesideNumber(line) }
        // "R$" is not also a "$"
        return signs.filter { (sign, _) -> signs.none { (longer, _) -> longer != sign && sign in longer } }.map { it.second } +
            CODE.findAll(line).map { it.value.trim() }.filter { it in CurrencySigns.codes }.map { listOf(it) }
    }

    private fun String.isBesideNumber(line: String): Boolean {
        var place = line.indexOf(this)
        while (place >= 0) {
            val before = line.substring(0, place).trimEnd().lastOrNull()
            val after = line.substring(place + length).trimStart().firstOrNull { it != '-' && it != '.' }
            val isWord = first().isLetter() && line.getOrNull(place - 1)?.isLetter() == true || last().isLetter() && line.getOrNull(place + length)?.isLetter() == true
            if (!isWord && (before?.isDigit() == true || after?.isDigit() == true)) return true
            place = line.indexOf(this, place + 1)
        }
        return false
    }

    private fun String.withoutCurrencies(): String {
        var line = this
        CurrencySigns.signs.forEach { (sign, _) -> if (sign in line) line = line.replaceCurrency(sign) }
        return SIGNS_BEFORE_NUMBER.replace(CODE.replace(line) { if (it.value.trim() in CurrencySigns.codes) " " else it.value }, " ")
    }

    /** Takes away a sign, but not letters that are part of a word. */
    private fun String.replaceCurrency(sign: String): String =
        if (sign.none { it.isLetter() } || sign.isBesideNumber(this)) replace(sign, " ") else this

    companion object {
        const val MAX_LENGTH = 20_000
        private const val MOST_LINES = 400
        private const val LONGEST_LINE = 200
        private const val MOST_DIGITS = 9

        private const val SEPARATORS = ".,'\u2019"
        private const val MINUS = "-\u2212\u2013"
        /** "?" stands for a digit that could not be read for sure. */
        private val PART_OF_CODE = setOf('/', '_', '?')

        /** "**** 1234": the end of a card number. "***45.90" is an amount with nothing left out. */
        private val HIDDEN_NUMBER = Regex("[*xX\u2022]{3,}[ -]?[0-9]{2,}(?![0-9.,])")
        private val DATE_OR_TIME = Regex("[0-9]{1,4} ?[-/.\u5E74] ?[0-9]{1,2} ?[-/.\u6708] ?[0-9]{1,4}(?![0-9.,])\u65E5?(?: {1,3}[0-2]?[0-9][.][0-5][0-9](?![0-9.,]))?|[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?")
        private val PERCENT = Regex("[0-9]{1,3}(?:[.,][0-9]{1,3})? ?[%\u066A]|[%\u066A] ?[0-9]{1,3}(?:[.,][0-9]{1,3})?")
        private val SIGNS_BEFORE_NUMBER = Regex("[=#+] ?(?=[0-9])")
        private val CODE = Regex("(?<![A-Za-z])[A-Z]{3}(?= ?-?[0-9])|(?<=[0-9]) ?[A-Z]{3}(?![A-Za-z])")

        /** Digits of two alphabets in one number: a sign beside it was taken for a digit. */
        private val MIXED_DIGITS = Regex("[0-9][.,]?[\u0660-\u0669\u06F0-\u06F9\u0966-\u096F\u09E6-\u09EF]|[\u0660-\u0669\u06F0-\u06F9\u0966-\u096F\u09E6-\u09EF][.,]?[0-9]")

        private fun String.withoutOtherNumbers(): String =
            PERCENT.replace(DATE_OR_TIME.replace(this, " | "), " | ")

        /** The lines of a text with plain digits, without what can't be seen. */
        fun clean(text: String): List<String> =
            text.take(MAX_LENGTH).lineSequence().take(MOST_LINES).map(::cleanLine).filter { it.isNotEmpty() }.toList()

        private fun cleanLine(line: String): String {
            val cut = HARD_SPACE.replace(line.take(LONGEST_LINE), "\u2019")
            val plain = Normalizer.normalize(cut, Normalizer.Form.NFKC).take(LONGEST_LINE)
            val hasMixed = MIXED_DIGITS.containsMatchIn(plain)
            return buildString(plain.length) {
                for (char in plain) {
                    when {
                        char.isDigit() -> append(if (hasMixed) '?' else Character.digit(char, 10).digitToChar())
                        char == '\u066B' -> append('.')
                        char == '\u066C' || char == '\u060C' -> append(',')
                        char.isWhitespace() -> append(' ')
                        MoneyStyle.isInvisible(char) || char.isISOControl() -> Unit
                        else -> append(char)
                    }
                }
            }.replace(SPACES, " ").trim()
        }

        private val SPACES = Regex(" {2,}")

        /** Between thousands, where it can't be the gap between two numbers. */
        private val HARD_SPACE = Regex("(?<=[0-9])[\u00A0\u202F\u2009](?=[0-9]{3}(?![0-9]))")

        fun kindOf(line: String): LineKind? = ReceiptVocabulary.kindOf(line)
    }
}

/** The signs and codes of currencies, with what they can stand for. The longest first: "US$" before "$". */
private object CurrencySigns {
    val signs: List<Pair<String, List<String>>> by lazy {
        (CurrencyFamilies.signs + listOf("\u0631.\u0633" to "SAR", "\u062F.\u0643" to "KWD", "\u062C.\u0645" to "EGP", "\u062F.\u0625" to "AED", "\u0440\u0443\u0431" to "ruble", "\u5143" to "yuan", "Rs." to "rupee", "RS" to "rupee", "RP" to "rupiah", "rp" to "rupiah"))
            // Pesos are written with the sign of the dollar as well
            .map { (sign, name) -> sign to CurrencyFamilies.codesOf(name) + if (name == "dollar") CurrencyFamilies.codesOf("peso") else emptyList() }
            .sortedByDescending { it.first.length }
    }

    val codes: Set<String> by lazy { signs.flatMap { it.second }.toSet() + CurrencyFamilies.allCodes }
}

/** The words of all languages, made ready for looking things up. */
internal object ReceiptVocabulary {

    private class Words(entries: List<String>) {
        private val all = entries.filterNot(::isChinese).map(::wordsOf).distinct()
        val single: Set<String> = all.filter { it.size == 1 }.map { it[0] }.toSet()
        val phrases: List<List<String>> = all.filter { it.size > 1 }
        val chinese: List<String> = entries.filter(::isChinese).map { it.toKey() }

        /** Long single words are also known with one wrong letter, as they come out of a picture. */
        val long: List<String> = single.filter { it.length >= LONG }

        fun isIn(line: Line): Boolean =
            chinese.any { it in line.withoutSpaces } ||
                line.words.any { it in single } ||
                line.words.size > 1 && phrases.any { phrase -> line.words.indices.any { phrase.fits(line.words, it) } } ||
                line.words.any { word -> word.length >= LONG && word !in NOT_ALIKE && long.any { isAlike(it, word) } }

        /** In a phrase one word tells about the other, so a wrong letter in a long one does no harm. */
        private fun List<String>.fits(words: List<String>, place: Int) = place + size <= words.size &&
            indices.all { this[it] == words[place + it] || this[it].length >= LONG && isAlike(this[it], words[place + it]) }
    }

    private class Line(text: String) {
        val words = wordsOf(text)
        val withoutSpaces = text.toKey().replace(" ", "")
    }

    private val byKind: Map<LineKind, Words> by lazy {
        LineKind.entries.associateWith { kind -> Words(ReceiptWords.all.flatMap { it.listFor(kind).pieces() }) }
    }
    private val withTax by lazy { Words(ReceiptWords.all.flatMap { it.withTax.pieces() }) }
    private val otherDay by lazy { Words(ReceiptWords.all.flatMap { it.otherDay.pieces() }) }

    fun kindOf(text: String): LineKind? {
        val line = Line(text)
        if (line.withoutSpaces.none { it.isLetter() }) return null
        val kind = LineKind.entries.firstOrNull { byKind.getValue(it).isIn(line) }
        // "Total incl. tax" is a total, and "Total excl. tax" is a subtotal
        val isTotal = kind == LineKind.TAX && byKind.getValue(LineKind.TOTAL).isIn(line) && withTax.isIn(line)
        return if (isTotal) LineKind.DUE else kind
    }

    /** Whether a date on this line is another one than that of the purchase. */
    fun namesOtherDay(text: String): Boolean = otherDay.isIn(Line(text))

    private fun ReceiptWords.listFor(kind: LineKind): String = when (kind) {
        LineKind.SUBTOTAL -> subtotal
        LineKind.TAX -> tax
        LineKind.CHANGE -> change
        LineKind.DISCOUNT -> discount
        LineKind.COUNT -> count
        LineKind.TIP -> tip
        LineKind.CASH -> cash
        LineKind.CARD -> card
        LineKind.DUE -> due
        LineKind.TOTAL -> total
    }

    /** The words of a text, by which they are compared. The points in "T.T.C." do not cut it. */
    fun wordsOf(text: String): List<String> {
        // Persian has letters of its own for two Arabic ones, and a reader of pictures can't tell them apart
        val key = text.replace('\u06CC', '\u064A').replace('\u06A9', '\u0643').toKey()
        val words = mutableListOf<String>()
        val word = StringBuilder()
        key.forEachIndexed { place, char ->
            val isPoint = char == '.' && key.getOrNull(place - 1)?.isLetter() == true && key.getOrNull(place + 1)?.isLetter() == true
            when {
                char.isLetter() || char.isMark() -> word.append(char)
                isPoint -> Unit
                word.isNotEmpty() -> {
                    words += word.toString()
                    word.clear()
                }
            }
        }
        if (word.isNotEmpty()) words += word.toString()
        return words
    }

    private fun Char.isMark() = category == CharCategory.NON_SPACING_MARK || category == CharCategory.COMBINING_SPACING_MARK

    private fun isChinese(text: String) = text.any { it.isIdeograph() }

    /** The same but for one letter that is another one, too many or missing. */
    private fun isAlike(one: String, other: String): Boolean {
        if (one == other) return true
        val (short, long) = if (one.length <= other.length) one to other else other to one
        if (long.length - short.length > 1) return false
        val start = short.indices.firstOrNull { short[it] != long[it] } ?: return true
        val rest = long.substring(start + 1)
        return rest == short.substring(if (short.length == long.length) start + 1 else start)
    }

    private fun String.pieces(): List<String> = split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private const val LONG = 5

    /** One letter away from a word of the lists, and something else. */
    private val NOT_ALIKE = setOf("charge", "chance", "vista", "monte", "cards")
}
