package com.youssefsolh.personalwallet.presentation.shortfall

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.HasCirclesUseCase
import com.youssefsolh.personalwallet.domain.shortfall.ObserveShortfallsUseCase
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallOutlook
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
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
import javax.inject.Inject

/** Where money runs short. Follows every change while somebody looks at it. */
@HiltViewModel
class ShortfallsViewModel @Inject constructor(
    observeShortfalls: ObserveShortfallsUseCase,
    hasCircles: HasCirclesUseCase,
    @Background background: CoroutineDispatcher
) : ViewModel() {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private val tries = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ShortfallsUiState> = tries.flatMapLatest {
        combine(observeShortfalls.outlook { now() }, hasCircles()) { outlook, hasCircles ->
            ShortfallsUiState(outlook = outlook, today = LocalDays.number(now()), hasCircles = hasCircles)
        }
            .catch { e ->
                Log.w("ShortfallsViewModel", "Looking for shortfalls failed", e)
                emit(ShortfallsUiState(loadError = e.toUiText(R.string.short_load_failed)))
            }
    }.flowOn(background).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), ShortfallsUiState())

    fun retry() = tries.update { it + 1 }

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}

data class ShortfallsUiState(
    /** Null until it has been worked out, and when that failed. */
    val outlook: ShortfallOutlook? = null,
    /** The number of the day, see LocalDays. */
    val today: Long = 0L,
    /** Payments of savings groups are among what counts. */
    val hasCircles: Boolean = false,
    val loadError: UiText? = null
)
