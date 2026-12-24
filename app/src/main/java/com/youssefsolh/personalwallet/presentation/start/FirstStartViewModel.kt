package com.youssefsolh.personalwallet.presentation.start

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.PhoneRegion
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.StartCurrency
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The first screen of an app without data. All it needs to know is a currency, and it has a suggestion for that. */
@HiltViewModel
class FirstStartViewModel @Inject constructor(
    private val setUp: SetUpUseCase,
    phoneRegion: PhoneRegion,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        FirstStartUiState(currencyCode = savedState[CURRENCY] ?: StartCurrency.codeFor(phoneRegion.countries()))
    )
    val uiState: StateFlow<FirstStartUiState> = _uiState.asStateFlow()

    fun chooseCurrency(code: String) {
        savedState[CURRENCY] = code
        _uiState.update { it.copy(currencyCode = code) }
    }

    /** Names are in the language of the screen, so [currency] and [walletName] come from there. */
    fun start(currency: CatalogCurrency, walletName: String) {
        if (_uiState.value.isStarting) return
        _uiState.update { it.copy(isStarting = true, error = null) }
        viewModelScope.launch {
            setUp(currency, walletName).fold(
                // Still busy: the screen is on its way out, and a tap that lands now must not start again
                onSuccess = { _uiState.update { it.copy(isReady = true) } },
                onFailure = { e ->
                    Log.w(TAG, "Setting up failed", e)
                    _uiState.update { it.copy(isStarting = false, error = e.toUiText(R.string.first_start_failed)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "FirstStartViewModel"
        const val CURRENCY = "currency"
    }
}

data class FirstStartUiState(
    val currencyCode: String,
    val isStarting: Boolean = false,
    /** There is a currency and a wallet, and the app can open Home. */
    val isReady: Boolean = false,
    val error: UiText? = null
)
