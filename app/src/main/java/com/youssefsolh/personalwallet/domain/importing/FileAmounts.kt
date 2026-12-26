package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.util.Limits
import java.math.BigDecimal

/** [isSure] is false when [example] and all amounts like it could mean a thousand times as much. */
class DecimalSignGuess(val sign: Char, val isSure: Boolean, val example: String? = null)

/** What stands in the cell of an amount. */
sealed interface FileAmount {
    /** With a minus where the file has one. [mark] is what stands next to the number: "€", "USD". */
    class Number(
        val value: BigDecimal,
        val mark: String,
        /** What "Cr" and "Dr" behind the number say, whatever its sign is. Null without such a word. */
        val isIn: Boolean? = null,
        val hasPlus: Boolean = false
    ) : FileAmount
    data object Empty : FileAmount
    data object TooLarge : FileAmount
    data object Unreadable : FileAmount
}

/** The digits of an amount with the separators between them, apart from its sign and its currency. */
internal class WrittenAmount(
    val number: String,
    val isNegative: Boolean,
    val mark: String,
    /** See [FileAmount.Number.isIn]. */
    val isIn: Boolean? = null,
    val hasPlus: Boolean = false
) {
    companion object {
        private const val MAX_LENGTH = 60
        private const val APOSTROPHES = "'’`´"

        /** Null when there is no number in the text, or more than one. */
        fun parse(text: String): WrittenAmount? {
            if (text.length > MAX_LENGTH) return null
            val written = text.withPlainDigits().trim()
            val number = StringBuilder()
            val mark = StringBuilder()
            var isNegative = false
            var hasPlus = false
            var hasEnded = false
            // Where in the marks the number stands
            var place = -1
            for ((index, char) in written.withIndex()) {
                val next = written.getOrNull(index + 1)
                if (char in '0'..'9' && place < 0) {
                    mark.append(' ')
                    place = mark.length
                }
                when {
                    char in '0'..'9' -> if (hasEnded) return null else number.append(char)
                    char == '.' || char == ',' -> when {
                        number.isNotEmpty() && !hasEnded -> number.append(char)
                        // ".50" is a number, and in "Rs.500" the point belongs to the letters
                        number.isEmpty() && next in '0'..'9' && mark.lastOrNull()?.isLetter() != true -> number.append('0').append(char)
                        else -> mark.append(char)
                    }
                    // Thousands may also stand apart by a space, an apostrophe or the Arabic sign for it
                    char == ARABIC_THOUSANDS || char in APOSTROPHES || char == ' ' -> {
                        if (number.isNotEmpty() && !startsWithThousand(written, index + 1)) hasEnded = true
                        if (char == ' ') mark.append(' ')
                    }
                    char == ARABIC_DECIMAL -> number.append(char)
                    char == '-' || char == '(' -> {
                        isNegative = true
                        if (number.isNotEmpty()) hasEnded = true
                    }
                    char == '+' || char == ')' -> {
                        if (char == '+') hasPlus = true
                        if (number.isNotEmpty()) hasEnded = true
                    }
                    else -> {
                        mark.append(char)
                        if (number.isNotEmpty()) hasEnded = true
                    }
                }
            }
            val digits = number.trimEnd('.', ',').toString()
            if (digits.isEmpty()) return null
            if (mark.isBlank()) return WrittenAmount(digits, isNegative, "", hasPlus = hasPlus)
            var isIn: Boolean? = null
            val rest = StringBuilder()
            for ((words, isBehind) in listOf(mark.substring(0, maxOf(place, 0)) to false, mark.substring(maxOf(place, 0)) to true)) {
                for (word in words.split(' ')) {
                    // One letter in front of a number is rather a currency
                    val direction = if (word.isEmpty()) null else word.fold().takeIf { it.length > 1 || isBehind || it.any { char -> Character.isIdeographic(char.code) } }?.let(directions::get)
                    if (direction == null) rest.append(word) else isIn = direction
                }
            }
            return WrittenAmount(digits, if (isIn == null) isNegative else !isIn, rest.toString(), isIn, hasPlus)
        }

        /** How banks say next to an amount which way it went, in the languages of the app and some others. */
        private val directions: Map<String, Boolean> = buildMap {
            fun add(isIn: Boolean, words: String) = words.split(", ").forEach { put(it.fold(), isIn) }
            add(
                true, "cr, credit, c, h, haber, abono, crédito, haben, gutschrift, avere, kredit, кредит, кт, приход, " +
                    "贷, 贷方, 收, 收入, 存, 存入, जमा, क्रेडिट, জমা, ক্রেডিট, دائن, الدائن, له, إيداع"
            )
            add(
                false, "dr, db, debit, d, s, debe, cargo, débito, soll, lastschrift, dare, debet, дебет, дт, расход, " +
                    "借, 借方, 支, 支出, 取, 取出, नामे, डेबिट, নামে, ডেবিট, مدين, المدين, عليه, سحب"
            )
        }

        private fun startsWithThousand(text: String, position: Int) =
            position + 3 <= text.length && (position until position + 3).all { text[it] in '0'..'9' } &&
                text.getOrNull(position + 3) !in '0'..'9'

        const val ARABIC_DECIMAL = '\u066B'
        const val ARABIC_THOUSANDS = '\u066C'
    }
}

/** Reads the amounts of a file, whose rows all have the same [decimalSign]: a point or a comma. */
class AmountReader(private val decimalSign: Char) {

    private val otherSign = if (decimalSign == '.') ',' else '.'

    fun read(text: String): FileAmount {
        val trimmed = text.trim()
        if (trimmed.none { it.isLetterOrDigit() }) return FileAmount.Empty
        SCIENTIFIC.matchEntire(trimmed)?.let { return scientific(it) }
        val written = WrittenAmount.parse(trimmed)
            // "n/a" and the like stand for nothing
            ?: return if (trimmed.none { it.isDigit() } && trimmed.length <= 4) FileAmount.Empty else FileAmount.Unreadable
        val (whole, decimals) = split(written.number) ?: return FileAmount.Unreadable
        val digits = whole.trimStart('0').ifEmpty { "0" }
        if (digits.length > Limits.TYPED_DIGITS) return FileAmount.TooLarge
        val value = BigDecimal(if (decimals.isEmpty()) digits else "$digits.$decimals")
        return FileAmount.Number(if (written.isNegative) value.negate() else value, written.mark, written.isIn, written.hasPlus)
    }

    /** The digits before and after the decimal sign. Null when the separators make no sense. */
    private fun split(number: String): Pair<String, String>? {
        val sign = if (WrittenAmount.ARABIC_DECIMAL in number) WrittenAmount.ARABIC_DECIMAL else decimalSign
        val point = number.lastIndexOf(sign)
        if (point >= 0 && number.indexOf(sign) != point) {
            // More than one can only separate thousands
            return if (isGrouped(number, sign)) number.filter { it.isDigit() } to "" else null
        }
        val whole = if (point < 0) number else number.substring(0, point)
        val decimals = if (point < 0) "" else number.substring(point + 1)
        if (decimals.any { !it.isDigit() }) return null
        val separators = whole.filterNot { it.isDigit() }.toSet()
        if (separators.isNotEmpty() && !(separators.size == 1 && isGrouped(whole, separators.single()))) return null
        return whole.filter { it.isDigit() } to decimals
    }

    /** "2.6117089E7", as some programs write large numbers. Always with a point. */
    private fun scientific(match: MatchResult): FileAmount {
        val exponent = match.groupValues[2].toInt()
        if (exponent > Limits.TYPED_DIGITS) return FileAmount.TooLarge
        val value = BigDecimal(match.groupValues[1]).scaleByPowerOfTen(exponent)
        return if (value.precision() - value.scale() > Limits.TYPED_DIGITS) {
            FileAmount.TooLarge
        } else {
            FileAmount.Number(if (value.scale() < 0) value.setScale(0) else value, "")
        }
    }

    companion object {
        private val SCIENTIFIC = Regex("([+-]?\\d(?:\\.\\d{1,20})?)[eE]([+-]?\\d{1,3})")

        /** Whether [separator] cuts the number into thousands. In India the groups in the middle have two digits. */
        private fun isGrouped(number: String, separator: Char): Boolean {
            val groups = number.split(separator)
            return groups.all { group -> group.all { it.isDigit() } } && groups.first().length in 1..3 &&
                groups.last().length == 3 && groups.drop(1).dropLast(1).all { it.length in 2..3 }
        }

        /**
         * Which sign the decimals follow, from all [texts] together: "12.5" and "1.234,50" leave no
         * doubt, "1,500" alone does. Then it is taken for thousands, unless [threeDecimals], as
         * dinars have them, or other numbers of the file show that it does not separate thousands.
         * When it is certain that the file does not, [hasThousands] is false, and there is no doubt.
         */
        fun findDecimalSign(texts: Sequence<String>, threeDecimals: Boolean, hasThousands: Boolean = true): DecimalSignGuess {
            var points = 0
            var commas = 0
            var doubtfulPoints = 0
            var doubtfulCommas = 0
            var hasPlainThousands = false
            var example: String? = null
            fun vote(sign: Char) = if (sign == '.') points++ else commas++
            fun other(sign: Char) = if (sign == '.') ',' else '.'
            for (text in texts) {
                val number = WrittenAmount.parse(text)?.number ?: continue
                val last = number.lastIndexOfAny(charArrayOf('.', ','))
                if (last < 0) {
                    if (number.length > 3) hasPlainThousands = true
                    continue
                }
                val sign = number[last]
                val decimals = number.length - last - 1
                when {
                    other(sign) in number -> vote(sign)
                    number.indexOf(sign) != last -> vote(other(sign))
                    decimals != 3 || last > 3 || number.startsWith('0') -> vote(sign)
                    else -> {
                        if (sign == '.') doubtfulPoints++ else doubtfulCommas++
                        example = example ?: text.trim()
                    }
                }
            }
            if (points + commas > 0) {
                return DecimalSignGuess(if (points >= commas) '.' else ',', isSure = minOf(points, commas) * 50 <= points + commas)
            }
            if (example == null) return DecimalSignGuess('.', isSure = true)
            val seen = if (doubtfulPoints >= doubtfulCommas) '.' else ','
            if (!hasThousands) return DecimalSignGuess(seen, isSure = true)
            return DecimalSignGuess(if (threeDecimals || hasPlainThousands) seen else other(seen), isSure = false, example)
        }
    }
}
