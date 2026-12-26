package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.sentence.DayFinder
import com.youssefsolh.personalwallet.domain.sentence.FoundDay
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
        val year: Int? = null,
        /** "This year" can go on "until now". */
        val goesOn: Boolean = false,
        /** Both ends are said, so nothing is to be joined to it. */
        val isRange: Boolean = false
    )

    /** [taken] are the places of names, such as "Rome 2026", in which no period is looked for. */
    @Throws(NotClear::class)
    fun find(tokens: List<Token>, taken: Set<Int> = emptySet()): List<FoundPeriod> {
        val found = joinYears(tokens, items(tokens, taken))
        val ranges = joinRanges(tokens, found)
        return ranges.onEach { if (it.period.first > calendar.today || it.period.first > it.period.last) throw NotClear() }
    }

    private fun items(tokens: List<Token>, taken: Set<Int>): List<Item> {
        val isFree = { place: Int -> place in tokens.indices && place !in taken }
        val foundDays = days.find(tokens, isFree) { false }
        val future = days.findFuture(tokens, isFree)
        val ranges = foundDays.mapNotNull { daysOfOneMonth(tokens, it) } + foundDays.mapNotNull { to -> daysAfter(tokens, to, foundDays) } + numericDays(tokens)
        val items = mutableListOf<Item>()
        var place = 0
        while (place < tokens.size) {
            if (place in taken) {
                place++
                continue
            }
            // "A day" says what to count by, also where the same words are a day of their own
            val step = stepAt(tokens, place)
            val day = foundDays.find { it.first == place }
            val item = listOfNotNull(
                ranges.filter { it.first == place }.maxByOrNull { it.end }, namedUntilToday(tokens, place), named(tokens, place), lastOnes(tokens, place),
                month(tokens, place), numericMonth(tokens, place), year(tokens, place), unclearWeekday(tokens, place, day)
            ).maxByOrNull { it.end }
            val now = vocabulary.untilNow.at(tokens, place)?.length ?: 0
            when {
                // "Until today" is the end of what was said before, and no day of its own
                now > 0 && items.isNotEmpty() && place + now >= maxOf(item?.end ?: 0, day?.end ?: 0) -> place += now
                step > 0 && step >= maxOf(item?.end ?: 0, day?.end ?: 0) - place -> place += step
                // "Minggu" is a Sunday, and "minggu ini" this week
                item != null && (day == null || item.end >= day.end) -> {
                    items += item
                    place = item.end
                }
                // In Arabic "a day ago" begins like "since Saturday"
                day != null && sentences.weekdays.at(tokens, day.end) != null -> {
                    val weekday = sentences.weekdays.at(tokens, day.end)!!
                    items += Item(day.first, day.end + weekday.length, calendar.day(calendar.lastWeekday(weekday.value)))
                    place = day.end + weekday.length
                }
                // A sentence about this morning is about today, but a question about mornings is not
                day != null && vocabulary.partsOfDay.at(tokens, day.first)?.length == day.end - day.first -> throw NotClear()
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
        // "Del mes" is this one, but not in "del mes pasado"
        val isLonger = (place + 1 until place + found.length).any { (vocabulary.periods.at(tokens, it)?.length ?: 0) + it > place + found.length }
        if (isLonger) return null
        val period = calendar.named(found.value)
        val year = if (found.value.unit == ReportGranularity.YEAR) calendar.thisYear - found.value.back else null
        Item(place, place + found.length, period, year = year, goesOn = found.value.back == 0)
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
        val last = vocabulary.beforeLastMonth.at(tokens, place)?.length ?: 0
        val start = place + last + (vocabulary.beforePeriod.at(tokens, place + last)?.length ?: 0)
        val word = sentences.months.at(tokens, start) ?: vocabulary.moreMonths.at(tokens, start)
        // "Shahr 4": only where a word says that the number is a month
        val prefixed = if (word == null) vocabulary.beforeMonthNumber.at(tokens, place) else null
        val number = prefixed?.let { tokens.getOrNull(place + it.length)?.toNumber() }?.takeIf { it in 1..MONTHS }
        val month = word?.value ?: number ?: return null
        val end = if (word != null) start + word.length else place + prefixed!!.length + 1
        val after = if (word == null) 0 else vocabulary.afterLastMonth.at(tokens, end)?.length ?: 0
        if (last > 0 || after > 0) {
            // The last December before this month
            val found = calendar.month(month)
            return Item(place, end + after, if (calendar.today in found.first..found.last) calendar.yearBefore(found) else found)
        }
        return Item(place, end + (vocabulary.afterPeriod.at(tokens, end)?.length ?: 0), calendar.month(month), month = month)
    }

    /** "2025.10", "2025-10" */
    private fun numericMonth(tokens: List<Token>, place: Int): Item? {
        val token = tokens[place].takeIf { it.isNumber } ?: return null
        YEAR_AND_MONTH.matchEntire(token.text)?.let { match ->
            val (year, month) = match.destructured
            return monthItem(place, place + 1, year.number(), month.number())
        }
        val sign = tokens.getOrNull(place + 1)?.takeIf { it.isGlued && it.text in setOf("-", "/") } ?: return null
        val month = tokens.getOrNull(place + 2)?.takeIf { it.isGlued }?.toNumber() ?: return null
        val isLonger = tokens.getOrNull(place + 3)?.let { it.isGlued && it.text == sign.text } == true
        return if (isLonger || token.text.length != 4) null else monthItem(place, place + 3, token.toNumber() ?: return null, month)
    }

    private fun monthItem(first: Int, end: Int, year: Int, month: Int): Item? =
        if (year !in YEARS || month !in 1..MONTHS) null else Item(first, end, calendar.month(month, year))

    private fun year(tokens: List<Token>, place: Int): Item? {
        val start = place + (vocabulary.beforePeriod.at(tokens, place)?.length ?: 0)
        val year = tokens.getOrNull(start)?.takeIf { it.isNumber && it.text.length == 4 }?.toNumber()?.takeIf { it in YEARS } ?: return null
        val end = start + 1 + (sentences.yearWords.at(tokens, start + 1) ?: vocabulary.afterPeriod.at(tokens, start + 1))?.length.let { it ?: 0 }
        return Item(place, end, calendar.year(year), year = year)
    }

    /** A word that is a weekday only in the right place, such as "segunda" behind "desde". */
    private fun unclearWeekday(tokens: List<Token>, place: Int, day: FoundDay?): Item? {
        if (day != null) return null
        val found = sentences.unclearWeekdays.at(tokens, place) ?: return null
        val isSince = vocabulary.beforeSince.before(tokens, place) != null
        return if (isSince) Item(place, place + found.length, calendar.day(calendar.lastWeekday(found.value))) else null
    }

    /** "15.09" where days are written with a point. A question has no amounts that it could be. */
    private fun numericDays(tokens: List<Token>): List<Item> = if (!sentences.words.pointInDays) emptyList() else tokens.indices.mapNotNull { place ->
        DAY_AND_MONTH.matchEntire(tokens[place].text)?.let { match ->
            val (day, month) = match.destructured
            calendar.lastTime(month.number(), day.number())?.let { Item(place, place + 1, calendar.day(it)) }
        }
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
            val range = if (item.isRange) FoundPeriod(item.first, item.end, item.period) else items.getOrNull(index + 1)?.takeIf { !it.isRange }?.let { range(tokens, item, it) }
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
        // "Compare this month to last month" is about two of them
        val before = vocabulary.beforeRange.before(tokens, from.first) ?: vocabulary.beforeRange.at(tokens, from.first)
        val after = vocabulary.afterRange.at(tokens, to.end) ?: vocabulary.afterRange.before(tokens, to.end)
        // What stands between can have been taken along with one of the two: "до" with a day
        val isJoined = joins(vocabulary.rangeJoins) && (before != null || after != null || !isComparing(tokens)) || isNothing(tokens, from.end, to.first) && (
            vocabulary.rangeJoins.at(tokens, to.first)?.let { to.first + it.length < to.end } == true ||
                vocabulary.afterRange.at(tokens, to.end) != null && vocabulary.rangeJoins.before(tokens, from.end)?.let { from.end - it.length > from.first } == true
            )
        val isPrefixed = isNothing(tokens, from.end, to.first) && isWithPrefix(tokens[to.first], vocabulary.rangePrefix)
        val isMaybeJoined = isNothing(tokens, from.end, to.first) && isWithPrefix(tokens[to.first], vocabulary.andPrefix) || joins(vocabulary.rangeAnds)
        // "The difference between March and April" is about two periods
        val isOne = isJoined || isPrefixed && before != null || isMaybeJoined && (before != null || after != null) && !isComparing(tokens)
        if (!isOne) return null
        // "To Wednesday" is today when today is one
        val isToday = to.period.last < from.period.first && to.period.last == calendar.today - DAYS_IN_WEEK
        val last = if (isToday) calendar.today else to.period.last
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

    /** "From 1 to 15 March", "entre el 1 y el 15 de marzo": the first day is one of the month that only the second one has. */
    private fun daysOfOneMonth(tokens: List<Token>, to: FoundDay): Item? {
        val last = to.day ?: return null
        val hasMonth = (to.first until to.end).any { sentences.months.at(tokens, it) != null || vocabulary.moreMonths.at(tokens, it) != null }
        if (!hasMonth) return null
        // Back over "the" and the word between the two. "A" of "a 10 de março" can be a part of the day
        val inside = vocabulary.rangeJoins.at(tokens, to.first)?.takeIf { to.first + it.length < to.end }
        for (end in listOfNotNull(to.first, to.first + (inside?.length ?: 0)).distinct()) {
            for (small in 0..MOST_SMALL) {
                val joinEnd = end - small
                if (joinEnd <= 0 || small > 0 && !isSmall(tokens, joinEnd, end)) continue
                val join = vocabulary.rangeJoins.before(tokens, joinEnd) ?: vocabulary.rangeAnds.before(tokens, joinEnd) ?: continue
                val first = dayBefore(tokens, joinEnd - join.length) ?: continue
                val opened = opened(tokens, first.first)
                val after = vocabulary.afterRange.at(tokens, to.end) ?: vocabulary.afterRange.before(tokens, to.end)
                // In "1 y 15 de marzo" nothing says that all days between them are meant
                if (opened == null && after == null) continue
                val day = calendar.sameMonth(last, first.second) ?: throw NotClear()
                return Item(opened ?: first.first, to.end + (vocabulary.afterRange.at(tokens, to.end)?.length ?: 0), QuestionPeriod(day, last), isRange = true)
            }
        }
        return null
    }

    /** "8月1号到20号", "March 1 to 15": the second day is one of the month that only the first one has. */
    private fun daysAfter(tokens: List<Token>, from: FoundDay, all: List<FoundDay>): Item? {
        val first = from.day ?: return null
        val hasMonth = (from.first until from.end).any { sentences.months.at(tokens, it) != null || vocabulary.moreMonths.at(tokens, it) != null }
        val join = vocabulary.rangeJoins.at(tokens, from.end)?.length
        if (!hasMonth || join == null) return null
        val place = from.end + join
        val number = tokens.getOrNull(place)?.toNumber()?.takeIf { it in 1..MOST_DAYS } ?: return null
        // "To 5 April" has a month of its own
        val isOther = all.any { day -> day.first <= place && day.end > place && (day.first until day.end).any { sentences.months.at(tokens, it) != null } } ||
            vocabulary.units.at(tokens, place + 1)?.value.let { it != null && it != ReportGranularity.DAY }
        val last = calendar.sameMonth(first, number)
        if (isOther || last == null || last < first) return null
        val end = place + 1 + (sentences.afterDayNumber.at(tokens, place + 1)?.length ?: 0)
        val start = opened(tokens, from.first) ?: from.first
        return Item(start, end + (vocabulary.afterRange.at(tokens, end)?.length ?: 0), QuestionPeriod(first, last), isRange = true)
    }

    /** Where a range begins whose first number is at [place]: over "the" to "from" or "between". */
    private fun opened(tokens: List<Token>, place: Int): Int? = (0..MOST_SMALL).firstNotNullOfOrNull { small ->
        val end = place - small
        if (end < 0 || small > 0 && !isSmall(tokens, end, place)) return@firstNotNullOfOrNull null
        (vocabulary.beforeRange.before(tokens, end) ?: vocabulary.beforeSince.before(tokens, end))?.let { end - it.length }
    }

    private fun isSmall(tokens: List<Token>, from: Int, to: Int): Boolean =
        (sentences.beforeDayNumber.at(tokens, from) ?: vocabulary.articles.at(tokens, from) ?: vocabulary.beforeRange.at(tokens, from))?.length == to - from

    /** The day of the month right before [end], and where it begins: "1", "1st", "le 1er". */
    private fun dayBefore(tokens: List<Token>, end: Int): Pair<Int, Int>? {
        sentences.dayNumbers.before(tokens, end)?.let { return end - it.length to it.value }
        val number = end - (sentences.afterDayNumber.before(tokens, end)?.length ?: 0) - 1
        val day = tokens.getOrNull(number)?.toNumber()?.takeIf { it in 1..MOST_DAYS } ?: return null
        return number to day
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
        val nowBefore = vocabulary.untilNow.before(tokens, item.first)
        val isFrom = now != null && (vocabulary.beforeRange.before(tokens, item.first) ?: vocabulary.beforeRange.at(tokens, item.first)) != null
        val lastEnd = end + (now?.length ?: 0)
        val isUntilNow = now != null || item.goesOn && nowBefore != null
        if (before == null && after == null && !isInside && !isFrom && !isUntilNow) return FoundPeriod(item.first, lastEnd, item.period)
        val first = item.first - (before ?: nowBefore.takeIf { isUntilNow })?.length.let { it ?: 0 }
        return FoundPeriod(first, lastEnd, QuestionPeriod(item.period.first, calendar.today))
    }

    private fun Token.toNumber(): Int? = if (!isNumber || text.length !in 1..4 || !text.all { it.isDigit() }) null else text.number()

    private companion object {
        const val MOST = 99
        const val MONTHS = 12
        const val DAYS_IN_WEEK = 7
        const val MOST_DAYS = 31

        /** Small words between "from" and a number. */
        const val MOST_SMALL = 2
        val YEARS = 1990..2100
        val YEAR_AND_MONTH = Regex("(\\d{4})\\.(\\d{1,2})")
        val DAY_AND_MONTH = Regex("(\\d{1,2})\\.(\\d{1,2})")

        fun String.number(): Int = fold(0) { number, char -> number * 10 + char.digitToInt() }
    }
}
