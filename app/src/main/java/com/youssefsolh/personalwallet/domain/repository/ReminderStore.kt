package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import kotlinx.coroutines.flow.Flow

/** The settings of the reminders, and what they have to know from one day to the next. */
interface ReminderStore {
    val settings: Flow<ReminderSettings>

    suspend fun update(change: (ReminderSettings) -> ReminderSettings)

    /** The number of the last day, see LocalDays, on which the app has done its daily work. Null before the first time. */
    suspend fun lastDailyRun(): Long?

    suspend fun setLastDailyRun(day: Long)

    /**
     * The last day whose reminders could be shown. It stays behind while the phone does not allow notifications. Null as
     * long as nobody has noted it: earlier versions had only [lastDailyRun].
     */
    suspend fun lastTold(): Long?

    suspend fun setLastTold(day: Long)

    /** What was told on that day, see Reminder.content. Empty for every other day than the last one. */
    suspend fun toldOn(day: Long): Set<String>

    /** The contents are sealed. When that does not work, nothing is kept. */
    suspend fun setToldOn(day: Long, contents: Set<String>)

    /** Removes what was told on any other day than [today]. */
    suspend fun forgetTold(today: Long)

    /** The same for the question in the evening. */
    suspend fun lastEvening(): Long?

    suspend fun setLastEvening(day: Long)
}
