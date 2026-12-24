package com.youssefsolh.personalwallet.domain.repository

import kotlinx.coroutines.flow.Flow

/** What the user and their region say about periods. */
interface PeriodSettings {
    /** The day on which the user's month starts, from 1 to 31. */
    val monthStartDay: Flow<Int>

    /** Whether the user has chosen that day. As long as they have not, it is the 1st and says nothing about them. */
    val isMonthStartDayChosen: Flow<Boolean>

    suspend fun setMonthStartDay(day: Int)

    /**
     * One of the constants of [java.util.Calendar]. The region of the phone counts and not the
     * language of the app: somebody in London may read the app in Arabic.
     */
    fun firstDayOfWeek(): Int
}
