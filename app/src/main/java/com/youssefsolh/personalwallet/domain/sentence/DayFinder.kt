package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.util.Calendar
import java.util.TimeZone

/** A calendar day in a sentence, from the token [first] to before [end]. Null when it is not clear which day it is. */
internal class FoundDay(
    val first: Int,
    val end: Int,
    val day: Long?,
    /** Said with a number, not only as a weekday. */
    val isExact: Boolean = true
)

/**
 * Finds the day a sentence speaks of. It is never in the future, unless the year is said: "on the
 * 28th", said on the 20th, is last month's.
 */
internal class DayFinder(private val vocabulary: Vocabulary, context: SentenceContext) {
    private val words = vocabulary.words
    private val today = LocalDays.number(context.now, context.zone)
    private val monthFirst: Boolean? = context.monthFirst ?: vocabulary.words.monthFirst
    private val pointIsDecimal = context.decimalSeparator == '.'
    private val thisYear: Int
    private val thisMonth: Int

    init {
        val calendar = utc().apply { timeInMillis = today * LocalDays.DAY_MILLIS }
        thisYear = calendar.get(Calendar.YEAR)
        thisMonth = calendar.get(Calendar.MONTH) + 1
    }

    /** Whether a day to come is named: "tomorrow", "next Friday". Such a day is not taken, only noticed. */
    fun findFuture(tokens: List<Token>, isFree: (Int) -> Boolean): List<IntRange> {
        val days = find(tokens, isFree) { false }
        return tokens.indices.filter { place -> isFree(place) && days.none { place in it.first until it.end } }.mapNotNull { place ->
            val tomorrow = tomorrowAt(tokens, place)
            when {
                tomorrow != null -> place until place + tomorrow
                isNextWeekday(tokens, place) ->
                    place until place + (vocabulary.weekdays.at(tokens, place) ?: vocabulary.unclearWeekdays.at(tokens, place))!!.length
                isNextDay(tokens, place) -> place..place
                else -> null
            }
        }
    }

    /** The number of words that say "tomorrow" from [place] on. */
    private fun tomorrowAt(tokens: List<Token>, place: Int): Int? =
        vocabulary.tomorrow.at(tokens, place)?.length?.takeIf { vocabulary.beforeNotTomorrow.before(tokens, place) == null }

    /** The Hindi word for yesterday is tomorrow behind "the coming". */
    private fun isNextDay(tokens: List<Token>, place: Int): Boolean =
        vocabulary.daysAgo.at(tokens, place)?.value?.let { it > 0 } == true && vocabulary.beforeNext.before(tokens, place) != null

    private fun isNextWeekday(tokens: List<Token>, place: Int): Boolean {
        val found = vocabulary.weekdays.at(tokens, place) ?: vocabulary.unclearWeekdays.at(tokens, place) ?: return false
        return vocabulary.beforeNext.before(tokens, place) != null || vocabulary.afterNext.at(tokens, place + found.length) != null
    }

    fun find(tokens: List<Token>, isFree: (Int) -> Boolean, isCurrencyAt: (Int) -> Boolean): List<FoundDay> {
        val found = mutableListOf<FoundDay>()
        var place = 0
        while (place < tokens.size) {
            // With "last" or "morning" around it: in "senin kemarin" the second word is no day of its own
            val day = if (isFree(place) && tomorrowAt(tokens, place) == null) at(tokens, place, isFree, isCurrencyAt)?.let { withWordsAround(tokens, it, isFree) } else null
            if (day != null) found += day
            place = day?.end ?: (place + (tomorrowAt(tokens, place) ?: 1))
        }
        return found
    }

    private fun at(tokens: List<Token>, place: Int, isFree: (Int) -> Boolean, isCurrencyAt: (Int) -> Boolean): FoundDay? =
        ago(tokens, place)
            ?: vocabulary.daysAgo.at(tokens, place)?.takeUnless { isNextDay(tokens, place) }?.let { FoundDay(place, place + it.length, today - it.value) }
            ?: written(tokens, place)
            ?: writtenBehindWord(tokens, place)
            ?: writtenWithPoint(tokens, place, isCurrencyAt)
            ?: withYearFirst(tokens, place, isCurrencyAt)
            ?: withMonth(tokens, place, isCurrencyAt)
            ?: ofThisMonth(tokens, place, isFree, isCurrencyAt)
            ?: weekday(tokens, place, isFree)

    /** "3 days ago", "hace 3 días". */
    private fun ago(tokens: List<Token>, place: Int): FoundDay? {
        val before = if (words.beforeAgo.isEmpty()) null else (vocabulary.beforeAgo.at(tokens, place) ?: return null)
        val numberPlace = place + (before?.length ?: 0)
        val token = tokens.getOrNull(numberPlace) ?: return null
        val (number, length) = if (token.isNumber) {
            (token.toSmallNumber() ?: return null) to 1
        } else {
            val word = vocabulary.numbers.at(tokens, numberPlace)
            // "A week ago". The Indonesian "minggu lalu" is some day last week
            val isOne = vocabulary.agoUnits.at(tokens, numberPlace) != null && vocabulary.unclearWeekdays.at(tokens, numberPlace) == null
            if (word == null) 1 to (if (isOne) 0 else return null) else word.value.value.toInt() to word.length
        }
        val unit = vocabulary.agoUnits.at(tokens, numberPlace + length) ?: return null
        val end = numberPlace + length + unit.length
        val after = if (words.afterAgo.isEmpty()) null else (vocabulary.afterAgo.at(tokens, end) ?: return null)
        // "300 a week ago" is an amount and a day
        if (number !in 0..MOST_DAYS / unit.value) return null
        return FoundDay(place, end + (after?.length ?: 0), today - number.toLong() * unit.value)
    }

    /** "Le 05/03/2026" */
    private fun writtenBehindWord(tokens: List<Token>, place: Int): FoundDay? {
        val start = place + (vocabulary.beforeDayNumber.at(tokens, place)?.length ?: return null)
        return if (start < tokens.size) written(tokens, start)?.let { FoundDay(place, it.end, it.day) } else null
    }

    /** "25.12" where prices have a comma: at the beginning or beside another number, which is the price then. */
    private fun writtenWithPoint(tokens: List<Token>, place: Int, isCurrencyAt: (Int) -> Boolean): FoundDay? {
        if (!words.pointInDays || pointIsDecimal || !DAY_WITH_POINT.matches(tokens[place].text) || isCurrencyAt(place + 1)) return null
        val isBesideNumber = tokens.getOrNull(place - 1)?.isNumber == true || tokens.getOrNull(place + 1)?.isNumber == true
        if (!isBesideNumber && (place > 0 || tokens.count { it.isNumber } < 2)) return null
        val (day, month) = tokens[place].text.split('.').map { it.toInt() }
        return dayIn(null, month, day)?.let { FoundDay(place, place + 1, it) }
    }

    /** "5/12", "05.12.2026" and "2026-12-05". */
    private fun written(tokens: List<Token>, place: Int): FoundDay? {
        if (!tokens[place].isNumber) return null
        val parts = mutableListOf<String>()
        var signs = ""
        var end = place
        val pieces = tokens[place].text.split('.')
        if (pieces.size > 1) {
            if (pieces.any { piece -> !piece.all { it.isDigit() } }) return null
            parts += pieces
            signs = ".".repeat(pieces.size - 1)
            end++
        } else {
            while (true) {
                val token = tokens.getOrNull(end)?.takeIf { it.isNumber && it.text.all { char -> char.isDigit() } } ?: break
                parts += token.text
                end++
                val sign = tokens.getOrNull(end)?.takeIf { it.isGlued && it.text in setOf("/", "-") && tokens.getOrNull(end + 1)?.let { next -> next.isNumber && next.isGlued } == true }
                    ?: break
                signs += sign.text
                end++
            }
        }
        if (parts.size !in 2..3 || signs.length != parts.size - 1 || signs.toSet().size > 1) return null
        val numbers = parts.map { it.toSmallNumber() ?: return null }
        val isDotted = signs[0] == '.'
        // "5.12" is an amount, "05.12" and "5.12.26" are days. "2-3" is neither
        if (parts.size == 2 && (signs[0] == '-' || isDotted && !(parts[0].length == 2 && parts[0].digitAt(0) == 0 && parts[1].length == 2))) return null
        if (parts[0].length == 4) return FoundDay(place, end, (dayOf(numbers[0], numbers[1], numbers.getOrNull(2) ?: return null) ?: return null))

        val year = numbers.getOrNull(2)?.let { if (parts[2].length == 2) 2000 + it else it }
        if (year != null && year !in YEARS) return null
        val dayFirst = dayIn(year, month = numbers[1], day = numbers[0])
        val monthFirst = dayIn(year, month = numbers[0], day = numbers[1])
        val day = when {
            dayFirst == null && monthFirst == null -> return null
            isDotted || dayFirst == monthFirst -> dayFirst ?: monthFirst
            dayFirst == null -> monthFirst
            monthFirst == null -> dayFirst
            // The 5th of December or the 12th of May: only the region knows
            else -> when (this.monthFirst) {
                true -> monthFirst
                false -> dayFirst
                null -> null
            }
        }
        return FoundDay(place, end, day)
    }

    /** "2026年12月5日" */
    private fun withYearFirst(tokens: List<Token>, place: Int, isCurrencyAt: (Int) -> Boolean): FoundDay? {
        val year = tokens[place].takeIf { it.text.length == 4 }?.toSmallNumber()?.takeIf { it in YEARS } ?: return null
        val start = place + 1 + (vocabulary.yearWords.at(tokens, place + 1)?.length ?: return null)
        val month = vocabulary.months.at(tokens, start) ?: return null
        val day = dayNumberAt(tokens, start + month.length)?.takeIf { !isCurrencyAt(it.end) } ?: return null
        return FoundDay(place, day.end, dayIn(year, month.value, day.day) ?: return null)
    }

    /** "The 5th of December 2026", "December 5", "12月5日". */
    private fun withMonth(tokens: List<Token>, place: Int, isCurrencyAt: (Int) -> Boolean): FoundDay? {
        val start = place + (vocabulary.beforeDayNumber.at(tokens, place)?.length ?: 0)
        val number = dayNumberAt(tokens, start)
        if (number != null) {
            val between = vocabulary.betweenDayAndMonth.at(tokens, number.end)?.length ?: 0
            val month = vocabulary.months.at(tokens, number.end + between)
            if (month != null) {
                val end = number.end + between + month.length
                val other = if (words.dayAfterMonth && !number.isClear && start == place) dayNumberAt(tokens, end)?.takeIf { !isCurrencyAt(it.end) } else null
                if (other == null) return dayAndYear(tokens, place, end, month.value, number.day, isCurrencyAt)
                // "5 december 10": one of the two is the day, and the other the amount
                val isWithYear = tokens.getOrNull(other.end)?.toSmallNumber().let { it != null && it in YEARS } && !isCurrencyAt(other.end + 1)
                return when {
                    other.isClear || isWithYear || monthFirst == true -> null
                    monthFirst == false -> dayAndYear(tokens, place, end, month.value, number.day, isCurrencyAt)
                    else -> FoundDay(place, other.end, null)
                }
            }
        }
        if (!words.dayAfterMonth) return null
        val month = vocabulary.months.at(tokens, place) ?: return null
        val after = place + month.length
        val joined = after + (vocabulary.beforeDayNumber.at(tokens, after)?.length ?: 0)
        val day = dayNumberAt(tokens, joined)?.takeIf { !isCurrencyAt(it.end) } ?: return null
        return dayAndYear(tokens, place, day.end, month.value, day.day, isCurrencyAt)
    }

    private fun dayAndYear(tokens: List<Token>, first: Int, end: Int, month: Int, day: Int, isCurrencyAt: (Int) -> Boolean): FoundDay? {
        val between = vocabulary.betweenDayAndMonth.at(tokens, end)?.length ?: if (tokens.getOrNull(end)?.text == ",") 1 else 0
        val year = tokens.getOrNull(end + between)?.takeIf { it.isNumber && it.text.length == 4 }?.toSmallNumber()
            ?.takeIf { it in YEARS && !isCurrencyAt(end + between + 1) }
        val yearEnd = end + between + 1
        val last = if (year == null) end else yearEnd + (vocabulary.yearWords.at(tokens, yearEnd)?.length ?: 0)
        return FoundDay(first, last, dayIn(year, month, day) ?: return null)
    }

    /** "On the 5th", "el 5", "5号". */
    private fun ofThisMonth(tokens: List<Token>, place: Int, isFree: (Int) -> Boolean, isCurrencyAt: (Int) -> Boolean): FoundDay? {
        val before = vocabulary.beforeDayNumber.at(tokens, place)
        val number = dayNumberAt(tokens, place + (before?.length ?: 0)) ?: return null
        if (isCurrencyAt(number.end) || tokens.getOrNull(number.end)?.isNumber == true && tokens[number.end].isGlued) return null
        // "Line 5" in Chinese begins like "the 5th"
        val counted = vocabulary.countedThings.at(tokens, place + (before?.length ?: 0) + 1)
        if (counted != null && place + (before?.length ?: 0) + 1 + counted.length >= number.end + 1) return null
        val isSaid = when {
            // "The 5" may be anything, "the 5th" is a day, and "5th avenue" is not
            number.isClear -> before != null || words.plainDayNumbers || number.end == tokens.size || !isFree(number.end) || !tokens[number.end].isWord
            else -> before != null && words.plainDayNumbers
        }
        if (!isSaid) return null
        var month = thisMonth
        var year = thisYear
        repeat(MONTHS_BACK) {
            val day = dayOf(year, month, number.day)
            if (day != null && day <= today) return FoundDay(place, number.end, day)
            month = if (month == 1) 12.also { year-- } else month - 1
        }
        return null
    }

    private class DayNumber(val day: Int, val end: Int, val isClear: Boolean)

    private fun dayNumberAt(tokens: List<Token>, place: Int): DayNumber? {
        val token = tokens.getOrNull(place) ?: return null
        val word = vocabulary.dayNumbers.at(tokens, place)
        if (word != null && vocabulary.beforeHour.before(tokens, place) != null) return null
        if (word != null) return DayNumber(word.value, place + word.length, isClear = true)
        if (!token.isNumber || token.text.length > 2) return null
        val number = token.toSmallNumber()?.takeIf { it in 1..31 } ?: return null
        val hyphen = if (tokens.getOrNull(place + 1)?.let { it.isGlued && it.text == "-" } == true) 1 else 0
        val after = vocabulary.afterDayNumber.at(tokens, place + 1 + hyphen)
        return if (after == null) DayNumber(number, place + 1, isClear = false) else DayNumber(number, place + 1 + hyphen + after.length, isClear = true)
    }

    private fun weekday(tokens: List<Token>, place: Int, isFree: (Int) -> Boolean): FoundDay? {
        if (isUnit(tokens, place)) return null
        val clear = vocabulary.weekdays.at(tokens, place)
        val found = clear ?: vocabulary.unclearWeekdays.at(tokens, place) ?: return null
        val end = place + found.length
        if (isNextWeekday(tokens, place)) return null
        if (clear == null) {
            val isAtEdge = end == tokens.size || !isFree(end) || !tokens[end].isWord
            // "Quinta passada" is a Thursday, but "minggu lalu" is last week
            val hasWordAfter = vocabulary.afterDay.at(tokens, end) != null && vocabulary.afterAgo.at(tokens, end) == null
            val isCounted = tokens.getOrNull(place - 1)?.isNumber == true && vocabulary.agoUnits.at(tokens, place) != null
            if (isCounted || vocabulary.beforeDay.before(tokens, place) == null && !isAtEdge && !hasWordAfter) return null
        }
        val daysBack = Math.floorMod(weekdayOf(today) - found.value, 7)
        return FoundDay(place, end, today - if (daysBack == 0) 7 else daysBack, isExact = false)
    }

    /** "Лампа 60 вт", "60вт" and "60 вт 120" speak of watts, and "обед 60 вт" of a Tuesday. */
    private fun isUnit(tokens: List<Token>, place: Int): Boolean {
        if (tokens.getOrNull(place - 1)?.isNumber != true) return false
        if (words.measuredThings.isEmpty() || vocabulary.countedThings.at(tokens, place) == null || vocabulary.weekdays.at(tokens, place) == null) return false
        return tokens[place].isGlued || tokens[place].text.first().isUpperCase() || tokens.getOrNull(place + 1)?.isNumber == true ||
            tokens.indices.any { vocabulary.measuredThings.at(tokens, it) != null }
    }

    /** Takes "on" and "last" along, which mean nothing without the day. */
    private fun withWordsAround(tokens: List<Token>, day: FoundDay, isFree: (Int) -> Boolean): FoundDay {
        val before = vocabulary.beforeDay.before(tokens, day.first)?.takeIf { word -> (day.first - word.length until day.first).all(isFree) }
        val after = vocabulary.afterDay.at(tokens, day.end)?.takeIf { word -> (day.end until day.end + word.length).all(isFree) }
        return FoundDay(day.first - (before?.length ?: 0), day.end + (after?.length ?: 0), day.day, day.isExact)
    }

    /** With a year that day, and without one the last time it came round. */
    private fun dayIn(year: Int?, month: Int, day: Int): Long? {
        if (year != null) return dayOf(year, month, day)
        // Up to eight years back: the 29th of February
        return (0..8).firstNotNullOfOrNull { back -> dayOf(thisYear - back, month, day)?.takeIf { it <= today } }
    }

    private fun dayOf(year: Int, month: Int, day: Int): Long? {
        if (month !in 1..12 || day !in 1..31 || year !in YEARS) return null
        val calendar = utc().apply {
            clear()
            set(year, month - 1, day)
        }
        if (calendar.get(Calendar.DAY_OF_MONTH) != day) return null
        return calendar.timeInMillis.floorDiv(LocalDays.DAY_MILLIS)
    }

    /** 0 is Monday. The first day of 1970 was a Thursday. */
    private fun weekdayOf(day: Long): Int = Math.floorMod(day + 3, 7L).toInt()

    private fun utc() = Calendar.getInstance(TimeZone.getTimeZone("UTC"))

    private companion object {
        const val MOST_DAYS = 99
        val DAY_WITH_POINT = Regex("\\d{1,2}[.]\\d{2}")
        const val MONTHS_BACK = 3
        val YEARS = 1990..2100

        fun Token.toSmallNumber(): Int? = if (isNumber) text.toSmallNumber() else null

        fun String.toSmallNumber(): Int? =
            if (length !in 1..4 || !all { it.isDigit() }) null else fold(0) { number, char -> number * 10 + char.digitToInt() }

        fun String.digitAt(place: Int): Int = this[place].digitToInt()
    }
}
