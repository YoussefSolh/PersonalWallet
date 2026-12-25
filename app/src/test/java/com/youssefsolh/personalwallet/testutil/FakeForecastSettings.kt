package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.repository.ForecastSettings
import kotlinx.coroutines.flow.MutableStateFlow

class FakeForecastSettings(isCounted: Boolean = true) : ForecastSettings {
    override val isEstimateCounted = MutableStateFlow(isCounted)
    override suspend fun setEstimateCounted(isCounted: Boolean) { isEstimateCounted.value = isCounted }
}
