package com.youssefsolh.personalwallet.presentation.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** The transactions of all wallets in one list, which can be searched and filtered. */
@HiltViewModel
class TransactionsViewModel @Inject constructor(
    private val search: TransactionSearch,
    private val savedState: SavedStateHandle
) : ViewModel() {

    val uiState: StateFlow<TransactionSearchState> = search.state

    val actions = SearchActions(
        onTextChanged = search::onTextChanged,
        onFiltersChanged = search::onFiltersChanged,
        onClear = search::clear,
        onLoadMore = search::loadMore,
        onRetry = search::retry
    )

    private var started = false

    /** Shows the list, at first narrowed to [initial]. The screen calls it each time it is built. */
    fun start(initial: ListFilters) {
        if (started) return
        started = true
        search.start(viewModelScope, savedState, initial = initial)
    }

    fun onShown() {
        if (started) search.onShown()
    }
}
