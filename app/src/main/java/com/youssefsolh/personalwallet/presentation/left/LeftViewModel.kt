package com.youssefsolh.personalwallet.presentation.left

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.left.ObserveLeftUseCase
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.left.PayDaySettings
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What is left until pay day, for the card on Home and for the page that explains it. */
@HiltViewModel
class LeftViewModel @Inject constructor(
    observeLeft: ObserveLeftUseCase,
    private val settings: PayDaySettings,
    @Background background: CoroutineDispatcher
) : ViewModel() {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private val tries = MutableStateFlow(0)
    private val message = MutableStateFlow<UiText?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val loaded = tries.flatMapLatest {
        observeLeft { now() }
            .map { LeftUiState(overview = it) }
            .catch { e ->
                Log.w(TAG, "Working out what is left failed", e)
                emit(LeftUiState(loadError = e.toUiText(R.string.left_load_failed)))
            }
    }.flowOn(background)

    /** Follows every change while somebody looks at it. When they come back later, it is read again. */
    val uiState: StateFlow<LeftUiState> = combine(loaded, message) { state, message -> state.copy(message = message) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), LeftUiState())

    fun retry() = tries.update { it + 1 }

    fun choosePayDay(payDay: PayDay) = save { settings.setPayDay(payDay) }

    fun showOnHome(isOnHome: Boolean) = save { settings.setOnHome(isOnHome) }

    fun clearMessage() {
        message.value = null
    }

    private fun save(change: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { change() }.onFailure { e ->
                Log.w(TAG, "Saving the pay day failed", e)
                message.value = uiText(R.string.reminders_save_failed)
            }
        }
    }

    private companion object {
        const val TAG = "LeftViewModel"
        const val STOP_AFTER_MS = 5_000L
    }
}

data class LeftUiState(
    /** Null until it has been worked out, and when that failed. */
    val overview: LeftOverview? = null,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val isLoading: Boolean get() = overview == null && loadError == null
}
