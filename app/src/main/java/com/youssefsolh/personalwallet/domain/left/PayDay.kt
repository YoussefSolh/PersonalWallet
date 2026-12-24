package com.youssefsolh.personalwallet.domain.left

import kotlinx.coroutines.flow.Flow

/** What the user has said about when they are paid. */
sealed interface PayDay {
    /** On the day their month starts on, see PeriodSettings. It follows when they choose another one there. */
    data object MonthStart : PayDay

    /** On the same day of every month, from 1 to 31. A month with fewer days has it on its last one. */
    data class DayOfMonth(val day: Int) : PayDay

    /** Every one or two [weeks], counted from the day with the number [countedFrom], see LocalDays. */
    data class EveryWeeks(val weeks: Int, val countedFrom: Long) : PayDay

    /** Whenever this recurring income comes. */
    data class Income(val ruleId: String) : PayDay

    /** Whenever any recurring income comes, for someone who is paid twice a month for example. */
    data object NextIncome : PayDay
}

/** What the user has chosen for "Left until pay day". */
interface PayDaySettings {
    /** Null until they have said it. */
    val payDay: Flow<PayDay?>

    /** Whether Home may show the number, or ask for the pay day. */
    val isOnHome: Flow<Boolean>

    suspend fun setPayDay(payDay: PayDay)

    suspend fun setOnHome(isOnHome: Boolean)
}
