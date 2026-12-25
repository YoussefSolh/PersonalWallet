package com.youssefsolh.personalwallet.presentation.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.usecase.BalanceMismatch
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The wallets whose balance is not what their history adds up to. The user says which number is right. */
@HiltViewModel
class BalanceCheckViewModel @Inject constructor(
    private val checkBalances: CheckBalancesUseCase,
    private val record: CheckRecord,
    @Background private val background: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(BalanceCheckUiState())
    val uiState: StateFlow<BalanceCheckUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { check() }
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        viewModelScope.launch { check() }
    }

    private suspend fun check() {
        withContext(background) { checkBalances() }.fold(
            onSuccess = { found ->
                _uiState.update { it.copy(wallets = found, isLoading = false, loadError = null) }
                // Solved here, or by a change elsewhere since the check: Home need not mention it any more
                if (found.isEmpty()) record.update { it.copy(hasWrongBalances = false) }
            },
            onFailure = { e ->
                Log.w(TAG, "Checking the balances failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.balance_check_failed)) }
            }
        )
    }

    /** The balance the app shows is right. */
    fun keepBalance(walletId: String) = correct(walletId) { checkBalances.keepBalance(walletId) }

    /** What the history adds up to is right. */
    fun useHistory(walletId: String) = correct(walletId) { checkBalances.useHistory(walletId) }

    private fun correct(walletId: String, choice: suspend () -> Result<Unit>) {
        // One at a time, so that a second tap can't take back the first
        if (_uiState.value.savingId != null) return
        _uiState.update { it.copy(savingId = walletId) }
        viewModelScope.launch {
            val message = withContext(background) { choice() }.fold(
                onSuccess = { uiText(R.string.balance_check_saved) },
                onFailure = { e ->
                    Log.w(TAG, "Correcting a balance failed", e)
                    e.toUiText(R.string.wallet_save_failed)
                }
            )
            check()
            _uiState.update { it.copy(savingId = null, message = message) }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val TAG = "BalanceCheckViewModel"
    }
}

data class BalanceCheckUiState(
    val wallets: List<BalanceMismatch> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    /** The wallet whose balance is being corrected right now. */
    val savingId: String? = null,
    val message: UiText? = null
)
