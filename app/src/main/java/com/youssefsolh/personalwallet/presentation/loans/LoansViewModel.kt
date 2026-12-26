package com.youssefsolh.personalwallet.presentation.loans

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.loans.LoanOverview
import com.youssefsolh.personalwallet.domain.loans.ObserveLoansUseCase
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** All loans, for their page and for their part of the Planning tab. */
@HiltViewModel
class LoansViewModel @Inject constructor(private val observeLoans: ObserveLoansUseCase) : ViewModel() {

    private val _uiState = MutableStateFlow(LoansUiState())
    val uiState: StateFlow<LoansUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var job: Job? = null

    /** Follows the loans. The screen calls it each time it comes to the front, when another day may have begun. */
    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            observeLoans()
                .catch { e ->
                    Log.w("LoansViewModel", "Loading loans failed", e)
                    _uiState.value = LoansUiState(isLoading = false, loadError = e.toUiText(R.string.loans_load_failed))
                }
                .collect { _uiState.value = LoansUiState(it, today = LocalDays.number(now()), isLoading = false) }
        }
    }
}

data class LoansUiState(
    val loans: List<LoanOverview> = emptyList(),
    val today: Long = 0,
    val isLoading: Boolean = true,
    val loadError: UiText? = null
) {
    val open: List<LoanOverview> get() = loans.filterNot { it.standing.isPaidOff }
    val paidOff: List<LoanOverview> get() = loans.filter { it.standing.isPaidOff }
}

/** Tells for the page of a bill or of a recurring transaction whether it is about a loan, which has pages of its own. */
@HiltViewModel
class LoanOfRuleViewModel @Inject constructor(private val loans: LoanRepository) : ViewModel() {
    private val _loan = MutableStateFlow<LoanOfRule?>(null)

    /** Null until it is known. */
    val loan: StateFlow<LoanOfRule?> = _loan.asStateFlow()

    fun find(ruleId: String) {
        if (_loan.value != null) return
        viewModelScope.launch { _loan.value = LoanOfRule(resultOf { loans.findByRule(ruleId)?.loan?.id }.getOrNull()) }
    }
}

/** [loanId] is null for an ordinary recurring transaction. */
data class LoanOfRule(val loanId: String?)
