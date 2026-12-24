package com.youssefsolh.personalwallet.presentation.goals

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.GoalsOverview
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The list of savings goals. */
@HiltViewModel
class GoalsViewModel @Inject constructor(private val observeGoals: ObserveGoalsUseCase) : ViewModel() {

    private val _uiState = MutableStateFlow(GoalsUiState())
    val uiState: StateFlow<GoalsUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    /** Reads everything again. The screen calls it each time it comes to the front, because the plans depend on the day. */
    fun refresh() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            observeGoals()
                .catch { e ->
                    Log.w(TAG, "Loading savings goals failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.goals_load_failed)) }
                }
                .collect { overview ->
                    _uiState.update { it.copy(overview = overview, isLoading = false, loadError = null) }
                }
        }
    }

    private companion object {
        const val TAG = "GoalsViewModel"
    }
}

data class GoalsUiState(
    val overview: GoalsOverview = GoalsOverview(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null
)
