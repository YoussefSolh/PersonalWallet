package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** All budgets, each with what was spent in the period it is in. */
@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val getBudgetStatus: GetBudgetStatusUseCase,
    choreSignal: ChoreSignal
) : ViewModel() {

    private val _uiState = MutableStateFlow(BudgetsUiState())
    val uiState: StateFlow<BudgetsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch { choreSignal.finished.drop(1).collect { refresh() } }
    }

    /** Reads everything again. The screen calls it each time it comes to the front. */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            getBudgetStatus(System.currentTimeMillis()).fold(
                onSuccess = { overview -> _uiState.update { it.copy(overview = overview, loadError = null) } },
                onFailure = { e ->
                    Log.w(TAG, "Loading budgets failed", e)
                    _uiState.update { it.copy(loadError = e.toUiText(R.string.budgets_load_failed)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "BudgetsViewModel"
    }
}

data class BudgetsUiState(
    /** Null until it has been read for the first time. */
    val overview: GetBudgetStatusUseCase.Budgets? = null,
    val loadError: UiText? = null
) {
    /**
     * The budgets by the period they are in, months before weeks. In each the one for all spending
     * comes first, then the most used-up.
     */
    val groups: List<BudgetGroup>
        get() = overview?.budgets.orEmpty()
            .groupBy { it.start to it.end }
            .map { (period, budgets) ->
                BudgetGroup(period.first, period.second, budgets.sortedByDescending { it.budget.isForAllSpending })
            }
            .sortedWith(compareByDescending<BudgetGroup> { it.end - it.start }.thenBy { it.start })
}

/** Budgets that share a period. [start] and [end] are its first and last millisecond. */
data class BudgetGroup(val start: Long, val end: Long, val budgets: List<BudgetStatus>)
