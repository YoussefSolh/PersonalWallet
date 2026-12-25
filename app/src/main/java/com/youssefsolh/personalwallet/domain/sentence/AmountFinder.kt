package com.youssefsolh.personalwallet.domain.sentence

import java.math.BigDecimal

/** The amount of a sentence, from the token [first] to before [end], with its currency. */
internal class FoundAmount(val first: Int, val end: Int, val value: BigDecimal, val currency: String?)

/**
 * Chooses the one number of a sentence that is the amount. The one with a currency comes first,
 * then the one with decimals. Of two bare numbers neither is taken, unless the words say what the
 * other one is: an empty field is better than a wrong amount. Nothing is ever added up.
 */
internal class AmountFinder(
    private val vocabulary: Vocabulary,
    private val tokens: List<Token>,
    private val currencies: CurrencyFinder,
    private val decimals: Int,
    private val isFree: (Int) -> Boolean,
    /** Whether a word is part of the name of a category. In "57 children & childcare" nobody is counted. */
    private val isInName: (Int) -> Boolean,
    /** Whether "12 500" is how numbers are written where the user lives. */
    private val spacesInThousands: Boolean
) {
    private class Candidate(
        val number: FoundNumber,
        /** With the currency and the small coins. */
        val first: Int,
        val end: Int,
        val value: BigDecimal,
        val currency: String?,
        val hasDecimals: Boolean
    )

    /** Set when a number may or may not be a part of the amount. */
    private var isUnclear = false

    /** Behind the last thing that was counted. "20 per cent" has a hundred in it, in some languages. */
    private var countedEnd = 0

    /** Behind the last things of which there were more than one. */
    private var severalEnd = 0

    fun find(numbers: List<FoundNumber>): FoundAmount? {
        val candidates = mutableListOf<Candidate>()
        for (number in numbers) {
            // Already part of the one before: the cents
            if (candidates.any { number.first < it.end } || number.first < countedEnd) continue
            candidates += candidateOf(number, numbers) ?: continue
        }
        // "Travel 7400 plane tickets": so many of them would be news. As long as there is no other amount it is the price
        if (candidates.isEmpty()) candidates += numbers.filter(::isTooMany).mapNotNull { candidateOf(it, numbers, mayCount = false) }
        val chosen = if (isUnclear) null else chooseFrom(candidates.filterNot(::isUnpaid), numbers)
        if (chosen == null || isPartOfThousands(chosen, numbers) || isTakenOff(chosen, numbers)) return null
        // "One fifty", where that does not say 1.50 for sure
        if (chosen.number.isWord && numbers.any { it.isWord && it.end == chosen.number.first }) return null
        if (chosen.value.signum() <= 0) return null
        val value = chosen.value.stripTrailingZeros()
        if (value.scale() > decimals) return null
        return FoundAmount(chosen.first, chosen.end, value.setScale(decimals), chosen.currency)
    }

    private fun chooseFrom(paid: List<Candidate>, numbers: List<FoundNumber>): Candidate? {
        paid.filter(::isTotal).singleOrNull()?.let { return it }
        val forOne = paid.filter { isForOne(it, paid) }
        if (forOne.isNotEmpty()) return choose(paid - forOne.toSet())?.takeIf { one -> forOne.all { it.value < one.value } }

        // "Vegetables 80, paid 100, 20 back": only one of them can be the price
        paid.singleOrNull { isChange(it, paid) }?.takeIf { paid.size == 3 }?.let { change ->
            val (small, large) = (paid - change).sortedBy { it.value }
            if ((small.value + change.value).compareTo(large.value) == 0) return small
        }
        val handed = paid.singleOrNull(::isHandedOver)
        val rest = if (handed == null) paid else paid - handed
        if (handed != null && rest.isNotEmpty()) return choosePrice(rest, handed)
        // "Was 80 now 60"
        paid.singleOrNull(::isOldPrice)?.takeIf { paid.size == 2 }?.let { old -> (paid - old).single().takeIf { it.value < old.value } }?.let { return it }
        if (areCalculatedWith(paid) || hasTip(paid) || isSettled(paid)) return null
        return choose(paid)
    }

    /** "Coffee 4, gave 10": the price is the smaller one. */
    private fun choosePrice(rest: List<Candidate>, handed: Candidate): Candidate? {
        if (rest.any { it.value >= handed.value }) return null
        return if (rest.any { isChange(it, rest) } || areCalculatedWith(rest) || isSettled(rest)) null else choose(rest)
    }

    private fun isHandedOver(candidate: Candidate) =
        vocabulary.handedOver.before(tokens, candidate.first) != null || vocabulary.notes.at(tokens, candidate.end) != null

    private fun isChange(candidate: Candidate, all: List<Candidate>): Boolean {
        if (vocabulary.change.before(tokens, candidate.first) != null) return true
        val behind = vocabulary.change.at(tokens, candidate.end) ?: return false
        // In "10 change 6" it goes with the 6
        return all.none { it.first == candidate.end + behind.length }
    }

    private fun isOldPrice(candidate: Candidate) = vocabulary.oldPrice.before(tokens, candidate.first) != null

    /** "4 each", "4 per kilo", "4/kg" */
    private fun isForOne(candidate: Candidate, all: List<Candidate>): Boolean {
        if (vocabulary.forOne.at(tokens, candidate.end) != null) return true
        if (severalEnd in 1..candidate.first && vocabulary.beforePrice.before(tokens, candidate.first) != null) return true
        val before = vocabulary.beforeForOne.before(tokens, candidate.first) ?: return false
        // In "4 each 12" it goes with the 4
        return all.none { it.end == candidate.first - before.length }
    }

    /** "Coupon 20" beside anything else is what was not paid. */
    private fun isTakenOff(chosen: Candidate, numbers: List<FoundNumber>): Boolean = numbers.size > 1 && !isTotal(chosen) &&
        with(vocabulary) { listOf(settling, change) }.any { words ->
            val end = if (chosen.first > 1 && isSmallWord(chosen.first - 1) && words.before(tokens, chosen.first) == null) chosen.first - 1 else chosen.first
            val start = end - (words.before(tokens, end)?.length ?: return@any false)
            // "20% off 40": what comes off is the percentage
            !isPercentage(start) && !(start > 1 && isSmallWord(start - 1) && isPercentage(start - 1))
        }

    private fun isPercentage(end: Int) = tokens.getOrNull(end - 1)?.text in PERCENT || vocabulary.percent.before(tokens, end) != null

    /** "14 500 roubles" that was not put together may be the time and the price, or all of it the price. */
    private fun isPartOfThousands(chosen: Candidate, numbers: List<FoundNumber>): Boolean {
        val before = numbers.find { it.end == chosen.first }?.takeIf { spacesInThousands && !it.isWord && !chosen.number.isWord } ?: return false
        // The end of "8:30"
        if (tokens[before.first].isGlued && tokens[before.first - 1].isSign()) return false
        return !isNumbered(before) && tokens[before.first].text.length <= 3 && tokens[chosen.number.first].text.takeWhile { it.isDigit() }.length == 3
    }

    private fun candidateOf(number: FoundNumber, all: List<FoundNumber>, mayCount: Boolean = true): Candidate? {
        val value = number.value ?: return null
        val after = currencies.at(number.end)?.takeIf { isFree(number.end) && !isInName(number.end) }?.takeUnless { belongsToNext(number, it.length, all) }
        val before = if (after == null) currencies.before(number.first)?.takeUnless { belongsToPrevious(number, it.length, all) } else null
        // "5 today": in Arabic the word for the day is in it, but it has been understood already
        val counted = vocabulary.countedThings.at(tokens, number.end)?.takeIf { isFree(number.end) && !isInName(number.end) && !isMultiplied(number.end, all) && !isTimeAt(number.end, all) && vocabulary.settling.at(tokens, number.end) == null }
        val isCounted = mayCount && counted != null && counted.length > (after?.length ?: 0) && !(before != null && counted.length == 1 && !tokens[number.end].isGlued)
        if (isCounted) {
            countedEnd = number.end + counted!!.length
            if (value > BigDecimal.ONE) severalEnd = countedEnd
        }
        if (isCounted || isNotAnAmount(number, hasCurrency = after != null || before != null || coinsAt(number.end, value) != null)) return null

        if (after != null || before != null) {
            val end = number.end + (after?.length ?: 0)
            val cents = if (after != null && !number.hasDecimals) centsAt(end, all) else null
            // "3 dollars 50 coffee": cents, or 50 of something
            val join = vocabulary.decimalJoins.at(tokens, end)?.length ?: 0
            if (after != null && cents == null && all.any { (it.first == end || it.first == end + join) && it.value?.toInt() in 10..99 && isFollowedByWord(it.end) && vocabulary.countedThings.at(tokens, it.end) == null }) {
                isUnclear = true
            }
            return Candidate(
                number, number.first - (before?.length ?: 0), cents?.end ?: end, value + (cents?.value ?: BigDecimal.ZERO),
                after?.value ?: before!!.value, hasDecimals = number.hasDecimals || cents != null
            )
        }
        // "50 cents" of a currency that has none
        if (decimals < 1 && vocabulary.smallCoins.at(tokens, number.end)?.let { it.length > 1 || tokens[number.end].text.length > 1 || tokens[number.end].isGlued } == true) {
            isUnclear = true
        }
        coinsAt(number.end, value)?.let { (coins, end) -> return Candidate(number, number.first, end, coins, SMALL_COINS, hasDecimals = true) }
        return Candidate(number, number.first, number.end, value, null, number.hasDecimals)
    }

    private fun isTooMany(number: FoundNumber): Boolean {
        val thing = tokens.getOrNull(number.end)?.takeIf { !it.isGlued && it.text.length > 3 } ?: return false
        val value = number.value ?: return false
        return vocabulary.countedThings.at(tokens, number.end) != null && thing.isWord &&
            (value >= BigDecimal(1000) || !number.isWord && PRICE.containsMatchIn(tokens[number.first].text))
    }

    /** "42 $3" has the sign of the 3. */
    private fun belongsToNext(number: FoundNumber, length: Int, all: List<FoundNumber>): Boolean {
        val next = all.find { it.first == number.end + length } ?: return false
        if (tokens[number.end].isGlued) return false
        return tokens[next.first].isGlued || isNumbered(number) || isSometimesNumbered(number)
    }

    private fun belongsToPrevious(number: FoundNumber, length: Int, all: List<FoundNumber>): Boolean {
        val previous = all.find { it.end == number.first - length && !isNotAnAmount(it, hasCurrency = true) } ?: return false
        return !belongsToNext(previous, length, all)
    }

    /** "3 euros 50", "3 euros and 50 cents", "3块5". */
    private fun centsAt(place: Int, all: List<FoundNumber>): FoundAmount? {
        if (decimals < 1) return null
        vocabulary.fractionsAfter.at(tokens, place)?.let { return FoundAmount(place, place + it.length, it.value, null) }
        val spokenJoin = vocabulary.decimalJoins.at(tokens, place)?.length
        val join = spokenJoin ?: vocabulary.numberJoins.at(tokens, place)?.length ?: 0
        val number = all.find { it.first == place } ?: all.find { it.first == place + join } ?: return null
        val value = number.value?.takeIf { !number.hasDecimals && it.toInt() in 1..999 } ?: return null
        coinsAt(number.end, value)?.let { (coins, end) -> return FoundAmount(number.first, end, coins, null) }
        // A currency, a unit or a word behind it: that is another number
        val isOneWord = !number.isWord && tokens[number.first].isGlued && tokens[place - 1].isGlued && number.first == place && vocabulary.countedThings.at(tokens, number.end) == null
        if (currencies.at(number.end) != null || isFollowedByWord(number.end) && !isOneWord) return null
        val isTenth = value.toInt() < 10 && tokens[number.first].isGlued && vocabulary.words.tenthCoins.isNotEmpty()
        return when {
            isTenth -> FoundAmount(number.first, number.end, value.movePointLeft(1), null)
            value.toInt() in 10..99 -> FoundAmount(number.first, number.end, value.movePointLeft(2), null)
            else -> null
        }
    }

    /** "50 cents" in the main unit, and where it ends. */
    private fun coinsAt(place: Int, value: BigDecimal): Pair<BigDecimal, Int>? {
        val tenths = vocabulary.tenthCoins.at(tokens, place)
        if (tenths != null) return value.movePointLeft(1) to place + tenths.length
        val coins = vocabulary.smallCoins.at(tokens, place) ?: return null
        val isLetter = coins.length == 1 && tokens[place].text.length == 1 && tokens[place].kind == TokenKind.WORD
        if (decimals < 1 || isLetter && !tokens[place].isGlued) return null
        return value.movePointLeft(decimals) to place + coins.length
    }

    /** Times, percentages, names such as "7up", and numbers no price looks like. */
    private fun isNotAnAmount(number: FoundNumber, hasCurrency: Boolean): Boolean {
        val next = tokens.getOrNull(number.end)
        val previous = tokens.getOrNull(number.first - 1)
        if (next != null && next.text in TIMES && tokens.getOrNull(number.end + 1)?.isNumber == true) {
            // "6 x 1.5 l" is how much, not how much it cost
            return vocabulary.countedThings.at(tokens, number.end + 2) != null
        }
        if (previous != null && previous.text in TIMES && tokens.getOrNull(number.first - 2)?.isNumber == true) return false
        if (next != null && next.text in NEVER_AFTER_AMOUNTS) return true
        if (next != null && next.isGlued && next.text in LINKS && vocabulary.afterAmount.at(tokens, number.end) == null && tokens.getOrNull(number.end + 1)?.let { it.isGlued && !it.isSign() } == true) return true
        if (tokens[number.first].isGlued && previous?.text in LINKS && previous!!.isGlued) {
            val first = tokens.getOrNull(number.first - 2)
            // "8:30", but not "coffee:18"
            if (first != null && if (previous.text in COLONS) first.isNumber else !first.isSign()) return true
        }
        if (hasCurrency) return false
        if (!number.isWord) {
            val text = tokens[number.first].text
            // A phone number, or the number of a card
            if (text.all { it.isDigit() } && (text.length > 1 && text.first().digitToInt() == 0 || text.length > MOST_DIGITS)) return true
            // "7up", "A4". Behind digits a language may write its own words without a space
            if (next != null && next.isGlued && next.kind == TokenKind.WORD && number.end == number.first + 1 && !isSmallWord(number.end)) return true
            if (tokens[number.first].isGlued && previous?.kind == TokenKind.WORD && !isSmallWordBefore(number.first)) return true
        } else {
            val isSmall = number.value!!.toInt() < 10 && !number.hasDecimals
            if (number.value.compareTo(BigDecimal.ONE) == 0 || isSmall && isFollowedByWord(number.end)) return true
        }
        // "Jam 8.30": with a point, as in many countries
        val isHour = number.value!!.toInt() in 0..24 && (!number.hasDecimals || !number.isWord && TIME_WITH_POINT.matches(tokens[number.first].text))
        // "At half past three" can be 3.5 in words, too
        if (number.value.toInt() in 0..24 && vocabulary.beforeTime.before(tokens, number.first) != null) return true
        return isHour && (isFree(number.end) && vocabulary.afterTime.at(tokens, number.end) != null)
    }

    /** In Indonesian "jam" is an hour that is counted, and "at" before one. */
    private fun isTimeAt(place: Int, all: List<FoundNumber>) = vocabulary.beforeTime.at(tokens, place)?.let { found -> all.any { it.first == place + found.length && (it.value?.toInt() ?: 0) in 0..24 } } == true

    /** "3.50 x 2" */
    private fun isMultiplied(place: Int, all: List<FoundNumber>) = tokens[place].text in TIMES && all.any { it.first == place + 1 }

    private fun Token.isSign() = kind == TokenKind.SIGN

    /** "3 + 2", "10 or 12" and "20 plus tip": only the user knows what it comes to. */
    private fun areCalculatedWith(candidates: List<Candidate>): Boolean =
        candidates.any { vocabulary.more.at(tokens, it.end) != null || tokens.getOrNull(it.end)?.text in PLUS } ||
            candidates.zipWithNext().any { (one, next) ->
                next.first == one.end + 1 && tokens[one.end].text in CALCULATING || tokens[next.first].text in PLUS ||
                    vocabulary.or.at(tokens, one.end)?.length == next.first - one.end ||
                    vocabulary.between.before(tokens, one.first) != null || vocabulary.betweenUnpaid.at(tokens, one.end) != null ||
                    // Of "3.50 x 2" the price is clear, though not what it comes to
                    (next.first == one.end + 1 && tokens[one.end].text in TIMES || vocabulary.times.at(tokens, one.end)?.length == next.first - one.end) &&
                    isPrice(one) == isPrice(next)
            }

    private fun isPrice(candidate: Candidate) = candidate.currency != null || candidate.hasDecimals

    private fun choose(all: List<Candidate>): Candidate? {
        val candidates = all.filterIndexed { place, it -> !isShare(it, all.getOrNull(place - 1)) }
        val unnamed = candidates.filterNot { isNumbered(it.number) }
        val withCurrency = candidates.filter { it.currency != null }
        if (withCurrency.isNotEmpty()) {
            val chosen = withCurrency.singleOrNull() ?: return null
            // "$20 and 3.50"
            return chosen.takeIf { it.hasDecimals || unnamed.none { other -> other !== it && !other.number.isWord && PRICE.containsMatchIn(tokens[other.number.first].text) } }
        }
        val withDecimals = candidates.filter { it.hasDecimals }
        if (withDecimals.isNotEmpty()) {
            val chosen = withDecimals.singleOrNull() ?: return null
            val bare = unnamed.filter { !it.hasDecimals && !isFollowedByWord(it.end) }
            // "At 8.30 12" is a time and a price, "2 coffees at 3.50" is not
            val mayBeTime = TIME_WITH_POINT.matches(tokens[chosen.number.first].text) && vocabulary.unclearBeforeTime.before(tokens, chosen.first) != null
            // "Coffee 3.50 and cake 4"
            val hasSecondPrice = bare.any { it.first >= chosen.end && !(it.first == chosen.end + 1 && tokens[chosen.end].text in TIMES) && !isSometimesNumbered(it.number) && !isYear(it) && !isAtSomeTime(it) }
            return chosen.takeUnless { mayBeTime && bare.isNotEmpty() || hasSecondPrice }
        }

        // Speech writes all numbers of a sentence in the same way. The other one is a word: in Egypt water is called "hundred"
        val spoken = unnamed.filter { it.number.isWord && (isFollowedByWord(it.end) || unnamed.any { next -> next.first == it.end }) }
        if (spoken.isNotEmpty() && unnamed.count { !it.number.isWord } == 1 && unnamed.size == spoken.size + 1) return unnamed.single { !it.number.isWord }.takeIf { !isFollowedByWord(it.end) }

        // "Bus 42 3" and "apartment 12 repair 300", but "train 40 coffee 5" are two prices
        val possible = if (unnamed.size < 2) unnamed else unnamed.filterNot { one ->
            val others = unnamed - one
            // "Ga 118 889.000": nobody writes a number and its thousands in two ways
            isYear(one) || others.any { it.first == one.end && !it.number.isWord && !tokens[it.number.first].text.all { char -> char.isDigit() } } ||
                isSometimesNumbered(one.number) && (others.any { it.first == one.end } || others.all { it.value > one.value })
        }
        // "1 200" where nobody writes thousands that way, "3 50" as speech gives it, or "at 12 15"
        if (possible.zipWithNext().any(::mayBelongTogether)) return null
        val left = if (possible.size < 2) possible else possible.filterNot { one -> isAtSomeTime(one) && (possible - one).all { it.value > one.value } }
        return when (left.size) {
            0 -> null
            1 -> left.single().takeIf { !isAtSomeTime(it) && !isCount(it) }
            2 -> left.last().takeIf { isCountAtStart(left.first()) && it.value > left.first().value && !isFollowedByWord(it.end) }
            else -> null
        }
    }

    private fun mayBelongTogether(pair: Pair<Candidate, Candidate>): Boolean {
        val (one, next) = pair
        return one.end == next.first && !one.number.isWord && !next.number.isWord && !(isAtSomeTime(one) && next.value.toInt() > 59)
    }

    /** "45 for 4" and "45 for 5 plates": so many shared it, or were bought. "3 for 10" can be anything. */
    private fun isShare(candidate: Candidate, before: Candidate?): Boolean {
        if (before == null || candidate.currency != null || candidate.hasDecimals || candidate.value.toInt() !in 2..(if (isFollowedByWord(candidate.end)) 99 else DOZEN) || candidate.value >= before.value) return false
        return vocabulary.sharedBy.before(tokens, candidate.first)?.length == candidate.first - before.end
    }

    /** "2 shirts 40": how many of something, at the very beginning. */
    private fun isCountAtStart(candidate: Candidate): Boolean {
        val isFirst = (0 until candidate.first).none { tokens[it].isWord && isFree(it) && !isSmallWord(it) }
        if (!isFirst || candidate.value.toInt() !in 2..DOZEN || !isFollowedByWord(candidate.end)) return false
        return vocabulary.words.pluralEnding.isEmpty() || isPlural(candidate.end)
    }

    /** "Taxi 17 change 3", "shoes 80 discount 20" */
    private fun isSettled(candidates: List<Candidate>): Boolean =
        candidates.count { !isNumbered(it.number) } > 1 && tokens.indices.any { isFree(it) && (vocabulary.settling.at(tokens, it) != null || vocabulary.change.at(tokens, it) != null) }

    /** "12 instead of 15" */
    private fun isUnpaid(candidate: Candidate): Boolean = vocabulary.beforeUnpaid.before(tokens, candidate.first) != null

    /** "20 and a tip" and "20 and 3 for the tip", but not "tip 3" or "20 with tip". */
    private fun hasTip(candidates: List<Candidate>): Boolean = tokens.indices.any { place ->
        vocabulary.tips.at(tokens, place) != null && candidates.isNotEmpty() && (
            candidates.count { !isNumbered(it.number) && !isSometimesNumbered(it.number) && isPriceOrTip(it) } > 1 ||
                vocabulary.nameJoins.before(tokens, place) != null || vocabulary.more.at(tokens, place) != null
            )
    }

    private fun isPriceOrTip(candidate: Candidate) =
        isPrice(candidate) || !isFollowedByWord(candidate.end) || vocabulary.tips.at(tokens, candidate.end) != null

    private fun isTotal(candidate: Candidate): Boolean =
        vocabulary.totals.before(tokens, candidate.first) != null || vocabulary.totals.at(tokens, candidate.end) != null

    /** In Russian the size can stand behind its number: "42 размер 6000". Then it says nothing about the next one. */
    private fun isNumbered(number: FoundNumber): Boolean {
        // "BA 245"
        val code = tokens.getOrNull(number.first - 1)
        if (code != null && !number.isWord && code.isCode() && !isInName(number.first - 1) && currencies.before(number.first) == null) return true
        val start = number.first - (vocabulary.numberedThings.before(tokens, number.first)?.length ?: return false)
        return tokens.getOrNull(start - 1)?.isNumber != true || vocabulary.countedThings.at(tokens, start) == null
    }

    private fun isSometimesNumbered(number: FoundNumber) = vocabulary.sometimesNumbered.before(tokens, number.first) != null

    private fun isYear(candidate: Candidate) = candidate.value.toInt() in 2020..2030

    private fun isAtSomeTime(candidate: Candidate) =
        candidate.value.toInt() in 1..12 && vocabulary.unclearBeforeTime.before(tokens, candidate.first) != null

    /** "2 coffees" alone says how many, not how much. */
    private fun isCount(candidate: Candidate): Boolean {
        return candidate.value.toInt() in 2..9 && isFollowedByWord(candidate.end) && isPlural(candidate.end)
    }

    private fun isPlural(place: Int): Boolean {
        val ending = vocabulary.words.pluralEnding
        return ending.isNotEmpty() && tokens[place].key.length > 3 && tokens[place].key.endsWith(ending)
    }

    /** Whether a word follows that may be what the number counts: "2 people", but not "20 for" or "20 yesterday". */
    private fun isFollowedByWord(place: Int): Boolean =
        place < tokens.size && tokens[place].isWord && isFree(place) && !isSmallWord(place)

    private fun isSmallWord(place: Int): Boolean =
        with(vocabulary) { listOf(beginnings, endings, beforeAmount, afterAmount, beforeWallet, afterWallet, or, more, betweenUnpaid, times) }
            .any { it.at(tokens, place) != null }

    private fun isSmallWordBefore(place: Int): Boolean =
        with(vocabulary) { listOf(beginnings, endings, beforeAmount, beforeWallet) }.any { it.before(tokens, place) != null }

    companion object {
        /** The currency of an amount in cents: it is the one of the wallet. */
        const val SMALL_COINS = ""

        /** Without separators nobody could read a longer one. */
        private const val MOST_DIGITS = 9

        /** So many share a table or are bought at once. */
        private const val DOZEN = 12

        private val TIME_WITH_POINT = Regex("\\d{1,2}[.]\\d{2}")

        private val PERCENT = setOf("%", "٪", "％")
        private val NEVER_AFTER_AMOUNTS = PERCENT + setOf("°", "×")

        /** Between two halves of something that is no amount: "8:30", "24/7", "7-eleven". */
        private val COLONS = setOf(":", "：")

        /** With two decimals, as prices are written. */
        private val PRICE = Regex("[.,٫]\\d{2}$")
        private val LINKS = setOf(":", "：", "/", "-", "#")
        private val PLUS = setOf("+", "＋")
        private val CALCULATING = setOf("-", "−", "–", "/", "÷")

        /** The last one is a Russian letter. */
        private val TIMES = setOf("x", "X", "×", "*", "х")
    }
}
