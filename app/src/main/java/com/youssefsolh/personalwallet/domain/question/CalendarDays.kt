package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import java.util.Calendar
import java.util.TimeZone

/** Turns what was said into days: "last month", "March", "the last 3 weeks". */
class CalendarDays(now: Long, private val zone: TimeZone, private val periods: Periods) {

    val today: Long = LocalDays.number(now, zone)
    val thisYear: Int = dateOf(today).get(Calendar.YEAR)

    /** As the user counts them: a month begins on the day chosen in Settings. */
    fun named(period: NamedPeriod): QuestionPeriod {
        var found = containing(today, period.unit)
        repeat(period.back) { found = containing(found.first - 1, period.unit) }
        return found
    }

    /** A month by its name is the one in the calendar. Without a [year] it is the last time it began. */
    fun month(month: Int, year: Int? = null): QuestionPeriod {
        val inYear = year ?: if (dayOf(thisYear, month, 1) <= today) thisYear else thisYear - 1
        return QuestionPeriod(dayOf(inYear, month, 1), dayOf(inYear, month + 1, 1) - 1, ReportGranularity.MONTH)
    }

    fun year(year: Int) = QuestionPeriod(dayOf(year, 1, 1), dayOf(year + 1, 1, 1) - 1, ReportGranularity.YEAR)

    fun day(day: Long) = QuestionPeriod(day, day, ReportGranularity.DAY)

    /** So many days, weeks, months or years up to today, which is one of them. */
    fun last(count: Int, unit: ReportGranularity): QuestionPeriod {
        val first = when (unit) {
            ReportGranularity.DAY -> today - count + 1
            ReportGranularity.WEEK -> today - DAYS_IN_WEEK * count + 1
            ReportGranularity.MONTH -> monthsBefore(today, count) + 1
            ReportGranularity.YEAR -> monthsBefore(today, MONTHS_IN_YEAR * count) + 1
        }
        return QuestionPeriod(first, today)
    }

    /** The one before of the same kind, or as many days right before it. */
    fun before(period: QuestionPeriod): QuestionPeriod {
        val length = period.last - period.first + 1
        return when {
            period.isCalendarMonth() -> dateOf(period.first - 1).let { month(it.get(Calendar.MONTH) + 1, it.get(Calendar.YEAR)) }
            period.unit != null -> containing(period.first - 1, period.unit)
            else -> QuestionPeriod(period.first - length, period.first - 1)
        }
    }

    /** The one of the same kind that goes on now. */
    fun current(period: QuestionPeriod): QuestionPeriod? = when {
        period.unit == null -> null
        period.isCalendarMonth() -> dateOf(today).let { month(it.get(Calendar.MONTH) + 1, it.get(Calendar.YEAR)) }
        else -> containing(today, period.unit)
    }

    /** That day of the month that [day] is in. Null when the month has no such day. */
    fun sameMonth(day: Long, dayOfMonth: Int): Long? {
        val date = dateOf(day)
        val found = dayOf(date.get(Calendar.YEAR), date.get(Calendar.MONTH) + 1, dayOfMonth)
        return found.takeIf { dateOf(it).get(Calendar.MONTH) == date.get(Calendar.MONTH) }
    }

    /** The last Monday before today, for 0, and so on. */
    fun lastWeekday(weekday: Int): Long {
        // The first day of 1970 was a Thursday
        val back = Math.floorMod(Math.floorMod(today + 3, DAYS_IN_WEEK.toLong()).toInt() - weekday, DAYS_IN_WEEK)
        return today - if (back == 0) DAYS_IN_WEEK else back
    }

    /** The last time that day came round, or null when there is no such day. */
    fun lastTime(month: Int, dayOfMonth: Int): Long? = if (month !in 1..MONTHS_IN_YEAR) null else sameMonth(month(month).first, dayOfMonth)?.let { day ->
        if (day <= today) day else sameMonth(month(month, thisYear - 1).first, dayOfMonth)
    }

    fun yearBefore(period: QuestionPeriod): QuestionPeriod = QuestionPeriod(monthsBefore(period.first, MONTHS_IN_YEAR), monthsBefore(period.last, MONTHS_IN_YEAR), period.unit)

    private fun containing(day: Long, unit: ReportGranularity): QuestionPeriod {
        val range = periods.containing(LocalDays.start(day, zone), unit)
        return QuestionPeriod(LocalDays.number(range.start, zone), LocalDays.number(range.end, zone), unit)
    }

    private fun QuestionPeriod.isCalendarMonth(): Boolean =
        unit == ReportGranularity.MONTH && dateOf(first).get(Calendar.DAY_OF_MONTH) == 1 && dateOf(last + 1).get(Calendar.DAY_OF_MONTH) == 1

    /** The same day of an earlier month, or its last day when it is shorter. */
    private fun monthsBefore(day: Long, count: Int): Long =
        dateOf(day).apply { add(Calendar.MONTH, -count) }.timeInMillis.floorDiv(LocalDays.DAY_MILLIS)

    private companion object {
        const val DAYS_IN_WEEK = 7
        const val MONTHS_IN_YEAR = 12
        val utc: TimeZone = TimeZone.getTimeZone("UTC")

        fun dateOf(day: Long): Calendar = Calendar.getInstance(utc).apply { timeInMillis = day * LocalDays.DAY_MILLIS }

        /** [month] may also be 13, for the first one of the next year. */
        fun dayOf(year: Int, month: Int, day: Int): Long = Calendar.getInstance(utc).apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis.floorDiv(LocalDays.DAY_MILLIS)
    }
}
