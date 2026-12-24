package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.left.PayDaySettings
import kotlinx.coroutines.flow.MutableStateFlow

class FakePayDaySettings(payDay: PayDay? = null, isOnHome: Boolean = true) : PayDaySettings {
    override val payDay = MutableStateFlow(payDay)
    override val isOnHome = MutableStateFlow(isOnHome)
    override suspend fun setPayDay(payDay: PayDay) { this.payDay.value = payDay }
    override suspend fun setOnHome(isOnHome: Boolean) { this.isOnHome.value = isOnHome }
}
