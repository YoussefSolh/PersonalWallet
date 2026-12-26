package com.youssefsolh.personalwallet.domain.sentence

import java.math.BigDecimal

/** A number in a sentence, from the token [first] to before [end]. */
internal class FoundNumber(
    val first: Int,
    val end: Int,
    /** Null when the digits are no number: "05.12.2026". */
    val value: BigDecimal?,
    /** Written with decimals, or said with them. */
    val hasDecimals: Boolean,
    /** Said as a word. */
    val isWord: Boolean
)

/**
 * Finds the numbers of a sentence, in digits and in words, and puts together those that are one:
 * "two hundred and fifty", "20 thousand".
 */
internal class NumberFinder(
    private val vocabulary: Vocabulary,
    /** Reads digits the way amounts are read. */
    private val readDigits: (String) -> BigDecimal?
) {
    private val words = vocabulary.words
    private val joins = words.numberJoins.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun find(tokens: List<Token>, isFree: (Int) -> Boolean): List<FoundNumber> {
        val found = mutableListOf<FoundNumber>()
        var place = 0
        while (place < tokens.size) {
            val number = if (isFree(place)) numberAt(tokens, place, isFree) else null
            if (number != null) found += number
            place = number?.end ?: (place + 1)
        }
        return (if (words.pairsAreDecimals) joinPairs(found) else found).filterNot { it.isWord && it.value == SHOP }
    }

    /** "Three fifty" and "twelve ninety nine". Of more numbers in a row the last two belong together. */
    private fun joinPairs(numbers: List<FoundNumber>): List<FoundNumber> {
        val joined = mutableListOf<FoundNumber>()
        for (number in numbers.asReversed()) {
            val next = joined.lastOrNull()
            val value = number.value
            val cents = next?.value
            val isPair = next != null && value != null && cents != null && number.end == next.first && number.isWord && next.isWord &&
                !number.hasDecimals && !next.hasDecimals && value.toInt() in 1..99 && cents.toInt() in 10..99
            if (isPair) {
                joined[joined.lastIndex] = FoundNumber(number.first, next!!.end, value!! + cents!!.movePointLeft(2), hasDecimals = true, isWord = true)
            } else {
                joined += number
            }
        }
        return joined.asReversed()
    }

    private fun numberAt(tokens: List<Token>, first: Int, isFree: (Int) -> Boolean): FoundNumber? {
        val sum = Sum()
        var place = first
        val token = tokens[first]
        if (token.isNumber) {
            val value = readDigits(token.text)
            if (value == null) return FoundNumber(first, first + 1, null, hasDecimals = false, isWord = false)
            sum.start(value)
            place++
        }
        val hasDigits = token.isNumber
        var end = place
        var fraction: BigDecimal? = null
        while (place < tokens.size && isFree(place)) {
            val before = vocabulary.fractionsBefore.at(tokens, place)
            if (before != null && fraction == null) {
                fraction = before.value
                place += before.length
                continue
            }
            val word = vocabulary.numbers.at(tokens, place)
            // "5 k": thousands, or something else. Only not five
            val isScaleApart = word != null && !sum.isEmpty && word.value.value >= THOUSAND && !canStandAt(tokens, place, word.length)
            // "Такси 510 к 9 утра": there it is "to"
            if (isScaleApart && tokens.getOrNull(place + 1)?.isNumber == true) break
            if (isScaleApart) {
                return FoundNumber(first, place + word!!.length, null, hasDecimals = false, isWord = !hasDigits)
            }
            // "3 thousand 500"
            val digits = tokens[place].takeIf { it.isNumber && sum.hasScale && end == place }?.let { readDigits(it.text) }
            if (tokens[place].isNumber && fraction != null && sum.isEmpty) {
                sum.start((readDigits(tokens[place].text) ?: break) + fraction)
                place++
            } else if (word != null && canStandAt(tokens, place, word.length) && (sum.isEmpty || !tokens[place].beginsAnew()) &&
                sum.add(word.value, afterJoin = place > end || tokens[place].hasJoin(), fraction)
            ) {
                place += word.length
            } else if (digits != null && sum.add(NumberWord(digits, NumberWord.Kind.PLAIN), afterJoin = false, null)) {
                place++
            } else {
                // One join between two numbers, and nothing more
                val join = if (place == end && !sum.isEmpty) vocabulary.numberJoins.at(tokens, place) else null
                val fractionAfter = if (place == end && !sum.isEmpty) vocabulary.fractionsAfter.at(tokens, place) else null
                if (fractionAfter != null && sum.addFraction(fractionAfter.value)) {
                    place += fractionAfter.length
                    end = place
                    continue
                }
                if (join == null || join.length != 1 && tokens[place].isNumber) break
                place += join.length
                continue
            }
            fraction = null
            end = place
        }
        if (sum.isEmpty) return null
        if (words.lastDigitIsTenth) sum.finish()
        // "A million two hundred" is 1,200,000 to some
        if (sum.isUnclear) return FoundNumber(first, end, null, hasDecimals = false, isWord = !hasDigits)
        if (hasDigits && end == first + 1) {
            return FoundNumber(first, end, sum.total, hasDecimals = hasDecimalsIn(token.text, sum.total), isWord = false)
        }
        return withSpokenDecimals(tokens, FoundNumber(first, end, sum.total, hasDecimals = sum.total.stripTrailingZeros().scale() > 0, isWord = !hasDigits), isFree)
    }

    /** "k" and other short ones only count right behind their digits, or they would be anything. */
    private fun canStandAt(tokens: List<Token>, place: Int, length: Int): Boolean {
        val token = tokens[place]
        if (length > 1 || token.kind != TokenKind.WORD || token.key.length > 2) return true
        val isBehindDigits = place > 0 && tokens[place - 1].isNumber
        if (token.key.length == 1) return token.isGlued && isBehindDigits
        // "38 тр", but not "тр 38"
        return isBehindDigits || (vocabulary.numbers.at(tokens, place)?.value?.value ?: BigDecimal.ZERO) < THOUSAND
    }

    /** "And twenty" as one word, as Arabic writes it. */
    private fun Token.hasJoin(): Boolean = forms.size > 1 && joins.any { key.startsWith(it) }

    /** "For twenty" as one word: that is another number than the one before it. */
    private fun Token.beginsAnew(): Boolean = forms.size > 1 && !hasJoin() && vocabulary.numbers.at(listOf(withKeyOnly()), 0) == null

    private fun Token.withKeyOnly() = Token(start, end, text, kind, isGlued, listOf(key))

    /** "Three point five" and "tres con cincuenta". */
    private fun withSpokenDecimals(tokens: List<Token>, whole: FoundNumber, isFree: (Int) -> Boolean): FoundNumber {
        if (whole.hasDecimals || !whole.isWord) return whole
        val point = vocabulary.pointWords.at(tokens, whole.end)
        val join = vocabulary.decimalJoins.at(tokens, whole.end)
        var place = whole.end + (point ?: join ?: return whole).length
        if (point != null) {
            val digits = StringBuilder()
            while (place < tokens.size && isFree(place)) {
                val word = vocabulary.numbers.at(tokens, place) ?: break
                val value = word.value.value.toInt()
                // "Point fifty" is one word for both digits
                if (word.value.kind != NumberWord.Kind.PLAIN || value !in 0..9 && (digits.isNotEmpty() || value !in 10..99)) break
                digits.append(value)
                place += word.length
                if (value > 9) break
            }
            if (digits.isEmpty()) return whole
            return FoundNumber(whole.first, place, whole.value!! + BigDecimal("0.$digits"), hasDecimals = true, isWord = true)
        }
        val cents = tokens.getOrNull(place)?.takeIf { isFree(place) }?.let { numberAt(tokens, place, isFree) } ?: return whole
        val value = cents.value ?: return whole
        if (cents.hasDecimals || value.toInt() !in 10..99 || whole.value!!.toInt() !in 1..99) return whole
        return FoundNumber(whole.first, cents.end, whole.value + value.movePointLeft(2), hasDecimals = true, isWord = true)
    }

    private fun hasDecimalsIn(text: String, value: BigDecimal): Boolean {
        val last = text.indexOfLast { !it.isDigit() }
        return last >= 0 && text.length - last - 1 <= value.scale() && value.toBigInteger().toString().length <= text.take(last).count { it.isDigit() }
    }

    /** Adds up the words of one number. [add] refuses a word that begins another one. */
    private inner class Sum {
        private var done = BigDecimal.ZERO
        private var group = BigDecimal.ZERO
        private var smallestScale: BigDecimal? = null
        var isEmpty = true
            private set
        private var isDigits = false
        private var hasPlainTen = false
        val hasScale: Boolean get() = smallestScale != null && group.signum() == 0
        val total: BigDecimal get() = done + group
        val isUnclear: Boolean get() = smallestScale.let { it != null && it >= MILLION } && group.signum() > 0 && !words.lastDigitIsTenth

        fun start(value: BigDecimal) {
            group = value
            isEmpty = false
            isDigits = true
        }

        /** The step of the last word, and the digit behind it, if that was all. */
        private var lastStep: BigDecimal? = null
        private var digitBehind: BigDecimal? = null

        /** 一百五 is 150 and 两万三 is 23,000, while 一百零五 is 105. */
        fun finish() {
            val digit = digitBehind ?: return
            val step = lastStep ?: return
            group = group - digit + digit * step.movePointLeft(1)
        }

        fun addFraction(value: BigDecimal): Boolean {
            val scale = smallestScale
            if (total.stripTrailingZeros().scale() > 0 || group >= HUNDRED) return false
            // "A million and a half"
            if (scale != null && group.signum() == 0) done += value * scale else group += value
            return true
        }

        fun add(word: NumberWord, afterJoin: Boolean, fraction: BigDecimal?): Boolean {
            // Half more than three hundred is 350
            val step = if (word.value >= THOUSAND) word.value else if (word.value >= HUNDRED) HUNDRED else BigDecimal.ONE
            val value = word.value + (fraction ?: BigDecimal.ZERO) * step
            val accepted = when {
                // The Chinese ten stands for one ten by itself
                word.kind == NumberWord.Kind.TIMES && group.remainder(HUNDRED).signum() == 0 -> !isDigits && plus(word.value).also { hasPlainTen = true }
                word.kind == NumberWord.Kind.TIMES -> !isDigits && multiply(word.value, upTo = 9)
                word.kind == NumberWord.Kind.PLUS -> !isDigits && group.isDigit() && plus(word.value)
                word.value >= THOUSAND -> scale(word.value, more = value - word.value)
                isDigits && word.value.compareTo(HUNDRED) != 0 -> false
                word.value.compareTo(HUNDRED) == 0 -> if (group.signum() == 0) plus(value) else fraction == null && multiply(value, upTo = 99)
                else -> fits(value, afterJoin) && plus(value)
            }
            if (accepted) {
                isEmpty = false
                digitBehind = word.value.takeIf { lastStep != null && it.isDigit() }
                if (digitBehind == null) lastStep = word.value.takeIf { it >= HUNDRED }
            }
            return accepted
        }

        private fun plus(value: BigDecimal): Boolean {
            group += value
            return true
        }

        private fun multiply(value: BigDecimal, upTo: Int): Boolean {
            val lastPart = group.remainder(HUNDRED)
            if (lastPart.signum() == 0 || lastPart > BigDecimal(upTo) || value.compareTo(HUNDRED) == 0 && group >= HUNDRED) return false
            group = group - lastPart + lastPart * value
            return true
        }

        /** 2000 is two thousands by itself, so nothing is multiplied by it. */
        private fun scale(value: BigDecimal, more: BigDecimal): Boolean {
            val isPlainScale = value.stripTrailingZeros().unscaledValue().toInt() == 1
            val last = smallestScale
            if (!isPlainScale && group.signum() != 0) return false
            // "Стол 11 500 тысяча двести замок"
            if (isDigits && group >= THOUSAND) return false
            // "Two thousand", but not "thousand million"
            if (last != null && value >= last) return false
            done += (if (group.signum() == 0) value else group * value) + more
            group = BigDecimal.ZERO
            smallestScale = value
            isDigits = false
            return true
        }

        private fun fits(value: BigDecimal, afterJoin: Boolean): Boolean {
            if (value >= HUNDRED) return group.signum() == 0 && (smallestScale == null || value < smallestScale)
            if (group.stripTrailingZeros().scale() > 0) return false
            val last = group.remainder(HUNDRED).toInt()
            val next = value.toInt()
            return when {
                next == 0 -> isEmpty || words.lastDigitIsTenth
                last == 0 -> true
                (last in 20..90 && last % 10 == 0 || last == 10 && hasPlainTen) && next < 10 -> true
                words.sixtyGoesOn && (last == 60 || last == 80) && next in 10..19 -> true
                words.unitsFirst -> afterJoin && last < 10 && next in 20..90 && next % 10 == 0
                else -> false
            }
        }

        private fun BigDecimal.isDigit(): Boolean = this >= BigDecimal.ONE && this < BigDecimal.TEN
    }

    private companion object {
        /** "Seven eleven" sells things, but costs nothing. */
        val SHOP = BigDecimal("7.11")
        val HUNDRED: BigDecimal = BigDecimal(100)
        val THOUSAND: BigDecimal = BigDecimal(1000)
        val MILLION: BigDecimal = BigDecimal(1_000_000)
    }
}
