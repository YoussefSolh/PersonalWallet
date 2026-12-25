package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import kotlinx.coroutines.flow.MutableStateFlow

class FakeDailyWork(initial: DailyWorkTimes = DailyWorkTimes()) : DailyWorkStore {
    override val times = MutableStateFlow(initial)
    override suspend fun save(times: DailyWorkTimes) { this.times.value = times }
}
