package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.RateJumpRule
import com.youssefsolh.personalwallet.domain.usecase.SetDefaultCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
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
    private val setDefaultCurrencyUseCase: SetDefaultCurrencyUseCase,
    private val updateExchangeRatesUseCase: UpdateExchangeRatesUseCase,
    private val deleteCurrency: DeleteCurrencyUseCase,
    private val userPreferences: UserPreferences,
    private val savedEntries: SavedEntries
) : ViewModel() {

    private val _uiState = MutableStateFlow(CurrencyUiState())
    val uiState: StateFlow<CurrencyUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    init {
        watchCurrencies()
        viewModelScope.launch {
            userPreferences.autoRates.collect { enabled -> _uiState.update { it.copy(autoRates = enabled) } }
        }
        viewModelScope.launch {
            userPreferences.ratesUpdatedAt.collect { time -> _uiState.update { it.copy(ratesUpdatedAt = time) } }
        }
        viewModelScope.launch {
            userPreferences.skippedRates.collect { rates -> _uiState.update { it.copy(skippedRates = rates) } }
        }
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

    /** Turning it on also updates right away, so that the switch visibly does something. */
    fun setAutoRates(enabled: Boolean) {
        viewModelScope.launch {
            resultOf { userPreferences.setAutoRates(enabled) }.onFailure { e ->
                Log.w(TAG, "Saving a setting failed", e)
                _uiState.update { it.copy(message = e.toUiText(R.string.reminders_save_failed)) }
            }
        }
        if (enabled) updateRates()
    }

    fun updateRates() {
        if (_uiState.value.isUpdatingRates) return
        _uiState.update { it.copy(isUpdatingRates = true) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val message = updateExchangeRatesUseCase(now).fold(
                onSuccess = { outcome ->
                    // The rates themselves are saved
                    resultOf { userPreferences.setRatesUpdatedAt(now, outcome.skipped) }
                        .onFailure { Log.w(TAG, "Saving when the rates were updated failed", it) }
                    when {
                        // They are listed on the screen as well, with a way to take them over
                        outcome.skipped.isNotEmpty() ->
                            uiText(R.string.rates_updated_except_skipped, outcome.skipped.joinToString(", ") { it.code })
                        outcome.unknown.isNotEmpty() ->
                            uiText(R.string.rates_updated_except, outcome.unknown.joinToString(", "))
                        outcome.updated == 0 -> uiText(R.string.rates_nothing_to_update)
                        else -> uiText(R.string.rates_updated)
                    }
                },
                onFailure = { e -> e.toUiText(R.string.rates_update_failed) }
            )
            _uiState.update { it.copy(isUpdatingRates = false, message = message) }
        }
    }

    /** The user has compared the two rates and wants the online one. */
    fun useSkippedRate(rate: SkippedRate) {
        viewModelScope.launch {
            val message = updateExchangeRatesUseCase.useSkipped(rate, System.currentTimeMillis()).fold(
                onSuccess = { uiText(R.string.rates_skipped_used, rate.code) },
                onFailure = { e -> e.toUiText(R.string.rates_update_failed) }
            )
            _uiState.update { it.copy(message = message) }
        }
    }

    fun delete(code: String) {
        viewModelScope.launch {
            deleteCurrency(code).fold(
                onSuccess = { deleted ->
                    savedEntries.announce(
                        uiText(R.string.deleted_notice, code),
                        Undo { deleteCurrency.undo(deleted).getOrDefault(false) }
                    )
                },
                onFailure = { e -> _uiState.update { it.copy(message = e.toUiText(R.string.currency_delete_failed)) } }
            )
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

    private companion object {
        const val TAG = "CurrencyViewModel"
    }
}

data class CurrencyUiState(
    val currencies: List<Currency> = emptyList(),
    /** Rates are updated from the internet every day. */
    val autoRates: Boolean = false,
    val ratesUpdatedAt: Long? = null,
    val isUpdatingRates: Boolean = false,
    /** What the last update did not save, as it was then. See [ratesToCheck]. */
    val skippedRates: List<SkippedRate> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val defaultCurrency: Currency? get() = currencies.firstOrNull { it.isDefault }

    /** The currencies whose online rate the user should look at, with that rate. */
    val ratesToCheck: List<Pair<Currency, SkippedRate>> get() = RateJumpRule.stillToCheck(skippedRates, currencies)
}

