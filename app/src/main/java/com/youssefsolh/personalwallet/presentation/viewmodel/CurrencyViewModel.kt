package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.SetDefaultCurrencyUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The list of currencies: choosing the default one and deleting the user's own. */
@HiltViewModel
class CurrencyViewModel @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val setDefaultCurrencyUseCase: SetDefaultCurrencyUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(CurrencyUiState())
    val uiState: StateFlow<CurrencyUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    init {
        watchCurrencies()
    }

    /** Starts over after the currencies could not be loaded. */
    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        watchCurrencies()
    }

    private fun watchCurrencies() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            try {
                currencyRepository.getAllCurrencies().collect { currencies ->
                    _uiState.update {
                        it.copy(
                            // The default first: every rate on the screen is relative to it
                            currencies = currencies.sortedByDescending { currency -> currency.isDefault },
                            isLoading = false,
                            loadError = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.currencies_load_failed)) }
            }
        }
    }

    fun delete(code: String) {
        viewModelScope.launch {
            val message = currencyRepository.deleteCurrency(code).fold(
                onSuccess = { uiText(R.string.currency_deleted, code) },
                onFailure = { e -> e.toUiText(R.string.currency_delete_failed) }
            )
            _uiState.update { it.copy(message = message) }
        }
    }

    fun setDefault(code: String) {
        viewModelScope.launch {
            val message = setDefaultCurrencyUseCase(code).fold(
                onSuccess = { uiText(R.string.currency_default_changed, code) },
                onFailure = { e -> e.toUiText(R.string.currency_default_failed) }
            )
            _uiState.update { it.copy(message = message) }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}

data class CurrencyUiState(
    val currencies: List<Currency> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val defaultCurrency: Currency? get() = currencies.firstOrNull { it.isDefault }
}
