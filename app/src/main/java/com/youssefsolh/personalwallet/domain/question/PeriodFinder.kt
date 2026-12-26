package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.sentence.DayFinder
import com.youssefsolh.personalwallet.domain.sentence.NumberWord
import com.youssefsolh.personalwallet.domain.sentence.Phrases
import com.youssefsolh.personalwallet.domain.sentence.Token

/** A period in a question, from the token [first] to before [end]. */
internal class FoundPeriod(val first: Int, val end: Int, val period: QuestionPeriod)

/** Finds the periods a question speaks of. Days come from the reader of sentences. */
internal class PeriodFinder(
    private val vocabulary: QuestionVocabulary,
    private val calendar: CalendarDays,
    private val days: DayFinder
) {
    private val sentences = vocabulary.sentences

    /** The question names a time that is not clear or is still to come, so there is no answer. */
    class NotClear : Exception()

    private class Item(
        val first: Int,
        val end: Int,
        val period: QuestionPeriod,
        /** The number of a month without a year, for "March last year". */
        val month: Int? = null,
        val year: Int? = null
    )

    @Throws(NotClear::class)
    fun find(tokens: List<Token>): List<FoundPeriod> {
        val found = joinYears(tokens, items(tokens))
        val ranges = joinRanges(tokens, found)
        return ranges.onEach { if (it.period.first > calendar.today || it.period.first > it.period.last) throw NotClear() }
    }

    private fun items(tokens: List<Token>): List<Item> {
        val foundDays = days.find(tokens, { it in tokens.indices }, { false })
        val future = days.findFuture(tokens, { it in tokens.indices })
        val items = mutableListOf<Item>()
        var place = 0
        while (place < tokens.size) {
            // "A day" says what to count by, also where the same words are a day of their own
            val step = stepAt(tokens, place)
            val day = foundDays.find { it.first == place }
            val item = listOfNotNull(namedUntilToday(tokens, place), named(tokens, place), lastOnes(tokens, place), month(tokens, place), year(tokens, place)).maxByOrNull { it.end }
            when {
                step > 0 && step >= maxOf(item?.end ?: 0, day?.end ?: 0) - place -> place += step
                // "Minggu" is a Sunday, and "minggu ini" this week
                item != null && (day == null || item.end >= day.end) -> {
                    items += item
                    place = item.end
                }
                day != null -> {
                    items += Item(day.first, day.end, calendar.day(day.day ?: throw NotClear()))
                    place = day.end
                }
                future.any { place in it } -> throw NotClear()
                else -> place++
            }
        }
        return items
    }

    /** In "par rapport au mois dernier" the words "au mois" are a part of the month. */
    private fun stepAt(tokens: List<Token>, place: Int): Int {
        val length = vocabulary.perStep.at(tokens, place)?.length ?: return 0
        return if ((place + 1 until place + length).any { inside -> (named(tokens, inside)?.end ?: 0) > place + length }) 0 else length
    }

    private fun named(tokens: List<Token>, place: Int): Item? = vocabulary.periods.at(tokens, place)?.let { found ->
        val period = calendar.named(found.value)
        val year = if (found.value.unit == ReportGranularity.YEAR) calendar.thisYear - found.value.back else null
        Item(place, place + found.length, period, year = year)
    }

    private fun namedUntilToday(tokens: List<Token>, place: Int): Item? = vocabulary.periodsUntilToday.at(tokens, place)?.let { found ->
        Item(place, place + found.length, QuestionPeriod(calendar.named(found.value).first, calendar.today))
    }

    /** "The last 3 months", "3 bulan terakhir". */
    private fun lastOnes(tokens: List<Token>, place: Int): Item? {
        vocabulary.lastUnits.at(tokens, place)?.let { found ->
            val (count, unit) = found.value
            return Item(place, place + found.length, calendar.last(count, unit))
        }
        val before = vocabulary.beforeLast.at(tokens, place)
        val start = place + (before?.length ?: 0)
        val (count, length) = countAt(tokens, start) ?: return null
        // "30 derniers jours"
        val inside = vocabulary.afterLast.at(tokens, start + length)
        val unitPlace = start + length + (inside?.length ?: 0)
        val unit = vocabulary.units.at(tokens, unitPlace) ?: return null
        val end = unitPlace + unit.length
        val after = vocabulary.afterLast.at(tokens, end)
        if (before == null && after == null && inside == null) return null
        return Item(place, end + (after?.length ?: 0), calendar.last(count, unit.value))
    }

    private fun countAt(tokens: List<Token>, place: Int): Pair<Int, Int>? {
        val token = tokens.getOrNull(place) ?: return null
        if (token.isNumber) return token.toNumber()?.takeIf { it in 1..MOST }?.let { it to 1 }
        val word = sentences.numbers.at(tokens, place)?.takeIf { it.value.kind != NumberWord.Kind.PLUS } ?: return null
        return runCatching { word.value.value.intValueExact() }.getOrNull()?.takeIf { it in 1..MOST }?.let { it to word.length }
    }

    private fun month(tokens: List<Token>, place: Int): Item? {
        val start = place + (vocabulary.beforePeriod.at(tokens, place)?.length ?: 0)
        val month = sentences.months.at(tokens, start) ?: vocabulary.moreMonths.at(tokens, start) ?: return null
        val end = start + month.length
        return Item(place, end + (vocabulary.afterPeriod.at(tokens, end)?.length ?: 0), calendar.month(month.value), month = month.value)
    }

    private fun year(tokens: List<Token>, place: Int): Item? {
        val start = place + (vocabulary.beforePeriod.at(tokens, place)?.length ?: 0)
        val year = tokens.getOrNull(start)?.takeIf { it.isNumber && it.text.length == 4 }?.toNumber()?.takeIf { it in YEARS } ?: return null
        val end = start + 1 + (sentences.yearWords.at(tokens, start + 1) ?: vocabulary.afterPeriod.at(tokens, start + 1))?.length.let { it ?: 0 }
        return Item(place, end, calendar.year(year), year = year)
    }

    /** "March 2025", "marzo del año pasado", "去年3月". */
    private fun joinYears(tokens: List<Token>, items: List<Item>): List<Item> {
        val joined = mutableListOf<Item>()
        for (item in items) {
            val before = joined.lastOrNull()
            val month = before?.month ?: item.month
            val year = if (before?.month != null) item.year else if (item.month != null) before?.year else null
            if (before != null && month != null && year != null && isNothing(tokens, before.end, item.first)) {
                joined[joined.lastIndex] = Item(before.first, item.end, calendar.month(month, year))
            } else {
                joined += item
            }
        }
        return joined
    }

    /** Only small words between them. */
    private fun isNothing(tokens: List<Token>, from: Int, to: Int): Boolean {
        var place = from
        while (place < to) {
            val found = sentences.betweenDayAndMonth.at(tokens, place)?.length
                ?: vocabulary.beforePeriod.at(tokens, place)?.length
                ?: vocabulary.cues.at(tokens, place)?.takeIf { it.value == setOf(Cue.FILLER) }?.length
                ?: if (tokens[place].text == ",") 1 else return false
            place += found
        }
        return place == to
    }

    private fun joinRanges(tokens: List<Token>, items: List<Item>): List<FoundPeriod> {
        val found = mutableListOf<FoundPeriod>()
        var index = 0
        while (index < items.size) {
            val item = items[index]
            val range = items.getOrNull(index + 1)?.let { range(tokens, item, it) } ?: daysOfOneMonth(tokens, item)
            if (range != null && range.end > item.end) index++
            index++
            found += range ?: since(tokens, item)
        }
        return found
    }

    private fun range(tokens: List<Token>, from: Item, to: Item): FoundPeriod? {
        fun joins(words: Phrases<Unit>): Boolean {
            val between = words.at(tokens, from.end) { _, length -> length <= to.first - from.end }
            return between != null && isNothing(tokens, from.end + between.length, to.first)
        }
        // What stands between can have been taken along with one of the two: "до" with a day
        // "Compare this month to last month" is about two of them
        val before = vocabulary.beforeRange.before(tokens, from.first) ?: vocabulary.beforeRange.at(tokens, from.first)
        val after = vocabulary.afterRange.at(tokens, to.end) ?: vocabulary.afterRange.before(tokens, to.end)
        val isJoined = joins(vocabulary.rangeJoins) && (before != null || after != null || !isComparing(tokens)) || isNothing(tokens, from.end, to.first) && (
            vocabulary.rangeJoins.at(tokens, to.first)?.let { to.first + it.length < to.end } == true ||
                vocabulary.afterRange.at(tokens, to.end) != null && vocabulary.rangeJoins.before(tokens, from.end)?.let { from.end - it.length > from.first } == true
            )
        val isPrefixed = isNothing(tokens, from.end, to.first) && isWithPrefix(tokens[to.first], vocabulary.rangePrefix)
        val isMaybeJoined = isNothing(tokens, from.end, to.first) && isWithPrefix(tokens[to.first], vocabulary.andPrefix) || joins(vocabulary.rangeAnds)
        // "The difference between March and April" is about two periods
        val isOne = isJoined || isPrefixed && before != null || isMaybeJoined && (before != null || after != null) && !isComparing(tokens)
        if (!isOne) return null
        val last = to.period.last
        // "From November to January" began the year before
        val first = if (from.period.first > to.period.first && from.month != null) calendar.yearBefore(from.period).first else from.period.first
        val start = from.first - (vocabulary.beforeRange.before(tokens, from.first)?.length ?: 0)
        return FoundPeriod(start, to.end + (vocabulary.afterRange.at(tokens, to.end)?.length ?: 0), QuestionPeriod(first, last))
    }

    private fun isComparing(tokens: List<Token>): Boolean {
        var place = 0
        while (place < tokens.size) {
            val cue = vocabulary.cues.at(tokens, place)
            if (cue != null && Cue.COMPARE in cue.value) return true
            // As a whole: "多少" asks how much, and "多" alone is "more"
            place += cue?.length ?: 1
        }
        return false
    }

    /** Whether the word begins with [prefix], and is known without it. */
    private fun isWithPrefix(token: Token, prefix: String): Boolean =
        prefix.isNotEmpty() && token.key.startsWith(prefix) && token.key.removePrefix(prefix) in token.forms.drop(1) && sentences.months.at(listOf(Token(token.start, token.end, token.text, token.kind, token.isGlued, listOf(token.key))), 0) == null

    /** "From 1 to 15 March": the first number is a day of the same month. */
    private fun daysOfOneMonth(tokens: List<Token>, to: Item): FoundPeriod? {
        if (to.period.first != to.period.last) return null
        // The word between them can be a part of the day: "a 10 de março"
        val inside = vocabulary.rangeJoins.at(tokens, to.first)?.takeIf { to.first + it.length < to.end && tokens.getOrNull(to.first - 1)?.isNumber == true }
        val joinEnd = to.first + (inside?.length ?: 0)
        val join = vocabulary.rangeJoins.before(tokens, joinEnd) ?: vocabulary.rangeAnds.before(tokens, joinEnd) ?: return null
        val number = joinEnd - join.length - 1
        val day = tokens.getOrNull(number)?.toNumber()?.takeIf { it in 1..31 } ?: return null
        val before = vocabulary.beforeRange.before(tokens, number) ?: return null
        val first = calendar.sameMonth(to.period.first, day) ?: throw NotClear()
        return FoundPeriod(number - before.length, to.end + (vocabulary.afterRange.at(tokens, to.end)?.length ?: 0), QuestionPeriod(first, to.period.last))
    }

    /** "Since March" goes on until today. */
    private fun since(tokens: List<Token>, item: Item): FoundPeriod {
        // The Hindi word for "since" also means "than", and the Russian one also "with"
        if (isComparing(tokens)) return FoundPeriod(item.first, item.end, item.period)
        val before = vocabulary.beforeSince.before(tokens, item.first)
        val after = vocabulary.afterSince.at(tokens, item.end)
        val isInside = vocabulary.beforeSince.at(tokens, item.first)?.let { item.first + it.length < item.end } == true ||
            vocabulary.afterSince.before(tokens, item.end)?.let { item.end - it.length > item.first } == true
        val end = item.end + (after?.length ?: 0)
        val now = vocabulary.untilNow.at(tokens, end)
        val isFrom = now != null && (vocabulary.beforeRange.before(tokens, item.first) ?: vocabulary.beforeRange.at(tokens, item.first)) != null
        val lastEnd = end + (now?.length ?: 0)
        if (before == null && after == null && !isInside && !isFrom) return FoundPeriod(item.first, lastEnd, item.period)
        return FoundPeriod(item.first - (before?.length ?: 0), lastEnd, QuestionPeriod(item.period.first, calendar.today))
    }

    private fun Token.toNumber(): Int? =
        if (!isNumber || text.length !in 1..4 || !text.all { it.isDigit() }) null else text.fold(0) { number, char -> number * 10 + char.digitToInt() }

    private companion object {
        const val MOST = 99
        val YEARS = 1990..2100
    }
}
