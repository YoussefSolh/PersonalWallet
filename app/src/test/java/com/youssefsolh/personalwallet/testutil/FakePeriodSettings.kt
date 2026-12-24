package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.repository.PeriodSettings
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Calendar

class FakePeriodSettings(
    startDay: Int = 1,
    private val firstDay: Int = Calendar.MONDAY,
    isChosen: Boolean = startDay != 1
) : PeriodSettings {
    override val monthStartDay = MutableStateFlow(startDay)
    override val isMonthStartDayChosen = MutableStateFlow(isChosen)
    override suspend fun setMonthStartDay(day: Int) {
        monthStartDay.value = day
        isMonthStartDayChosen.value = true
    }
    override fun firstDayOfWeek(): Int = firstDay
}
