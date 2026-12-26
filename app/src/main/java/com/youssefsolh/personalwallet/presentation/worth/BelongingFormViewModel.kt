package com.youssefsolh.personalwallet.presentation.worth

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.worth.BelongingUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.lengthError
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The form for something the user owns: a new one with its value today, or what an old one is called. */
@HiltViewModel
class BelongingFormViewModel @Inject constructor(
    private val belongings: BelongingUseCase,
    private val belongingRepository: BelongingRepository,
    private val currencyRepository: CurrencyRepository,
    private val currencyChooser: CurrencyChooser,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(BelongingFormUiState())
    val uiState: StateFlow<BelongingFormUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isLoading || it.isSaved }?.let {
            mapOf("name" to it.name, "kind" to it.kind.name, "value" to it.value, "quantity" to it.quantity, "unit" to it.unitName, "note" to it.note) +
                it.currency.kept()
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var started = false
    private var stored: Belonging? = null

    /** Loads the form for a new thing, called [name] at first, or for [belongingId] when editing. Safe to call again. */
    fun start(belongingId: String?, name: String? = null, currencyCode: String? = null) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = belongingId != null, isLoading = true) }
        viewModelScope.launch {
            resultOf {
                val currency = CurrencyChoice().with(currencyRepository.getAllCurrencies().first())
                val thing = belongingId?.let { belongingRepository.getById(it)?.belonging ?: throw DomainException(DomainError.UNDO_NOT_POSSIBLE) }
                stored = thing
                val empty = BelongingFormUiState(isEditMode = thing != null, currency = currency)
                if (thing == null) {
                    val known = currencyCode?.takeIf { code -> currency.currencies.any { it.code == code } }
                    empty.copy(name = name.orEmpty(), currency = known?.let(currency::added) ?: currency)
                } else {
                    empty.copy(
                        name = thing.name, kind = thing.kind, note = thing.note, unitName = thing.unit.orEmpty(),
                        quantity = thing.quantity?.stripTrailingZeros()?.toPlainString().orEmpty(), currency = currency.added(thing.currency)
                    )
                }
            }.fold(
                onSuccess = { filled ->
                    form.filledIn { _uiState.value = filled }
                    form.kept()?.let { kept ->
                        _uiState.update { state ->
                            state.copy(
                                name = kept["name"].orEmpty(), kind = kept["kind"]?.let { BelongingKind.valueOf(it) } ?: state.kind,
                                value = kept["value"].orEmpty(), quantity = kept["quantity"].orEmpty(), unitName = kept["unit"].orEmpty(),
                                note = kept["note"].orEmpty(), currency = state.currency.restored(kept)
                            )
                        }
                    }
                },
                onFailure = { e ->
                    Log.w(TAG, "Loading a thing failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = uiText(R.string.worth_load_failed)) }
                }
            )
        }
    }

    fun onNameChanged(text: String) =
        _uiState.update { it.copy(name = text.cutTo(Limits.NAME_LENGTH), nameError = lengthError(text, Limits.NAME_LENGTH)) }
    fun onKindChanged(kind: BelongingKind) = _uiState.update { it.copy(kind = kind) }
    fun onValueChanged(text: String) = _uiState.update { it.copy(value = MoneyParser.shorten(text), valueError = null) }
    fun onQuantityChanged(text: String) = _uiState.update { it.copy(quantity = MoneyParser.shorten(text), quantityError = null) }
    fun onUnitChanged(text: String) = _uiState.update { it.copy(unitName = text.cutTo(Limits.SYMBOL_LENGTH)) }
    fun onNoteChanged(text: String) = _uiState.update { it.copy(note = text.cutTo(Limits.DESCRIPTION_LENGTH)) }
    fun onCurrencyChosen(chosen: CatalogCurrency) = changeCurrency { it.chosen(chosen) }
    fun onCurrencyAdded(code: String) {
        viewModelScope.launch {
            val currencies = currencyRepository.getAllCurrencies().first()
            changeCurrency { it.copy(currencies = currencies).added(code) }
        }
    }
    fun onExchangeRateChanged(text: String) = changeCurrency { it.rateTyped(text) }
    fun fetchExchangeRate() {
        viewModelScope.launch { currencyChooser.fetchRate(_uiState.value.currency, ::changeCurrency) }
    }
    private fun changeCurrency(change: (CurrencyChoice) -> CurrencyChoice) = _uiState.update { it.copy(currency = change(it.currency)) }
    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        if (state.isLoading || state.isSaving || state.isSaved) return
        val decimals = state.currency.decimals
        val value = if (state.isEditMode) null else MoneyParser.parsePlain(state.value, decimals)
        val quantity = if (state.quantity.isBlank()) null else MoneyParser.parseRate(state.quantity)
        val checked = state.copy(
            nameError = if (state.name.isBlank()) uiText(R.string.error_worth_name) else null,
            valueError = (value as? MoneyParser.Result.Error)?.toUiText(decimals),
            quantityError = (quantity as? MoneyParser.Result.Error)?.toUiText(decimals = 4),
            currency = state.currency.checked()
        )
        if (checked.hasErrors) {
            _uiState.value = checked
            return
        }
        _uiState.value = checked.copy(isSaving = true)
        viewModelScope.launch {
            resultOf {
                val currency = currencyChooser.addNew(checked.currency, now())
                _uiState.update { it.copy(currency = currency) }
                val thing = Belonging(
                    id = stored?.id ?: UUID.randomUUID().toString(),
                    name = state.name.trim(),
                    kind = state.kind,
                    currency = checkNotNull(currency.code),
                    note = state.note.trim(),
                    quantity = (quantity as? MoneyParser.Result.Ok)?.value,
                    unit = state.unitName.trim().takeIf { it.isNotEmpty() && quantity != null },
                    createdAt = stored?.createdAt ?: now(),
                    updatedAt = now()
                )
                if (value is MoneyParser.Result.Ok) {
                    belongings.create(thing, value.value, LocalDays.number(now()), now()).getOrThrow()
                } else {
                    belongings.edit(thing, now()).getOrThrow()
                }
            }.fold(
                onSuccess = { change ->
                    savedEntries.announce(uiText(R.string.loan_saved, state.name.trim()), Undo { belongings.undo(change, now()).isSuccess })
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Saving a thing failed", e)
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.worth_save_failed)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "BelongingFormViewModel"
    }
}

data class BelongingFormUiState(
    val isEditMode: Boolean = false,
    val name: String = "",
    val kind: BelongingKind = BelongingKind.OTHER,
    /** Plain text, see [MoneyParser.parsePlain]. Only for a new one: later values have their own days. */
    val value: String = "",
    val quantity: String = "",
    /** What the quantity counts: grams, shares. */
    val unitName: String = "",
    val note: String = "",
    val currency: CurrencyChoice = CurrencyChoice(),
    val nameError: UiText? = null,
    val valueError: UiText? = null,
    val quantityError: UiText? = null,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    /** The screen should close. */
    val isSaved: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val hasErrors: Boolean get() = nameError != null || valueError != null || quantityError != null || currency.hasErrors
}
