package com.youssefsolh.personalwallet.presentation.circles

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.viewmodel.unitOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The savings circles, for their list and for the Planning tab. */
@HiltViewModel
class CirclesViewModel @Inject constructor(
    private val circles: CircleRepository,
    private val currencyRepository: CurrencyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CirclesUiState())
    val uiState: StateFlow<CirclesUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    /** Reads them again. The screens call it each time they come to the front, when another day may have begun. */
    fun refresh() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            flow {
                emitAll(combine(circles.observeAll(), currencyRepository.getAllCurrencies()) { all, currencies ->
                    val byCode = currencies.associateBy { it.code }
                    all.map { CircleRow(it.book(), byCode.unitOf(it.circle.currency)) }
                })
            }.catch { e ->
                Log.w("CirclesViewModel", "Loading the circles failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.circles_load_failed)) }
            }.collect { rows ->
                val today = LocalDays.number(System.currentTimeMillis())
                val (ended, running) = rows.partition { it.book.isOver }
                _uiState.value = CirclesUiState(running, ended.reversed(), today, isLoading = false)
            }
        }
    }
}

data class CircleRow(val book: CircleBook, val unit: MoneyUnit)

data class CirclesUiState(
    /** Those with something still open. */
    val running: List<CircleRow> = emptyList(),
    /** The newest first. */
    val ended: List<CircleRow> = emptyList(),
    val today: Long = 0L,
    val isLoading: Boolean = true,
    val loadError: UiText? = null
)
