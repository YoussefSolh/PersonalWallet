package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import kotlinx.coroutines.flow.Flow

/** Remembers when the app last did its daily work. It belongs to the phone and its clock, not to the data. */
interface DailyWorkStore {
    val times: Flow<DailyWorkTimes>

    suspend fun save(times: DailyWorkTimes)
}
