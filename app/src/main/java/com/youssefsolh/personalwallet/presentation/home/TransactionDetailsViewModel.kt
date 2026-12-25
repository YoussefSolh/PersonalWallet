package com.youssefsolh.personalwallet.presentation.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One transaction for the page beside a list. It follows every change of it. */
@HiltViewModel
class TransactionDetailsViewModel @Inject constructor(
    private val listTransactions: ListTransactionsUseCase,
    @Background private val background: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(TransactionDetailsState())
    val uiState: StateFlow<TransactionDetailsState> = _uiState.asStateFlow()

    private var id: String? = null
    private var reading: Job? = null

    /** The page calls it each time it is built. */
    fun start(id: String) {
        if (this.id == id) return
        this.id = id
        read(id)
    }

    fun retry() {
        _uiState.value = TransactionDetailsState()
        id?.let(::read)
    }

    private fun read(id: String) {
        reading?.cancel()
        reading = viewModelScope.launch {
            flow { emitAll(listTransactions.single(id)) }
                .flowOn(background)
                .catch { e ->
                    Log.w("TransactionDetails", "Loading a transaction failed", e)
                    _uiState.value = TransactionDetailsState(error = e.toUiText(R.string.transaction_load_failed))
                }
                .collect { row -> _uiState.value = TransactionDetailsState(row = row, isGone = row == null) }
        }
    }
}

data class TransactionDetailsState(
    /** Null until it has been read. */
    val row: ListedTransaction? = null,
    /** It was deleted, so there is nothing left to show. */
    val isGone: Boolean = false,
    val error: UiText? = null
)
