package com.youssefsolh.personalwallet.domain.left

import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.ReportBuckets

/** The day on which money comes in again. */
data class NextPayDay(
    /** Its number, see [LocalDays]. Today or before when the pay is due and has not been added yet. */
    val day: Long,
    /** The recurring income that comes on this day, when the user has chosen one as their pay. */
    val income: RecurringTransaction? = null
)

/**
 * Finds the next pay day.
 *
 * It is the first one after today: on pay day itself the time until the next one begins. Only of a
 * recurring income does the app know whether it has come. As long as it has not, because it waits
 * for the user's answer, the time before it goes on: what is planned after pay day is not held
 * against money that is not there yet. When the date after that has come as well, it was forgotten
 * and no longer counts.
 */
object PayDays {

    /** How often people are paid. With a day or a year there is nothing to plan for. */
    private val PAY_FREQUENCIES =
        setOf(RecurrenceFrequency.WEEKLY, RecurrenceFrequency.EVERY_TWO_WEEKS, RecurrenceFrequency.MONTHLY)

    /** Whether somebody could call this recurring income their pay. */
    fun canBePay(income: RecurringTransaction): Boolean =
        !income.isPaused && !income.hasEnded && income.frequency in PAY_FREQUENCIES

    /**
     * Null when nobody knows it: the income that was chosen is paused, has ended or is gone.
     * [incomes] are the rules that bring money in.
     */
    fun next(payDay: PayDay, now: Long, periods: Periods, incomes: List<RecurringTransaction>): NextPayDay? {
        val today = LocalDays.number(now)
        return when (payDay) {
            PayDay.MonthStart -> NextPayDay(dayAfter(periods.month(now)))
            is PayDay.DayOfMonth -> NextPayDay(dayAfter(Periods(monthStartDay = payDay.day).month(now)))
            is PayDay.EveryWeeks -> {
                val length = DAYS_IN_WEEK * payDay.weeks
                NextPayDay(today + length - (today - payDay.countedFrom).mod(length))
            }
            is PayDay.Income -> nextOf(incomes.filter { it.id == payDay.ruleId }, today)
            PayDay.NextIncome -> nextOf(incomes.filter(::canBePay), today)
        }
    }

    private fun dayAfter(period: ReportBuckets.Range): Long = LocalDays.number(period.end) + 1

    private fun nextOf(incomes: List<RecurringTransaction>, today: Long): NextPayDay? {
        val due = incomes.flatMap { income ->
            income.openDates(until = LocalDays.start(today)).map { NextPayDay(LocalDays.number(it.value), income) }
        }
        return due.singleOrNull() ?: incomes.mapNotNull { firstAfter(it, today) }.minByOrNull { it.day }
    }

    private fun firstAfter(income: RecurringTransaction, day: Long): NextPayDay? {
        val index = Recurrence.firstIndexAfter(LocalDays.end(day), income.startDate, income.frequency, from = income.nextIndex)
        val coming = income.copy(nextIndex = index)
        return if (coming.isPaused || coming.hasEnded) null else NextPayDay(LocalDays.number(coming.nextDate), income)
    }

    private const val DAYS_IN_WEEK = 7L
}
