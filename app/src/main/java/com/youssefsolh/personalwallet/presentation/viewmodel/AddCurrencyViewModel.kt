package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.Locale
import javax.inject.Inject

/** The form for adding a currency, or changing the name, symbol and rate of one. */
@HiltViewModel
class AddCurrencyViewModel @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddCurrencyUiState())
    val uiState: StateFlow<AddCurrencyUiState> = _uiState.asStateFlow()

    private var started = false
    private var existing: Currency? = null

    /** The rate as it was put into the form, to tell whether the user changed it. */
    private var loadedRate = ""

    /** Loads the form for a new currency, or for [code] when editing. Safe to call again. */
    fun start(code: String?) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = code != null, isLoading = true) }
        savedState.keepForm {
            _uiState.value.takeUnless { it.isLoading || it.isSaved }?.let {
                mapOf(
                    "code" to it.code,
                    "name" to it.name,
                    "symbol" to it.symbol,
                    // Only one the user typed; otherwise the stored rate counts, which may be newer
                    "rate" to it.rate.takeIf { text -> text != loadedRate },
                    "online" to it.isOnlineRate.toString()
                )
            }
        }

        viewModelScope.launch {
            try {
                val default = currencyRepository.getDefaultCurrencySync()
                val currency = code?.let {
                    currencyRepository.getCurrencyByCode(it) ?: throw DomainException(DomainError.CURRENCY_NOT_FOUND)
                }
                existing = currency
                loadedRate = currency?.exchangeRateToDefault?.stripTrailingZeros()?.toPlainString().orEmpty()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        defaultCode = default?.code.orEmpty(),
                        code = currency?.code.orEmpty(),
                        name = currency?.name.orEmpty(),
                        symbol = currency?.symbol.orEmpty(),
                        rate = loadedRate,
                        isDefault = currency?.isDefault == true,
                        isOnlineRate = currency?.isManualRate == false
                    )
                }
                restoreForm()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.currency_load_failed)) }
            }
        }
    }

    private fun restoreForm() {
        val form = savedState.keptForm() ?: return
        _uiState.update {
            it.copy(
                code = form["code"].orEmpty(),
                name = form["name"].orEmpty(),
                symbol = form["symbol"].orEmpty(),
                rate = form["rate"] ?: it.rate,
                isOnlineRate = form["online"].toBoolean()
            )
        }
    }

    fun onCodeChanged(code: String) = _uiState.update {
        it.copy(code = code.trim().take(CODE_LENGTH).uppercase(Locale.ROOT), codeError = null)
    }

    fun onNameChanged(name: String) = _uiState.update {
        it.copy(name = name.cutTo(Limits.NAME_LENGTH), nameError = lengthError(name, Limits.NAME_LENGTH))
    }

    fun onSymbolChanged(symbol: String) = _uiState.update {
        it.copy(symbol = symbol.cutTo(Limits.SYMBOL_LENGTH), symbolError = lengthError(symbol, Limits.SYMBOL_LENGTH))
    }

    /** Typing a rate makes it the user's own, which the next update must not replace. */
    fun onRateChanged(rate: String) =
        _uiState.update { it.copy(rate = MoneyParser.shorten(rate), rateError = null, isOnlineRate = false) }

    fun onOnlineRateChanged(online: Boolean) = _uiState.update { it.copy(isOnlineRate = online) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Checks the form and saves it. Problems are reported next to the field they belong to. */
    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.isSaved) return

        // The default currency's rate is 1 by definition, so its field is not shown
        val parsedRate = if (state.isDefault) MoneyParser.Result.Ok(BigDecimal.ONE) else MoneyParser.parseRate(state.rate)
        val checked = state.copy(
            codeError = if (CODE_PATTERN.matches(state.code)) null else uiText(R.string.error_currency_code),
            nameError = if (state.name.isBlank()) uiText(R.string.error_currency_name_required) else null,
            symbolError = if (state.symbol.isBlank()) uiText(R.string.error_currency_symbol_required) else null,
            rateError = (parsedRate as? MoneyParser.Result.Error)?.let { rateError(it) }
        )
        if (checked.hasErrors || parsedRate !is MoneyParser.Result.Ok) {
            _uiState.value = checked
            return
        }

        _uiState.value = checked.copy(isSaving = true)
        viewModelScope.launch {
            try {
                write(state, parsedRate.value)
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DomainException) {
                // The code is taken, or, when editing, the currency was deleted
                _uiState.update {
                    if (it.isEditMode) it.copy(isSaving = false, message = e.toUiText()) else it.copy(isSaving = false, codeError = e.toUiText())
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.currency_save_failed)) }
            }
        }
    }

    private suspend fun write(state: AddCurrencyUiState, rate: BigDecimal) {
        val now = System.currentTimeMillis()
        val loaded = existing
        if (loaded != null) {
            // Read again: the daily update may have brought a newer rate since the form was opened
            val currency = currencyRepository.getCurrencyByCode(loaded.code)
                ?: throw DomainException(DomainError.CURRENCY_NOT_FOUND)
            val rateChanged = state.rate != loadedRate
            currencyRepository.updateCurrency(
                currency.copy(
                    name = state.name.trim().cutTo(Limits.NAME_LENGTH),
                    symbol = state.symbol.trim().cutTo(Limits.SYMBOL_LENGTH),
                    exchangeRateToDefault = if (rateChanged) rate else currency.exchangeRateToDefault,
                    isManualRate = if (currency.isDefault) currency.isManualRate else !state.isOnlineRate,
                    updatedAt = now,
                    lastRateUpdate = if (rateChanged) now else currency.lastRateUpdate
                )
            )
        } else {
            if (currencyRepository.getCurrencyByCode(state.code) != null) {
                throw DomainException(DomainError.CURRENCY_ALREADY_EXISTS)
            }
            currencyRepository.insertCurrency(
                Currency(
                    code = state.code,
                    name = state.name.trim().cutTo(Limits.NAME_LENGTH),
                    symbol = state.symbol.trim().cutTo(Limits.SYMBOL_LENGTH),
                    exchangeRateToDefault = rate,
                    isManualRate = !state.isOnlineRate,
                    createdAt = now,
                    updatedAt = now,
                    lastRateUpdate = now
                )
            )
        }
    }

    private fun rateError(error: MoneyParser.Result.Error): UiText = when (error.reason) {
        MoneyParser.Reason.REQUIRED -> uiText(R.string.error_rate_required)
        MoneyParser.Reason.NOT_POSITIVE -> uiText(R.string.error_rate_not_positive)
        MoneyParser.Reason.TOO_MANY_DECIMALS -> uiText(R.string.error_amount_decimals, Limits.STORED_DECIMALS)
        else -> error.toUiText()
    }

    private companion object {
        const val CODE_LENGTH = 3
        val CODE_PATTERN = Regex("[A-Z]{3}")
    }
}

data class AddCurrencyUiState(
    val isEditMode: Boolean = false,
    /** True when editing the default currency, whose rate is always 1. */
    val isDefault: Boolean = false,
    val defaultCode: String = "",
    val code: String = "",
    val name: String = "",
    val symbol: String = "",
    /** The rate as typed: how many units of this currency one unit of the default currency buys. */
    val rate: String = "",
    /** The rate is updated from the internet; false when it is the user's own. */
    val isOnlineRate: Boolean = false,
    val codeError: UiText? = null,
    val nameError: UiText? = null,
    val symbolError: UiText? = null,
    val rateError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The currency to edit could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val hasErrors: Boolean
        get() = codeError != null || nameError != null || symbolError != null || rateError != null

    /** The rate as a number, for showing both directions while it is typed. Null until it is valid. */
    val rateValue: BigDecimal? get() = (MoneyParser.parseRate(rate) as? MoneyParser.Result.Ok)?.value
}
