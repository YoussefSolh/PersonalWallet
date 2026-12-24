package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The transactions the app adds by itself, the one that is due next first. */
@HiltViewModel
class RecurringListViewModel @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val getAllWalletsUseCase: GetAllWalletsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecurringListUiState())
    val uiState: StateFlow<RecurringListUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    init {
        watch()
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        watch()
    }

    private fun watch() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            try {
                combine(
                    recurringRepository.getAll(),
                    categoryRepository.getAllCategoriesIncludingDeleted(),
                    getAllWalletsUseCase()
                ) { rules, categories, wallets ->
                    val categoriesById = categories.associateBy { it.id }
                    val walletsById = wallets.associateBy { it.id }
                    rules.sortedWith(compareBy({ it.isPaused }, { it.nextDate })).map { rule ->
                        RecurringRow(
                            rule = rule,
                            category = categoriesById[rule.categoryId],
                            fromWallet = rule.fromWalletId?.let { walletsById[it] },
                            toWallet = rule.toWalletId?.let { walletsById[it] }
                        )
                    }
                }.collect { rows -> _uiState.update { it.copy(rows = rows, isLoading = false, loadError = null) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading recurring transactions failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.recurring_load_failed)) }
            }
        }
    }

    private companion object {
        const val TAG = "RecurringListViewModel"
    }
}

data class RecurringRow(
    val rule: RecurringTransaction,
    val category: Category?,
    /** The wallets are null when the rule has none, or when it was deleted. */
    val fromWallet: Wallet?,
    val toWallet: Wallet?
)

data class RecurringListUiState(
    val rows: List<RecurringRow> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null
)
