package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency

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
         * that comes before the 31st of March. Then the count starts anew, with the number that is left.
         */
        fun goingOnWith(next: Long, frequency: RecurrenceFrequency, done: Int): RuleSchedule {
            val start = Recurrence.date(next, frequency, -done)
            return if (Recurrence.date(start, frequency, done) == next) {
                RuleSchedule(start, frequency, done)
            } else {
                RuleSchedule(next, frequency, doneBefore = done)
            }
        }
    }
}
