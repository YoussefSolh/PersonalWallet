package com.youssefsolh.personalwallet.domain.repository

import kotlinx.coroutines.flow.Flow

/** What the user has chosen for the forecast. */
interface ForecastSettings {
    /** Whether an estimate of everyday spending is counted. */
    val isEstimateCounted: Flow<Boolean>

    suspend fun setEstimateCounted(isCounted: Boolean)
}
