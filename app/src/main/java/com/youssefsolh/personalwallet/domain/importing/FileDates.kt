package com.youssefsolh.personalwallet.domain.importing

import java.text.DateFormat
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** In which order the numbers of a date stand. */
enum class DateOrder { DAY_FIRST, MONTH_FIRST, YEAR_FIRST }

/** [isSure] is false when the dates could be read in another order as well. */
class DateOrderGuess(val order: DateOrder, val isSure: Boolean)

/** A moment in a file. Without a time of day it is the noon of the day. */
class FileMoment(val millis: Long, val hasTime: Boolean)

/** A date as it is written, before anyone knows which of its numbers is the month. */
internal class WrittenDate(
    private val numbers: IntArray,
    /** How many digits each number has. A year may have only two. */
    private val digits: IntArray,
    /** The month when it is written as a word, else 0. */
    private val month: Int,
    val secondOfDay: Int?,
    /** How far the written time is from UTC in minutes, where the file says so. */
    val offset: Int?,
    /** False when something else follows that is no time. */
    val isWhole: Boolean
) {
    /** Whether the date can be read in one way only. */
    val isClear: Boolean get() = month > 0 || digits[0] > 2

    class Day(val year: Int, val month: Int, val day: Int) {
        /** Days in a row have numbers in a row. */
        val number: Int
            get() {
                // March is the first month here, so that the day added in a leap year is the last one
                val years = if (month > 2) year else year - 1
                val months = (month + 9) % 12
                return years * 365 + years / 4 - years / 100 + years / 400 + (months * 306 + 5) / 10 + day
            }
    }

    /** Null when that would be no day of the calendar. */
    fun inOrder(order: DateOrder, thisYear: Int): Day? {
        val (year, monthNumber, day) = when {
            month > 0 -> if (digits[0] > 2) Triple(0, month, numbers[1]) else Triple(1, month, numbers[0])
            digits[0] > 2 || order == DateOrder.YEAR_FIRST -> Triple(0, numbers[1], numbers[2])
            order == DateOrder.DAY_FIRST -> Triple(2, numbers[1], numbers[0])
            else -> Triple(2, numbers[0], numbers[1])
        }
        val fullYear = when {
            digits[year] > 2 -> numbers[year]
            // "68" is more likely to be long ago than far ahead
            numbers[year] > thisYear % 100 + 10 -> numbers[year] + 1900
            else -> numbers[year] + 2000
        }
        // Nobody writes a year with one digit, or with three
        if (digits[year] % 2 == 1 || fullYear !in 1900..2199 || monthNumber !in 1..12 || day !in 1..daysIn(monthNumber, fullYear)) return null
        // The second number that could be a year is one with more than two digits
        if (month == 0 && year == 0 && digits[2] > 2) return null
        return Day(fullYear, monthNumber, day)
    }

    private fun daysIn(month: Int, year: Int) = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    companion object {
        /** Null when the text does not begin with a date. */
        fun parse(text: String): WrittenDate? {
            val written = text.withPlainDigits().trim()
            if (written.length !in 5..MAX_LENGTH) return null
            val numbers = IntArray(3)
            val digits = IntArray(3)
            var count = 0
            var month = 0
            var monthWord = ""
            var position = 0
            while (count < 3 && !(count == 2 && month > 0)) {
                if (position >= written.length) return null
                val start = position
                val char = written[position]
                when {
                    char in '0'..'9' -> {
                        while (position < written.length && written[position] in '0'..'9') position++
                        val length = position - start
                        if (count == 0 && month == 0 && (length == 8 || length == 14)) return compact(written, start, length)
                        if (length > 4) return null
                        numbers[count] = written.substring(start, position).toInt()
                        digits[count++] = length
                    }
                    char in SEPARATORS -> position++
                    isLetter(char) -> {
                        while (isLetterAt(written, position) || (written.getOrNull(position) == ' ' && isLetterAt(written, position + 1))) position++
                        val words = written.substring(start, position).fold()
                        // Some months of the Levant have names of two words
                        for (word in if (words in DateWords.months) listOf(words) else words.split(' ')) {
                            val number = DateWords.months[word]
                            when {
                                // "mar" is the month of March, but also a Tuesday in front of another month
                                number != null && (month == 0 || monthWord in DateWords.fillers) -> {
                                    month = number
                                    monthWord = word
                                }
                                word !in DateWords.fillers -> return null
                            }
                        }
                    }
                    else -> return null
                }
            }
            val rest = written.substring(position)
            val time = TimeOfDay.parse(rest)
            return WrittenDate(numbers, digits, month, time?.second, time?.offset, isWhole = time != null || rest.none { it.isLetterOrDigit() })
        }

        /** "20260315", as banks write it, or with the time "20260315103000". */
        private fun compact(text: String, start: Int, length: Int): WrittenDate {
            fun number(from: Int, count: Int) = text.substring(start + from, start + from + count).toInt()
            val second = if (length == 14) number(8, 2) * 3600 + number(10, 2) * 60 + number(12, 2) else null
            val time = if (second == null) TimeOfDay.parse(text.substring(start + length)) else null
            return WrittenDate(
                numbers = intArrayOf(number(0, 4), number(4, 2), number(6, 2)),
                digits = intArrayOf(4, 2, 2),
                month = 0,
                secondOfDay = second?.takeIf { it < 86_400 } ?: time?.second,
                offset = time?.offset,
                isWhole = true
            )
        }

        private fun isLetterAt(text: String, position: Int) = position < text.length && isLetter(text[position])

        private fun isLetter(char: Char) =
            char.isLetter() || char.category == CharCategory.NON_SPACING_MARK || char.category == CharCategory.COMBINING_SPACING_MARK

        private const val MAX_LENGTH = 60
        private const val SEPARATORS = "/-.,' 年月日号號،॰"
    }
}

/** The time in "10:30", "2:30:15 PM" or "T10:30:00+01:00". */
internal class TimeOfDay(val second: Int, val offset: Int?) {
    companion object {
        private val CLOCK = Regex("(\\d{1,2})[:.h](\\d{2})(?:[:.](\\d{2})(?:[.,]\\d{1,9})?)?")
        private val OFFSET = Regex("([+-])(\\d{1,2}):?(\\d{2})?$")
        private val AM = setOf("am", "a", "ص", "صباحا", "上午", "पूर्वाह्न", "পূর্বাহ্ন", "পূর্বাহ্ণ", "дп").map { it.fold() }.toSet()
        private val PM = setOf("pm", "p", "م", "مساء", "下午", "晚上", "अपराह्न", "অপরাহ্ন", "অপরাহ্ণ", "пп").map { it.fold() }.toSet()

        fun parse(text: String): TimeOfDay? {
            val written = text.withPlainDigits().trim()
            val clock = CLOCK.find(written) ?: return null
            var hour = clock.groupValues[1].toInt()
            val minute = clock.groupValues[2].toInt()
            val second = clock.groupValues[3].ifEmpty { "0" }.toInt()
            val before = written.substring(0, clock.range.first)
            val after = written.substring(clock.range.last + 1).trim()
            if (before.any { it.isDigit() }) return null

            // "p. m." is one word in two pieces
            val word = (before + after).filter { it.isLetter() || it.category == CharCategory.NON_SPACING_MARK }.fold().removePrefix("t")
            when (word) {
                in AM -> if (hour == 12) hour = 0
                in PM -> if (hour < 12) hour += 12
            }
            if (hour > 23 || minute > 59 || second > 59) return null
            val offset = when {
                (word == "z" || word == "utc" || word == "gmt") && after.none { it.isDigit() } -> 0
                else -> OFFSET.find(after)?.let { match ->
                    val (sign, hours, minutes) = match.destructured
                    (hours.toInt() * 60 + minutes.ifEmpty { "0" }.toInt()) * if (sign == "-") -1 else 1
                }
            }
            return TimeOfDay(hour * 3600 + minute * 60 + second, offset)
        }
    }
}

/** The names of months and weekdays, long and short, in the ten languages of the app. */
private object DateWords {

    private val locales = listOf(
        "en", "en-GB", "zh", "hi", "es", "ar", "ar-LB", "ar-DZ", "ar-MA", "fr", "bn", "pt", "ru", "id"
    ).map { Locale.forLanguageTag(it) }

    /** Also in use, but not what the phone writes. */
    private val otherSpellings = mapOf(
        "sept" to 9, "set" to 9, "agt" to 8, "ags" to 8, "nop" to 11, "জানুয়ারি" to 1, "ফেব্রুয়ারি" to 2, "अक्टूबर" to 10, "सितम्बर" to 9,
        "नवम्बर" to 11, "दिसम्बर" to 12
    )

    val months: Map<String, Int> = buildMap {
        for (locale in locales) {
            val symbols = DateFormatSymbols.getInstance(locale)
            // Some languages have two forms of a month's name: with a day in front of it, and alone
            val alone = SimpleDateFormat("LLLL", locale)
            for (month in 0..11) {
                val names = listOf(
                    symbols.months[month], symbols.shortMonths[month], alone.format(GregorianCalendar(2001, month, 15).time)
                )
                names.map { it.fold() }.filter { name -> name.any { it.isLetter() } }.forEach { putIfAbsent(it, month + 1) }
            }
        }
        otherSpellings.forEach { (name, month) -> putIfAbsent(name.fold(), month) }
    }

    /** Words that may stand in a date and change nothing. */
    val fillers: Set<String> = buildSet {
        addAll(listOf("de", "del", "г", "года", "st", "nd", "rd", "th", "of", "the", "le", "في", "يوم"))
        for (locale in locales) {
            val symbols = DateFormatSymbols.getInstance(locale)
            (symbols.weekdays + symbols.shortWeekdays).filter { it.isNotEmpty() }.forEach { add(it.fold()) }
        }
    }
}

/** Reads the dates of a file, whose rows are all written in one [order]. Not for more than one thread. */
class DateReader(private val order: DateOrder, now: Long, zone: TimeZone = TimeZone.getDefault()) {

    private val local = GregorianCalendar(zone, Locale.ROOT)
    private val utc = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.ROOT)
    private val thisYear = local.apply { timeInMillis = now }.get(Calendar.YEAR)

    /** [time] is the text of a column of its own. Null when [date] is no date. */
    fun read(date: String, time: String = ""): FileMoment? {
        val written = WrittenDate.parse(date) ?: return null
        val day = written.inOrder(order, thisYear) ?: return null
        val second = (if (time.isBlank()) null else TimeOfDay.parse(time)?.second) ?: written.secondOfDay
        val calendar = if (written.offset != null) utc else local
        calendar.clear()
        calendar.set(day.year, day.month - 1, day.day, 0, 0, second ?: NOON)
        return FileMoment(calendar.timeInMillis - (written.offset ?: 0) * 60_000L, hasTime = second != null)
    }

    companion object {
        /** Far from midnight, so that another time zone does not make another day of it. */
        private const val NOON = 12 * 3600

        /**
         * The order that turns all [texts] into days of the calendar: "13/01" can only begin with
         * the day. When more than one does, the likelier one, which then has to be confirmed.
         * Null when none of the texts is a date.
         */
        fun findOrder(texts: Sequence<String>, now: Long, locale: Locale = Locale.getDefault()): DateOrderGuess? {
            val thisYear = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
            val today = GregorianCalendar().apply { timeInMillis = now }.let {
                WrittenDate.Day(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)).number
            }
            var dates = 0
            var unclear = 0
            var dots = 0
            val candidates = DateOrder.entries.map { OrderCandidate(it, thisYear, today) }
            for (text in texts) {
                val written = WrittenDate.parse(text) ?: continue
                dates++
                if (!written.isClear) unclear++
                if ('.' in text) dots++
                candidates.forEach { it.look(written) }
            }
            val most = candidates.maxOf { it.days }
            if (most == 0) return null
            if (unclear == 0) return DateOrderGuess(DateOrder.YEAR_FIRST, isSure = true)

            // One row in fifty may have a slip of the pen
            val possible = candidates.filter { it.days >= most - dates / 50 }.sortedBy { it.distance }
            possible.singleOrNull()?.let { return DateOrderGuess(it.order, isSure = true) }

            val usual = if (isMonthFirst(locale)) DateOrder.MONTH_FIRST else DateOrder.DAY_FIRST
            val likely = when {
                dots * 2 > dates -> possible.firstOrNull { it.order == DateOrder.DAY_FIRST }
                // Rows are written day after day. In the wrong order they jump from month to month
                possible[0].distance * 2 < possible[1].distance -> possible[0]
                else -> possible.singleOrNull { it.ahead == 0 }
            }
            val order = likely?.order ?: possible.firstOrNull { it.order == usual }?.order ?: possible[0].order
            return DateOrderGuess(order, isSure = false)
        }

        private fun isMonthFirst(locale: Locale): Boolean =
            (DateFormat.getDateInstance(DateFormat.SHORT, locale) as? SimpleDateFormat)
                ?.toPattern()?.firstOrNull { it in "yMd" } == 'M'
    }

    private class OrderCandidate(val order: DateOrder, private val thisYear: Int, private val today: Int) {
        var days = 0
        var ahead = 0

        /** How many days there are from row to row, all together. */
        var distance = 0L
        private var last: Int? = null

        fun look(date: WrittenDate) {
            val day = date.inOrder(order, thisYear)?.number ?: return
            days++
            if (day > today + 1) ahead++
            last?.let { distance += abs(day - it) }
            last = day
        }
    }
}
