package com.youssefsolh.personalwallet.presentation.forecast

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.HasCirclesUseCase
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.repository.ForecastSettings
import com.youssefsolh.personalwallet.domain.usecase.ObserveForecastUseCase
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The next twelve months. Follows every change while somebody looks at it. */
@HiltViewModel
class ForecastViewModel @Inject constructor(
    observeForecast: ObserveForecastUseCase,
    private val settings: ForecastSettings,
    hasCircles: HasCirclesUseCase,
    @Background background: CoroutineDispatcher
) : ViewModel() {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private val tries = MutableStateFlow(0)
    private val message = MutableStateFlow<UiText?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val loaded = tries.flatMapLatest {
        combine(observeForecast { now() }, hasCircles()) { forecast, hasCircles -> ForecastUiState(forecast, hasCircles) }
            .catch { e ->
                Log.w(TAG, "Working out the forecast failed", e)
                emit(ForecastUiState(loadError = e.toUiText(R.string.forecast_load_failed)))
            }
    }.flowOn(background)

    val uiState: StateFlow<ForecastUiState> = combine(loaded, message) { state, message -> state.copy(message = message) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), ForecastUiState())

    fun retry() = tries.update { it + 1 }

    fun countEstimate(isCounted: Boolean) {
        viewModelScope.launch {
            resultOf { settings.setEstimateCounted(isCounted) }.onFailure { e ->
                Log.w(TAG, "Saving a setting failed", e)
                message.value = uiText(R.string.reminders_save_failed)
            }
        }
    }

    fun clearMessage() {
        message.value = null
    }

    private companion object {
        const val TAG = "ForecastViewModel"
        const val STOP_AFTER_MS = 5_000L
    }
}

data class ForecastUiState(
    /** Null until it has been worked out, and when that failed. */
    val forecast: Forecast? = null,
    /** Payments of savings groups are among what counts. */
    val hasCircles: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
)
