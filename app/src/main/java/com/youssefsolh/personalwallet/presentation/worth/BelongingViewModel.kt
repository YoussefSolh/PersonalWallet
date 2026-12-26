package com.youssefsolh.personalwallet.presentation.worth

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.worth.BelongingChange
import com.youssefsolh.personalwallet.domain.worth.BelongingUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One thing the user owns, with the values it had. */
@HiltViewModel
class BelongingViewModel @Inject constructor(
    private val belongings: BelongingUseCase,
    private val belongingRepository: BelongingRepository,
    private val currencyRepository: CurrencyRepository,
    private val savedEntries: SavedEntries
) : ViewModel() {

    private val _uiState = MutableStateFlow(BelongingUiState())
    val uiState: StateFlow<BelongingUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var job: Job? = null

    /** Follows the thing. The screen calls it each time it comes to the front, when another day may have begun. */
    fun watch(belongingId: String) {
        job?.cancel()
        _uiState.update { it.copy(today = LocalDays.number(now()), loadError = null) }
        job = viewModelScope.launch {
            combine(belongingRepository.observeAll(), currencyRepository.getAllCurrencies()) { all, currencies ->
                val item = all.find { it.belonging.id == belongingId }
                item to item?.belonging?.currency?.let { code -> currencies.find { it.code == code }?.unit ?: MoneyUnit.ofCode(code) }
            }.catch { e ->
                Log.w(TAG, "Loading a thing failed", e)
                _uiState.update { it.copy(loadError = uiText(R.string.worth_load_failed)) }
            }.collect { (item, unit) ->
                _uiState.update { if (item == null || unit == null) it.copy(isGone = true) else it.copy(item = item, unit = unit, isGone = false) }
            }
        }
    }

    fun startValue() = _uiState.update { it.copy(newValue = NewValue(day = it.today)) }
    fun onValueChanged(text: String) = changeValue { it.copy(text = MoneyParser.shorten(text), error = null) }
    fun onDatePicked(pickerMillis: Long) = changeValue { it.copy(day = dayOfPicker(pickerMillis), dateError = null) }
    fun stopValue() = _uiState.update { it.copy(newValue = null) }
    private fun changeValue(change: (NewValue) -> NewValue) = _uiState.update { it.copy(newValue = it.newValue?.let(change)) }

    fun saveValue() {
        val state = _uiState.value
        val item = state.item ?: return
        val new = state.newValue ?: return
        val value = MoneyParser.parsePlain(new.text, state.unit.decimals)
        val dateError = if (new.day > state.today) uiText(R.string.error_loan_day) else null
        when {
            value is MoneyParser.Result.Error -> changeValue { it.copy(error = value.toUiText(state.unit.decimals), dateError = dateError) }
            dateError != null -> changeValue { it.copy(dateError = dateError) }
            value is MoneyParser.Result.Ok -> act(R.string.worth_value_saved) { belongings.setValue(item.belonging.id, value.value, new.day, now()) }
        }
    }

    /** From today on it is worth nothing here, and the time before stays as it was. */
    fun markGone() {
        val item = _uiState.value.item ?: return
        act(R.string.worth_gone_saved) { belongings.setValue(item.belonging.id, BigDecimal.ZERO, LocalDays.number(now()), now()) }
    }

    fun delete(value: BelongingValue) = act(R.string.worth_value_deleted) { belongings.removeValue(value.belongingId, value, now()) }

    fun delete() {
        val item = _uiState.value.item ?: return
        act(R.string.worth_deleted) { belongings.delete(item.belonging.id, now()) }
    }

    private fun act(@StringRes done: Int, act: suspend () -> Result<BelongingChange>) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            act().fold(
                onSuccess = { change ->
                    savedEntries.announce(uiText(done), Undo { belongings.undo(change, now()).isSuccess })
                    _uiState.update { it.copy(isBusy = false, newValue = null) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Changing a thing failed", e)
                    _uiState.update { it.copy(isBusy = false, message = e.toUiText(R.string.worth_save_failed)) }
                }
            )
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val TAG = "BelongingViewModel"
    }
}

/** A value while it is typed. */
data class NewValue(val text: String = "", val day: Long, val error: UiText? = null, val dateError: UiText? = null)

data class BelongingUiState(
    /** Null until it is loaded. */
    val item: BelongingWithValues? = null,
    val unit: MoneyUnit = MoneyUnit(symbol = ""),
    val today: Long = 0,
    val newValue: NewValue? = null,
    val isBusy: Boolean = false,
    /** The screen should close. */
    val isGone: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
)
