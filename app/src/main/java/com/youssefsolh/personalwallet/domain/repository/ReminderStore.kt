package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import kotlinx.coroutines.flow.Flow

/** The settings of the reminders, and what they have to know from one day to the next. */
interface ReminderStore {
    val settings: Flow<ReminderSettings>

    suspend fun update(change: (ReminderSettings) -> ReminderSettings)

    /** The number of the last day, see LocalDays, on which the daily reminders were given. Null before the first time. */
    suspend fun lastDailyRun(): Long?

    suspend fun setLastDailyRun(day: Long)

    /** The same for the question in the evening. */
    suspend fun lastEvening(): Long?

    suspend fun setLastEvening(day: Long)
}
