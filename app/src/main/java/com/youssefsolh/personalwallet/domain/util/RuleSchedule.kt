package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction

/** The dates of a recurring transaction: where they are counted from, and how many are over. */
data class RuleSchedule(
    val start: Long,
    val frequency: RecurrenceFrequency,
    /** How many dates since [start] have been dealt with. */
    val done: Int = 0,
    /** How many there were before [start]. */
    val doneBefore: Int = 0
) {
    val next: Long get() = Recurrence.date(start, frequency, done)

    /** The last date when there are [times] in all. A rule that ends with it runs just so often, also at the ends of months. */
    fun lastOf(times: Int): Long = Recurrence.date(start, frequency, times - doneBefore - 1)

    companion object {
        /** More than anybody needs, and so few that a backup can hold the last date, see [requireWithinLimits]. */
        fun mostTimes(frequency: RecurrenceFrequency): Int = if (frequency == RecurrenceFrequency.YEARLY) 100 else 1_000

        /**
         * Goes on with [next] as its next date, after [done] others. They are counted back from it, so
         * that it is still the fourth of twelve. That is not always possible: there is no day in February
         * that comes before the 31st of March, and two hundred years ago is before every date that can be stored.
         * Then the count starts anew, with the number that is left.
         */
        fun goingOnWith(next: Long, frequency: RecurrenceFrequency, done: Int): RuleSchedule {
            val start = Recurrence.date(next, frequency, -done)
            return if (start.isStorableDate() && Recurrence.date(start, frequency, done) == next) {
                RuleSchedule(start, frequency, done)
            } else {
                RuleSchedule(next, frequency, doneBefore = done)
            }
        }
    }
}

/**
 * With a first date that can be stored. Up to 0.7.0 a daily rule with two hundred dates behind it that became a yearly one was
 * counted from two hundred years ago. It goes on with the same next date and as many to come, only the count starts anew.
 * Anything else that is wrong with a rule is left as it is.
 */
fun RecurringTransaction.withStorableStart(): RecurringTransaction =
    if (startDate.isStorableDate() || nextIndex != nextIndex.toNearestCounter() || !nextDate.isStorableDate()) this else countedFromNext()

/** Its next date becomes its first one. Of a purchase in instalments only what is still to come is left. */
internal fun RecurringTransaction.countedFromNext(): RecurringTransaction = copy(
    startDate = nextDate,
    nextIndex = 0,
    // A number of an absurd size is nothing to calculate with
    instalmentTotal = instalmentTotal?.takeIf { it.isStorable() && amount.isStorable() }?.minus(amount * nextIndex.toBigDecimal())
).withSoundInstalments()
