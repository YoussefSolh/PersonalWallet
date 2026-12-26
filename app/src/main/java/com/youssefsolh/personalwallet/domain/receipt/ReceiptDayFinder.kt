package com.youssefsolh.personalwallet.domain.receipt

import com.youssefsolh.personalwallet.domain.sentence.SentenceWords
import com.youssefsolh.personalwallet.domain.sentence.Tokenizer.Companion.toKey
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.util.Calendar
import java.util.TimeZone

/**
 * Finds the day of the purchase: the only one on the receipt that is not in the future and not more than a year ago.
 * Where a date can be read in two ways that are both possible, there is none.
 */
internal class ReceiptDayFinder(private val today: Long, private val mayBeMonthFirst: Boolean = false) {

    fun find(lines: List<String>): Long? {
        val days = mutableSetOf<Long>()
        for (line in lines) {
            if (line.none { it.isDigit() } || ReceiptVocabulary.namesOtherDay(line)) continue
            for (readings in datesIn(line)) {
                val possible = readings.filter(::isPossible).toSet()
                if (possible.size > 1) return null
                days += possible
            }
        }
        return days.singleOrNull()
    }

    fun isPossible(day: Long): Boolean = day in today - OLDEST_DAYS..today

    /** Every date with all the ways to read it. */
    private fun datesIn(line: String): List<List<Long>> {
        val key = line.toKey()
        return YEAR_FIRST.findAll(line).map { listOfNotNull(dayOf(it.number(1), it.number(2), it.number(3))) }.toList() +
            YEAR_LAST.findAll(line).map { it.readings() } +
            DAY_AND_NAME.findAll(key).map { listOfNotNull(namedDay(it.groupValues[2], it.number(1), it.number(3))) } +
            NAME_AND_DAY.findAll(key).map { listOfNotNull(namedDay(it.groupValues[1], it.number(2), it.number(3))) }
    }

    private fun MatchResult.number(group: Int): Int = groupValues[group].toInt()

    private fun MatchResult.readings(): List<Long> {
        val (one, two, three) = Triple(number(1), number(3), number(4))
        val isShort = groupValues[4].length == 2
        val year = if (isShort) CENTURY + three else three
        return listOfNotNull(
            dayOf(year, two, one),
            if (mayBeMonthFirst) dayOf(year, one, two) else null,
            // 26-12-24 can begin with the year
            if (isShort) dayOf(CENTURY + one, two, three) else null
        )
    }

    private fun namedDay(name: String, day: Int, year: Int): Long? = months[name.trimEnd('.')]?.let { dayOf(year, it, day) }

    internal companion object {
        /** Older receipts are rare, and a misread year is not. */
        const val OLDEST_DAYS = 366L
        private const val CENTURY = 2000

        private const val SPACE = " ?"
        private val YEAR_FIRST = Regex("(?<![0-9.,/?-])([0-9]{4})$SPACE[-/.\u5E74]$SPACE([0-9]{1,2})$SPACE[-/.\u6708]$SPACE([0-9]{1,2})(?![0-9?])")
        private val YEAR_LAST = Regex("(?<![0-9.,/?-])([0-9]{1,2})$SPACE([-/.])$SPACE([0-9]{1,2})$SPACE\\2$SPACE([0-9]{4}|[0-9]{2})(?![0-9?]|[./-][0-9])")
        private const val NAME = "([\\p{L}\\p{M}]{3,12})"
        private val DAY_AND_NAME = Regex("(?<![0-9?])([0-9]{1,2})(?:st|nd|rd|th)?[ .-]{1,3}(?:de |of )?$NAME[ .,-]{1,3}(?:de )?([0-9]{4})(?![0-9?])")
        private val NAME_AND_DAY = Regex("(?<![\\p{L}\\p{M}])$NAME[ .]{1,2}([0-9]{1,2})(?:st|nd|rd|th)?,? {1,2}([0-9]{4})(?![0-9?])")

        /** The names of all languages. One that stands for two months is left out. */
        private val months: Map<String, Int> by lazy {
            listOf("en", "ar", "es", "fr", "pt", "id", "hi", "bn", "ru")
                .flatMap { language -> SentenceWords.of(language)!!.months.flatMapIndexed { place, names -> names.split(',').map { it.trim().toKey() to place + 1 } } }
                .groupBy({ it.first }, { it.second })
                .mapNotNull { (name, places) -> places.distinct().singleOrNull()?.let { name to it } }
                .toMap()
        }

        fun dayOf(year: Int, month: Int, day: Int): Long? {
            if (year !in 1990..2199 || month !in 1..12 || day !in 1..31) return null
            val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(year, month - 1, day)
            }
            return if (calendar.get(Calendar.DAY_OF_MONTH) == day) calendar.timeInMillis.floorDiv(LocalDays.DAY_MILLIS) else null
        }
    }
}
