package com.youssefsolh.personalwallet.domain.sentence

import java.math.BigDecimal

/** The amount of a sentence, from the token [first] to before [end], with its currency. */
internal class FoundAmount(val first: Int, val end: Int, val value: BigDecimal, val currency: String?)

/**
 * Chooses the one number of a sentence that is the amount. The one with a currency comes first,
 * then the one with decimals. As soon as another number could be a price too, none is taken: an
 * empty field is better than a wrong amount. A number is no price in three cases: it is how many
 * shared it ("45 for 4"), a quantity ("2 kg", "2 shirts"), or a name or a time right before the
 * price ("bus 42 3"). Nothing is ever added up.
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
    private val spacesInThousands: Boolean,
    /** Whether anything costs as little as 4 in this currency. */
    private val hasSmallPrices: Boolean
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

    /** What was counted, with its number. In "petrol 95 40 litres 60" nothing else stands between 95 and the price. */
    private val countedPlaces = mutableSetOf<Int>()

    fun find(found: List<FoundNumber>): FoundAmount? {
        val numbers = found.filterNot(::isInNumberName)
        val candidates = mutableListOf<Candidate>()
        for (number in numbers) {
            // Already part of the one before: the cents
            if (candidates.any { number.first < it.end } || number.first < countedEnd) continue
            candidates += candidateOf(number, numbers) ?: continue
        }
        // "5 k" is thousands, or something else
        if (numbers.any { it.value == null && it.end > it.first + 1 }) isUnclear = true
        // "Travel 7400 plane tickets": so many of them would be news. As long as there is no other amount it is the price
        if (candidates.isEmpty()) candidates += numbers.filter(::isTooMany).mapNotNull { candidateOf(it, numbers, mayCount = false) }
        if (candidates.any(::isInexact)) return null
        val prices = candidates.filterNot {
            isSize(it, numbers, candidates) || isNamedBehind(it, candidates) || isPlaceBeside(it, candidates) ||
                isClockBeside(it, candidates) || isMeasureBeside(it, candidates) || isTooLittle(it, candidates)
        }
        val chosen = if (isUnclear) null else chooseFrom(prices.filterNot(::isUnpaid))
        if (chosen == null || isPartOfThousands(chosen, numbers) || isTakenOff(chosen, numbers)) return null
        // "One fifty", where that does not say 1.50 for sure
        if (chosen.number.isWord && numbers.any { it.isWord && it.end == chosen.number.first }) return null
        if (chosen.value.signum() <= 0 || isChange(chosen)) return null
        if (vocabulary.words.fractionsMayBeThousands && chosen.number.isWord && chosen.number.hasDecimals && chosen.currency == null) return null
        val value = chosen.value.stripTrailingZeros()
        if (value.scale() > decimals) return null
        return FoundAmount(chosen.first, chosen.end, value.setScale(decimals), chosen.currency)
    }

    /** "3 in 1" */
    private fun isInNumberName(number: FoundNumber): Boolean = (0..number.first).any { start ->
        vocabulary.numberNames.at(tokens, start)?.let { number.first < start + it.length } == true
    }

    /** "Several thousand" and "more than 500" */
    private fun isInexact(candidate: Candidate): Boolean = vocabulary.beforeInexact.before(tokens, candidate.first) != null ||
        candidate.number.isWord && vocabulary.several.before(tokens, candidate.first) != null

    /** "Flat 9 cleaning 2600": no flat costs 9 where cleaning it costs 2600. */
    private fun isPlaceBeside(candidate: Candidate, all: List<Candidate>): Boolean = !isPrice(candidate) && candidate.value < BigDecimal(1000) &&
        vocabulary.places.before(tokens, candidate.first) != null && all.any { it.value >= candidate.value * PLACE_TO_PRICE }

    /** "Bed 160x200 23500" and "tablecloth 1.5 x 2 m 1100": the price is right behind the size, or both sides are too long to be how many. */
    private fun isSize(candidate: Candidate, numbers: List<FoundNumber>, all: List<Candidate>): Boolean {
        if (candidate.currency != null) return false
        val (one, other) = numbers.zipWithNext().find { (one, other) ->
            (one === candidate.number || other === candidate.number) && isJoinedAsSize(one.end, other.first)
        } ?: return false
        val first = one.value ?: return false
        val second = other.value ?: return false
        val largest = maxOf(first, second)
        // "Обед 480 на 5 человек 6200" is about people
        if (tokens[one.end].text !in TIMES && largest > minOf(first, second) * BigDecimal(MOST_TIMES_LONGER)) return false
        val isLong = minOf(first, second) >= BigDecimal.TEN && tokens[one.end].text in TIMES
        return all.any { price ->
            price.number !== one && price.number !== other && price.value > largest && price.first >= other.end && (isLong || (other.end until price.first).all(::isBetween))
        }
    }

    private fun isJoinedAsSize(end: Int, next: Int) = next == end + 1 && tokens[end].text in TIMES || vocabulary.sizeJoins.at(tokens, end)?.length == next - end

    /** "77 автобус 32": the name of a bus can stand in front of it, at the beginning. */
    private fun isNamedBehind(candidate: Candidate, all: List<Candidate>): Boolean {
        if (isPrice(candidate) || !(0 until candidate.first).all { isSmallWord(it) || !isFree(it) }) return false
        val end = candidate.end + (vocabulary.sometimesNumbered.at(tokens, candidate.end)?.length ?: return false)
        return all.any { it.first >= end && (end until it.first).all(::isBetween) }
    }

    /** "В пекарне 2 слойки 285": nothing costs 2 roubles. */
    private fun isTooLittle(candidate: Candidate, all: List<Candidate>): Boolean = !hasSmallPrices && !isPrice(candidate) &&
        (candidate.value <= BigDecimal(4) && isFollowedByWord(candidate.end) ||
            candidate.value <= BigDecimal(DOZEN) && vocabulary.sharedBy.before(tokens, candidate.first) != null) &&
        all.any { it.value >= candidate.value * BigDecimal(50) }

    /** "Lunch at 13.00 450", in a language that has another word for "at" a price. */
    private fun isClockBeside(candidate: Candidate, all: List<Candidate>): Boolean {
        if (all.size < 2 || candidate.currency != null || candidate.value >= BigDecimal(25)) return false
        val word = vocabulary.beforeClock.before(tokens, candidate.first) ?: return false
        if ((vocabulary.beforeAmount.before(tokens, candidate.first)?.length ?: 0) > word.length) return false
        return !candidate.hasDecimals || !candidate.number.isWord && TIME_WITH_POINT.matches(tokens[candidate.number.first].text)
    }

    /** "Молоко 3,2 89" and "пиво 0,33 120": nobody writes a price in roubles like that. */
    private fun isMeasureBeside(candidate: Candidate, all: List<Candidate>): Boolean = !hasSmallPrices && candidate.currency == null && !candidate.number.isWord &&
        MEASURE.matches(tokens[candidate.number.first].text) && all.any { it.first == candidate.end && !it.number.hasDecimals && it.value > candidate.value }

    private fun chooseFrom(paid: List<Candidate>): Candidate? {
        paid.filter(::isTotal).singleOrNull()?.let { return it }
        if (paid.any { isForOne(it, paid) } || areCalculatedWith(paid) || hasTip(paid) || isSettled(paid)) return null
        return choose(paid)
    }

    /** "4 each", "4 per kilo", "4/kg" */
    private fun isForOne(candidate: Candidate, all: List<Candidate>): Boolean {
        if (vocabulary.forOne.at(tokens, candidate.end) != null) return true
        if (tokens.getOrNull(candidate.end)?.text == "/" && listOf(vocabulary.countedThings, vocabulary.countedOne).any { it.at(tokens, candidate.end + 1) != null }) return true
        // "Сигареты 230 пачка 5 пачек"
        if (severalEnd > 0 && vocabulary.countedOne.at(tokens, candidate.end) != null) return true
        val between = (candidate.first - 1 downTo 0).takeWhile { tokens[it].isWord && isFree(it) }.take(MOST_BEHIND_EACH + 1)
        if (between.any { vocabulary.each.at(tokens, it) != null }) return true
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

    /** "Change 340" is what came back, while "no change 340" and "oil change 65" have the price. */
    private fun isChange(chosen: Candidate): Boolean {
        val length = vocabulary.change.before(tokens, chosen.first)?.length ?: return false
        val isAlone = (0 until chosen.first - length).all { isSmallWord(it) || !tokens[it].isWord }
        return (isAlone || isSaid(vocabulary.notes) || isSaid(vocabulary.handedOver)) && (vocabulary.beforeAmount.before(tokens, chosen.first)?.length ?: 0) <= length
    }

    private fun isPercentage(end: Int) = tokens.getOrNull(end - 1)?.text in PERCENT || vocabulary.percent.before(tokens, end) != null

    /** "14 500 roubles" that was not put together may be the time and the price, or all of it the price. */
    private fun isPartOfThousands(chosen: Candidate, numbers: List<FoundNumber>): Boolean {
        val before = numbers.find { it.end == chosen.first }?.takeIf { spacesInThousands && !it.isWord && !chosen.number.isWord } ?: return false
        // "0,4 265", and the road "м4"
        if (tokens[before.first].text.any { !it.isDigit() } || tokens[before.first].isGlued && tokens[before.first - 1].let { it.isWord && it.text.length <= SHORT_CODE }) return false
        // The end of "8:30"
        if (tokens[before.first].isGlued && tokens[before.first - 1].isSign()) return false
        return !isNumbered(before) && tokens[before.first].text.length <= 3 && tokens[chosen.number.first].text.takeWhile { it.isDigit() }.length == 3
    }

    private fun candidateOf(number: FoundNumber, all: List<FoundNumber>, mayCount: Boolean = true): Candidate? {
        val value = number.value ?: return null
        val after = currencies.at(number.end)?.takeIf { isFree(number.end) && !isInName(number.end) }?.takeUnless { belongsToNext(number, it.length, all) }
        val before = if (after == null) currencies.before(number.first)?.takeUnless { belongsToPrevious(number, it.length, all) } else null
        // "5 today": in Arabic the word for the day is in it, but it has been understood already
        val counted = countedAt(number, all)?.takeIf { isFree(number.end) && !isInName(number.end) && !isMultiplied(number.end, all) && !isTimeAt(number.end, all) && vocabulary.settling.at(tokens, number.end) == null }
        val isCounted = mayCount && counted != null && counted.length > (after?.length ?: 0) && !(before != null && counted.length == 1 && !tokens[number.end].isGlued)
        if (isCounted) {
            countedEnd = number.end + counted!!.length
            if (number.isWord || !PRICE.containsMatchIn(tokens[number.first].text)) countedPlaces += number.first until countedEnd
            if (value > BigDecimal.ONE) severalEnd = countedEnd
        }
        if (isCounted || isNotAnAmount(number, hasCurrency = after != null || before != null || coinsAt(number.end, value) != null, isAlone = all.size == 1)) return null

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

    /** The words behind [number] that say what it counts. */
    private fun countedAt(number: FoundNumber, all: List<FoundNumber>): Phrases.Found<Unit>? {
        vocabulary.countedThings.at(tokens, number.end)?.let { return it }
        val token = tokens.getOrNull(number.end)?.takeIf { it.isWord } ?: return inchesAt(number)
        val value = number.value?.takeIf { !number.hasDecimals && it < BigDecimal(1000) }?.toInt() ?: return null
        // More of them are news, and "молоко 94 книги 890" has two prices
        val last = if (value % 100 in 11..14 || value > MOST_BY_FORM) 0 else value % 10
        if (last == 1) vocabulary.countedOne.at(tokens, number.end)?.let { return it }
        if (last in 2..4) vocabulary.countedFew.at(tokens, number.end)?.let { return it }
        return Phrases.Found(Unit, 1).takeIf { isSeveral(token, number.end) && isSmallest(number, value, all) }
    }

    private fun isSeveral(token: Token, place: Int): Boolean =
        vocabulary.isSeveral(token) && vocabulary.smallCoins.at(tokens, place) == null && currencies.at(place) == null

    /** "5 пирожков 300" has a price, and in "кофе 300 пирожков 5" and "купил на 300 огурцов" the 300 may be it. */
    private fun isSmallest(number: FoundNumber, value: Int, all: List<FoundNumber>): Boolean {
        // "Крем 640 минус 100 бонусов"
        if (vocabulary.settling.before(tokens, number.first) != null) return false
        if (value >= 100 && vocabulary.beforeAmount.before(tokens, number.first) != null) return false
        val others = all.filter { it !== number }
        if (others.isEmpty()) return true
        return others.any { other -> (other.value ?: BigDecimal.ZERO) > number.value && tokens.getOrNull(other.end)?.let { it.isWord && isSeveral(it, other.end) } != true }
    }

    /** 55" as the size of a screen, but not a quotation that ends in a number. */
    private fun inchesAt(number: FoundNumber): Phrases.Found<Unit>? {
        val sign = tokens.getOrNull(number.end)?.takeIf { it.isGlued && it.text in INCHES } ?: return null
        return Phrases.Found(Unit, 1).takeIf { tokens.count { it.text == sign.text } % 2 == 1 && tokens.take(number.first).none { it.text in QUOTES } }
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
        // "45 р. 50 коп." and "45 рублей и 50 копеек"
        val between = if (tokens.getOrNull(place)?.let { it.isGlued && it.text == "." } == true) 1 else vocabulary.nameJoins.at(tokens, place)?.length ?: 0
        val behind = all.find { between > 0 && it.first == place + between && it.value != null && !it.hasDecimals }
        behind?.let { coinsAt(it.end, it.value!!) }?.let { (value, end) -> return FoundAmount(behind.first, end, value, null) }
        vocabulary.fractionsAfter.at(tokens, place)?.let { return FoundAmount(place, place + it.length, it.value, null) }
        val spokenJoin = vocabulary.decimalJoins.at(tokens, place)?.length
        val join = spokenJoin ?: vocabulary.numberJoins.at(tokens, place)?.length ?: 0
        val number = all.find { it.first == place } ?: all.find { it.first == place + join } ?: return null
        val value = number.value?.takeIf { !number.hasDecimals && it.toInt() in 0..999 } ?: return null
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
    private fun isNotAnAmount(number: FoundNumber, hasCurrency: Boolean, isAlone: Boolean = false): Boolean {
        val next = tokens.getOrNull(number.end)
        val previous = tokens.getOrNull(number.first - 1)
        if (next != null && next.text in TIMES && tokens.getOrNull(number.end + 1)?.isNumber == true) {
            // "6 x 1.5 l" is how much, not how much it cost
            return vocabulary.countedThings.at(tokens, number.end + 2) != null
        }
        if (previous != null && previous.text in TIMES && tokens.getOrNull(number.first - 2)?.isNumber == true) return false
        if (next != null && next.text in NEVER_AFTER_AMOUNTS) return true
        // "Lunch 300/coffee 150"
        if (next != null && next.isGlued && next.text == "/" && tokens.getOrNull(number.end + 1)?.let { it.isGlued && it.isWord } == true &&
            vocabulary.countedThings.at(tokens, number.end + 1) == null && vocabulary.afterAmount.at(tokens, number.end) == null
        ) isUnclear = true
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
            val isOne = number.value.compareTo(BigDecimal.ONE) == 0
            if ((isOne || isSmall && isFollowedByWord(number.end)) && !mayBeSmallPrice(number, isAlone)) return true
        }
        // "Jam 8.30": with a point, as in many countries
        val isHour = number.value!!.toInt() in 0..24 && (!number.hasDecimals || !number.isWord && TIME_WITH_POINT.matches(tokens[number.first].text))
        // "At half past three" can be 3.5 in words, too
        if (number.value.toInt() in 0..24 && vocabulary.beforeTime.before(tokens, number.first) != null) return true
        return isHour && (isFree(number.end) && vocabulary.afterTime.at(tokens, number.end) != null)
    }

    /**
     * "Bread two milk three": behind a thing even a small number may be its price, as long as there is another one. At the
     * beginning and behind a small word it counts: "two coffees 7", "lunch with two friends 38".
     */
    private fun mayBeSmallPrice(number: FoundNumber, isAlone: Boolean): Boolean {
        val place = number.first - 1
        // In Chinese many words have a number in them, such as 一共 and 星期五
        if (number.value!!.signum() == 0 || isInName(number.first) || isSmallWord(number.first)) return false
        if (isAlone || place < 0 || !tokens[place].isWord || !isFree(place) || isSmallWordBefore(number.first)) return false
        // "Tomé un café": there it is an article
        return !(vocabulary.articles.at(tokens, number.first) != null && isFollowedByWord(number.end))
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
        val priced = candidates.filter { it.currency != null }.ifEmpty { candidates.filter { it.hasDecimals } }
        if (priced.isNotEmpty()) {
            val chosen = priced.singleOrNull() ?: return null
            // In "lunch 12 coffee 3.20" the other one is a price as well
            return chosen.takeIf { (unnamed - chosen).all { isNoPriceBeside(chosen, it) } }
        }

        val left = unnamed.filterNot { one -> unnamed.any { isRightBefore(one, it) } && isNameOrTime(one, unnamed.last()) }
        return when (left.size) {
            0 -> null
            1 -> left.single().takeIf { !isAtSomeTime(it) && !isCount(it) && !isModel(it) }
            2 -> left.last().takeIf { isCountAtStart(left.first(), it) }
            else -> null
        }
    }

    /** "Bus 14 2.50", "at 8 12.50", "2 shirts $26", "$26 2 shirts", "2 x 3.50" and "3.50 at 8" */
    private fun isNoPriceBeside(price: Candidate, other: Candidate): Boolean = when {
        other.hasDecimals -> false
        other.first < price.first -> isRightBefore(other, price) && (isSometimesNumbered(other.number) || isYear(other) || isAtSomeTime(other)) ||
            isCountAtStart(other, price) || isTimes(other, price)
        else -> isAtSomeTime(other) || isTimes(price, other) ||
            isRightBefore(price, other) && isHowMany(other, price) ||
            vocabulary.sharedBy.before(tokens, other.first)?.length == other.first - price.end
    }

    private fun isTimes(one: Candidate, next: Candidate) = next.first == one.end + 1 && tokens[one.end].text in TIMES

    /** "Bus 42 3", "insurance 2026 450" and "dinner at 8 120": the first one is no price. */
    private fun isNameOrTime(candidate: Candidate, price: Candidate) =
        isSometimesNumbered(candidate.number) || isYear(candidate) || isAtSomeTime(candidate) && price.value.toInt() > 59

    /** "iPhone 15", but not "iPhone 900" */
    private fun isModel(candidate: Candidate) = candidate.value < BigDecimal(100) && vocabulary.models.before(tokens, candidate.first) != null

    /** Nothing between them, or only what has been understood: "bus 42 yesterday 3". */
    private fun isRightBefore(one: Candidate, next: Candidate): Boolean {
        // "Bus 42 for 3"
        val start = next.first - (vocabulary.beforeAmount.before(tokens, next.first)?.length ?: 0)
        return one !== next && next.first >= one.end && (one.end until start).all { isBetween(it) && (it !in countedPlaces || one.value < BigDecimal(1000)) }
    }

    private fun isBetween(place: Int) = !isFree(place) || tokens[place].isSign() || place in countedPlaces

    /** "45 for 4" and "45 for 5 plates": so many shared it, or were bought. "Eggs 12 for 3" can be anything. */
    private fun isShare(candidate: Candidate, before: Candidate?): Boolean {
        if (before == null || candidate.currency != null || candidate.hasDecimals || candidate.value < BigDecimal(2) || !isMuchMore(before.value, candidate.value)) return false
        // Arabic writes "for" and "four" as one word
        val token = tokens[candidate.first]
        if (candidate.first == before.end && token.forms.size > 1 && vocabulary.sharedBy.at(vocabulary.tokenizer.cut(token.key.take(1)), 0) != null) return true
        // "Order no 7781 for 2340"
        if (isNumbered(before.number)) return false
        // "Eggs 30 for 4": of what is counted there can be so many
        if (vocabulary.countedThings.before(tokens, before.first) != null) return false
        return vocabulary.sharedBy.before(tokens, candidate.first)?.length == candidate.first - before.end
    }

    /** "2 shirts 40" and "2 pizzas and 3 cokes 25": how many of something, at the very beginning or behind "and". */
    private fun isCountAtStart(candidate: Candidate, price: Candidate): Boolean {
        val isFirst = (0 until candidate.first).none { tokens[it].isWord && isFree(it) && !isSmallWord(it) }
        val isPlace = isFirst || vocabulary.nameJoins.before(tokens, candidate.first) != null
        return isPlace && (price.currency != null || !isFollowedByWord(price.end)) && isHowMany(candidate, price)
    }

    /** Whether the word behind [candidate] is what it counts, which is much less than [price]. */
    private fun isHowMany(candidate: Candidate, price: Candidate): Boolean {
        if (!isFollowedByWord(candidate.end) || candidate.value.toInt() !in 1..DOZEN) return false
        if (candidate.value.compareTo(BigDecimal.ONE) == 0) return candidate.first == 0 && isMuchMore(price.value, candidate.value)
        // Without a plural to go by, "tea" may as well stand behind its price
        return if (vocabulary.words.pluralEnding.isEmpty()) isMuchMore(price.value, candidate.value) else isPlural(candidate.end) && price.value > candidate.value
    }

    /** A price beside a number of people or things. "12" can be eggs as well. */
    private fun isMuchMore(price: BigDecimal, count: BigDecimal) = price > BigDecimal(DOZEN) && price >= count * BigDecimal(3)

    /** "Taxi 17 change 3", "shoes 80 discount 20", "gave 20 for 4": any of them can be what was not paid. */
    private fun isSettled(candidates: List<Candidate>): Boolean = candidates.count { !isNumbered(it.number) } > 1 && (isPaidWithMore() || isSaid(vocabulary.settling))

    /** "Gave 20 change 3" */
    private fun isPaidWithMore(): Boolean = with(vocabulary) { listOf(change, handedOver, notes) }.any(::isSaid)

    private fun isSaid(words: Phrases<Unit>): Boolean = tokens.indices.any { isFree(it) && words.at(tokens, it) != null }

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
        vocabulary.totals.before(tokens, candidate.first) != null ||
            // "5 at 30 total 150": it goes with the one behind it, unless that may be what was handed over
            vocabulary.totals.at(tokens, candidate.end)?.let { !isNumeric(candidate.end + it.length) || isPaidWithMore() || tokens[candidate.end].let { sign -> sign.isSign() && sign.isGlued } } == true

    private fun isNumeric(place: Int) = tokens.getOrNull(place)?.isNumber == true || vocabulary.numbers.at(tokens, place) != null

    /** In Russian the size can stand behind its number: "42 размер 6000". Then it says nothing about the next one. */
    private fun isNumbered(number: FoundNumber): Boolean {
        val start = number.first - (vocabulary.numberedThings.before(tokens, number.first)?.length ?: return false)
        return tokens.getOrNull(start - 1)?.isNumber != true || vocabulary.countedThings.at(tokens, start) == null
    }

    private fun isSometimesNumbered(number: FoundNumber): Boolean {
        if (vocabulary.sometimesNumbered.before(tokens, number.first) != null) return true
        // "Flight ba 117", "BA 245" and "order #5"
        val code = tokens.getOrNull(number.first - 1)?.takeIf { number.first - 1 !in countedPlaces } ?: return false
        if (code.isWord && code.text.length <= 3 && vocabulary.sometimesNumbered.before(tokens, number.first - 1) != null || code.text in NUMBER_SIGNS) return true
        return !number.isWord && code.isCode() && !isInName(number.first - 1) && currencies.before(number.first) == null
    }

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

        /** Up to here a number is as likely to be how many as how much. */
        private const val DOZEN = 12

        private val TIME_WITH_POINT = Regex("\\d{1,2}[.]\\d{2}")

        private val PERCENT = setOf("%", "٪", "％")
        private val NEVER_AFTER_AMOUNTS = PERCENT + setOf("°", "×")

        /** Between two halves of something that is no amount: "8:30", "24/7", "7-eleven". */
        private val COLONS = setOf(":", "：")

        /** So many times the number of a flat is a price beside it, not one of two prices. */
        private val PLACE_TO_PRICE = BigDecimal(30)

        /** One side of a table or a carpet beside the other. */
        private const val MOST_TIMES_LONGER = 4

        /** Up to here "2 книги" and "21 роза" are counted by the form of the word. */
        private const val MOST_BY_FORM = 24

        /** The words of a name between "each" and its price. */
        private const val MOST_BEHIND_EACH = 2

        /** Letters in front of the number of a road or a flight. */
        private const val SHORT_CODE = 3

        /** Litres, and per cents of fat. */
        private val MEASURE = Regex("\\d{1,2}[.,]\\d|0[.,](25|33|35|75)")

        private val INCHES = setOf("\"", "″", "”")
        private val QUOTES = setOf("«", "“", "„")

        /** With two decimals, as prices are written. */
        private val PRICE = Regex("[.,٫]\\d{2}$")
        private val LINKS = setOf(":", "：", "/", "-", "#")
        private val NUMBER_SIGNS = setOf("#", "№")
        private val PLUS = setOf("+", "＋")
        private val CALCULATING = setOf("-", "−", "–", "/", "÷")

        /** The last one is a Russian letter. */
        private val TIMES = setOf("x", "X", "×", "*", "х")
    }
}
