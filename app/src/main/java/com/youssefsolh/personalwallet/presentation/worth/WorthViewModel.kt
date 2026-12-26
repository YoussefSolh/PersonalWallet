package com.youssefsolh.personalwallet.presentation.worth

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.worth.ObserveWorthUseCase
import com.youssefsolh.personalwallet.domain.worth.WorthOverview
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** Everything the user has and owes. Follows every change while somebody looks at it. */
@HiltViewModel
class WorthViewModel @Inject constructor(observeWorth: ObserveWorthUseCase, @Background background: CoroutineDispatcher) : ViewModel() {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private val tries = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<WorthUiState> = tries.flatMapLatest {
        observeWorth { now() }
            .map { WorthUiState(overview = it) }
            .catch { e ->
                Log.w("WorthViewModel", "Adding up everything failed", e)
                emit(WorthUiState(loadError = e.toUiText(R.string.worth_load_failed)))
            }
    }.flowOn(background).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), WorthUiState())

    fun retry() = tries.update { it + 1 }
}

data class WorthUiState(
    /** Null until it has been worked out, and when that failed. */
    val overview: WorthOverview? = null,
    val loadError: UiText? = null
)
