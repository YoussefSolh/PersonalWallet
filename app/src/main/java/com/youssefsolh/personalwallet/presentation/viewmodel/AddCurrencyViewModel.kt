package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.CurrencySymbols
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.withShownSymbols
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.Locale
import javax.inject.Inject

/**
 * Adds a currency, one of the world's or one of the user's own, and changes how amounts in it are
 * written and what its rate is.
 */
@HiltViewModel
class AddCurrencyViewModel @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val addCurrency: AddCurrencyUseCase,
    private val getOnlineRate: GetOnlineRateUseCase,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddCurrencyUiState())
    val uiState: StateFlow<AddCurrencyUiState> = _uiState.asStateFlow()

    private var started = false

    /** The rate as it was put into the form, to tell whether the user changed it. */
    private var loadedRate = RateInput()

    /**
     * Loads the form for the currency [code]. Without one the user chooses a currency from the
     * list first, or starts at once with one of their own. Safe to call again.
     */
    fun start(code: String?, isOwn: Boolean = false) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = code != null) }
        savedState.keepForm {
            _uiState.value.takeUnless { it.isLoading || it.isChoosing || it.isSaved }?.let {
                mapOf(
                    "code" to it.code,
                    "own" to it.isOwn.toString(),
                    "name" to it.name,
                    "symbol" to it.symbol,
                    "decimals" to it.decimals.toString(),
                    // Only one the user entered; otherwise the stored rate counts, which may be newer
                    "rate" to it.rate.text.takeIf { text -> text != loadedRate.text },
                    "fetched" to it.rate.fetchedAt?.toString(),
                    "online" to it.isUpdatedOnline.toString()
                )
            }
        }

        viewModelScope.launch {
            resultOf { currencyRepository.getAllCurrencies().first() }.fold(
                onSuccess = { currencies ->
                    _uiState.update { it.copy(inApp = currencies, isLoading = false) }
                    val kept = savedState.keptForm()
                    // One of the user's own that was not saved yet cannot be looked up anywhere
                    val opened = code ?: kept?.get("code")?.takeIf { !kept["own"].toBoolean() || currencies.any { c -> c.code == it } }
                    when {
                        opened != null -> open(opened)
                        isOwn || kept != null -> startOwn()
                        else -> _uiState.update { it.copy(isChoosing = true) }
                    }
                    if (kept != null) restore(kept)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.currency_load_failed)) }
                }
            )
        }
    }

    private fun restore(form: Map<String, String?>) {
        _uiState.update {
            it.copy(
                isChoosing = false,
                code = form["code"].orEmpty(),
                isOwn = form["own"].toBoolean(),
                name = form["name"].orEmpty(),
                symbol = form["symbol"].orEmpty(),
                decimals = form["decimals"]?.toIntOrNull() ?: it.decimals,
                rate = form["rate"]?.let { text -> RateInput(text, fetchedAt = form["fetched"]?.toLongOrNull()) } ?: it.rate,
                isUpdatedOnline = form["online"].toBoolean()
            )
        }
    }

    /** One of the list was chosen. One that is in the app already is opened to be changed. */
    fun onCurrencyChosen(chosen: CatalogCurrency) = open(chosen.code)

    private fun open(code: String) {
        val stored = _uiState.value.inApp.find { it.code == code }
        val known = CurrencyCatalog.find(code)
        if (stored != null) {
            loadedRate = RateInput(
                text = stored.exchangeRateToDefault.takeIf { stored.hasRate && !stored.isDefault }
                    ?.stripTrailingZeros()?.toPlainString().orEmpty(),
                fetchedAt = stored.onlineSince
            )
            _uiState.update {
                it.copy(
                    isChoosing = false,
                    isEditMode = true,
                    isDefault = stored.isDefault,
                    isOwn = known == null,
                    code = code,
                    name = known?.name ?: stored.name,
                    symbol = stored.symbol,
                    decimals = stored.decimals,
                    rate = loadedRate,
                    isUpdatedOnline = !stored.isManualRate
                )
            }
        } else if (known != null) {
            loadedRate = RateInput()
            _uiState.update {
                AddCurrencyUiState(inApp = it.inApp, isLoading = false).copy(
                    code = known.code, name = known.name, symbol = known.symbol, decimals = known.decimals
                )
            }
        } else {
            _uiState.update { it.copy(loadError = DomainException(DomainError.CURRENCY_NOT_FOUND).toUiText()) }
        }
    }

    /** The form for a currency that is not in the list: points, an old currency, or gold. */
    fun startOwn() {
        loadedRate = RateInput()
        _uiState.update { AddCurrencyUiState(inApp = it.inApp, isLoading = false, isOwn = true) }
    }

    /** Back from the form to the list it was opened from. */
    fun chooseAgain() = _uiState.update {
        AddCurrencyUiState(inApp = it.inApp, isLoading = false, isChoosing = true)
    }

    fun onCodeChanged(text: String) = _uiState.update {
        val code = text.trim().take(CODE_LENGTH).uppercase(Locale.ROOT)
        // Whoever types the code of a known currency need not look up the rest
        val known = CurrencyCatalog.find(code).takeIf { _ -> it.name.isBlank() && it.symbol.isBlank() }
        it.copy(
            code = code,
            codeError = null,
            name = known?.name ?: it.name,
            symbol = known?.symbol ?: it.symbol,
            decimals = known?.decimals ?: it.decimals
        )
    }

    fun onNameChanged(name: String) = _uiState.update {
        it.copy(name = name.cutTo(Limits.NAME_LENGTH), nameError = lengthError(name, Limits.NAME_LENGTH))
    }

    fun onSymbolChanged(symbol: String) = _uiState.update {
        it.copy(symbol = symbol.cutTo(Limits.SYMBOL_LENGTH), symbolError = lengthError(symbol, Limits.SYMBOL_LENGTH))
    }

    fun onDecimalsChanged(decimals: Int) = _uiState.update { it.copy(decimals = decimals) }

    /** Typing a rate makes it the user's own, which the next update must not replace. */
    fun onRateChanged(text: String) = _uiState.update { it.copy(rate = it.rate.typed(text), isUpdatedOnline = false) }

    fun fetchRate() {
        val state = _uiState.value
        if (state.rate.isFetching) return
        viewModelScope.launch {
            getOnlineRate.fetchInto(state.code) { change ->
                _uiState.update {
                    // Another currency was chosen while the answer was on its way
                    if (it.code != state.code) return@update it
                    val rate = change(it.rate)
                    it.copy(rate = rate, isUpdatedOnline = it.isUpdatedOnline || rate.fetchedAt != it.rate.fetchedAt)
                }
            }
        }
    }

    fun onUpdatedOnlineChanged(online: Boolean) = _uiState.update { it.copy(isUpdatedOnline = online) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Checks the form and saves it. Problems are reported next to the field they belong to. */
    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.isSaved) return

        val checked = state.copy(
            codeError = if (CODE_PATTERN.matches(state.code)) null else uiText(R.string.error_currency_code),
            nameError = if (state.name.isBlank()) uiText(R.string.error_currency_name_required) else null,
            symbolError = if (state.symbol.isBlank()) uiText(R.string.error_currency_symbol_required) else null,
            rate = if (state.needsRate && state.rate.text.isBlank()) {
                state.rate.copy(error = uiText(R.string.error_rate_required))
            } else {
                state.rate.checked()
            }
        )
        if (checked.hasErrors) {
            _uiState.value = checked
            return
        }

        _uiState.value = checked.copy(isSaving = true)
        viewModelScope.launch {
            resultOf { write(checked) }.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isSaved = true) } },
                onFailure = { e ->
                    val isTaken = (e as? DomainException)?.error == DomainError.CURRENCY_ALREADY_EXISTS
                    _uiState.update {
                        if (isTaken && it.isOwn) {
                            it.copy(isSaving = false, codeError = e.toUiText())
                        } else {
                            it.copy(isSaving = false, message = e.toUiText(R.string.currency_save_failed))
                        }
                    }
                }
            )
        }
    }

    private suspend fun write(state: AddCurrencyUiState) {
        val now = System.currentTimeMillis()
        val name = state.name.trim().cutTo(Limits.NAME_LENGTH)
        val symbol = state.symbol.trim().cutTo(Limits.SYMBOL_LENGTH)
        if (!state.isEditMode) {
            val new = NewCurrency(CatalogCurrency(state.code, name, symbol, state.decimals), state.rate)
            addCurrency(new.toCurrency(now)).getOrThrow()
            return
        }
        // Read again: the daily update may have brought a newer rate since the form was opened
        val currency = currencyRepository.getCurrencyByCode(state.code)
            ?: throw DomainException(DomainError.CURRENCY_NOT_FOUND)
        val isNewRate = state.rate.text != loadedRate.text || state.rate.fetchedAt != loadedRate.fetchedAt
        val rate = state.rate.value.takeIf { isNewRate && !currency.isDefault }
        currencyRepository.updateCurrency(
            currency.copy(
                name = if (state.isOwn) name else currency.name,
                symbol = symbol,
                decimals = state.decimals,
                exchangeRateToDefault = rate ?: currency.exchangeRateToDefault,
                isManualRate = if (currency.isDefault) currency.isManualRate else !state.isUpdatedOnline,
                updatedAt = now,
                lastRateUpdate = if (rate == null) currency.lastRateUpdate else state.rate.fetchedAt
            )
        )
    }

    private companion object {
        const val CODE_LENGTH = 3
        val CODE_PATTERN = Regex("[A-Z]{3}")
    }
}

data class AddCurrencyUiState(
    /** The currencies of the app. */
    val inApp: List<Currency> = emptyList(),
    /** The list of all currencies is shown, to choose one from. */
    val isChoosing: Boolean = false,
    val isEditMode: Boolean = false,
    /** True when editing the default currency, whose rate is always 1. */
    val isDefault: Boolean = false,
    /** Not one of the world's currencies. Those have a name in every language, which need not be typed. */
    val isOwn: Boolean = false,
    val code: String = "",
    val name: String = "",
    val symbol: String = "",
    val decimals: Int = CurrencyDecimals.DEFAULT,
    val rate: RateInput = RateInput(),
    /** The rate is replaced whenever rates are updated from the internet; false when it is the user's own. */
    val isUpdatedOnline: Boolean = true,
    val codeError: UiText? = null,
    val nameError: UiText? = null,
    val symbolError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The currency to edit could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val hasErrors: Boolean
        get() = codeError != null || nameError != null || symbolError != null || rate.error != null

    /** Null while there is no currency at all: then this one becomes the default and needs no rate. */
    val defaultCode: String? get() = inApp.firstOrNull { it.isDefault }?.code

    /** A rate can be left out at first, but not be taken away again: budgets may be counted with it. */
    val needsRate: Boolean get() = !isDefault && inApp.any { it.code == code && it.hasRate }

    private val others: List<Currency> get() = inApp.filterNot { it.code == code }

    /** The codes of the other currencies that have the same symbol. */
    val sharingSymbol: List<String>
        get() = if (symbol.isBlank()) emptyList() else others.filter { CurrencySymbols.looksLike(it.symbol, symbol) }.map { it.code }

    /** The currency the way the form describes it, among the others in the app. */
    val preview: Currency
        get() = (others + Currency(code = code, name = name, symbol = symbol, decimals = decimals)).withShownSymbols().last()
}
