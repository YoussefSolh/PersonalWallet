package com.youssefsolh.personalwallet.presentation.people

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.StatementPictures
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonWithDebts
import com.youssefsolh.personalwallet.domain.model.withPerson
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.util.Statement
import com.youssefsolh.personalwallet.domain.util.StatementMaker
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The statement for one person: what is in it, and whether it goes out as text or as a picture. */
@HiltViewModel
class StatementViewModel @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    private val pictures: StatementPictures,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatementUiState())
    val uiState: StateFlow<StatementUiState> = _uiState.asStateFlow()

    private var started = false

    /** Makes the statement for the person of this [name]. Safe to call again. */
    fun start(name: String) {
        if (started) return
        started = true
        _uiState.update {
            it.copy(
                name = name,
                now = System.currentTimeMillis(),
                asPicture = savedState[AS_PICTURE] ?: it.asPicture,
                settledChoice = savedState[WITH_SETTLED],
                withDescriptions = savedState[WITH_DESCRIPTIONS] ?: it.withDescriptions
            )
        }
        viewModelScope.launch {
            try {
                combine(debtRepository.getAll(), currencyRepository.getAllCurrencies()) { debts, currencies ->
                    debts.withPerson(name) to currencies.associate { it.code to it.unit }
                }.collect { (person, units) ->
                    _uiState.update {
                        it.copy(
                            person = person,
                            units = units,
                            isLoading = false,
                            loadError = if (person == null) uiText(R.string.error_debt_not_found) else null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading the debts with a person failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
    }

    fun onAsPictureChanged(asPicture: Boolean) {
        savedState[AS_PICTURE] = asPicture
        _uiState.update { it.copy(asPicture = asPicture) }
    }

    fun onWithSettledChanged(withSettled: Boolean) {
        savedState[WITH_SETTLED] = withSettled
        _uiState.update { it.copy(settledChoice = withSettled) }
    }

    fun onWithDescriptionsChanged(withDescriptions: Boolean) {
        savedState[WITH_DESCRIPTIONS] = withDescriptions
        _uiState.update { it.copy(withDescriptions = withDescriptions) }
    }

    /** Puts the [picture] where the app that is chosen next can read it: at [StatementUiState.readyPicture]. */
    fun preparePicture(picture: Bitmap) {
        if (_uiState.value.isPreparing) return
        _uiState.update { it.copy(isPreparing = true) }
        viewModelScope.launch {
            val saved = pictures.save(picture)
            saved.onFailure { Log.w(TAG, "Writing the picture failed", it) }
            _uiState.update {
                it.copy(
                    isPreparing = false,
                    readyPicture = saved.getOrNull(),
                    message = if (saved.isFailure) uiText(R.string.statement_picture_failed) else null
                )
            }
        }
    }

    /** The share sheet is open. */
    fun onPictureShared() = _uiState.update { it.copy(readyPicture = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val TAG = "StatementViewModel"
        const val AS_PICTURE = "as_picture"
        const val WITH_SETTLED = "with_settled"
        const val WITH_DESCRIPTIONS = "with_descriptions"
    }
}

data class StatementUiState(
    val name: String = "",
    val person: PersonWithDebts? = null,
    val units: Map<String, MoneyUnit> = emptyMap(),
    /** The moment the statement is about. */
    val now: Long = 0L,
    val asPicture: Boolean = false,
    /** Null until the user decides. */
    val settledChoice: Boolean? = null,
    val withDescriptions: Boolean = true,
    val isPreparing: Boolean = false,
    /** The address of a picture that is ready to be sent. */
    val readyPicture: Uri? = null,
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    /** Settled debts are left out, except when there is nothing else to tell. */
    val withSettled: Boolean get() = settledChoice ?: person?.open.isNullOrEmpty()

    val statement: Statement? get() = person?.let { StatementMaker.make(it, now, withSettled, withDescriptions) }

    /** Whether there is anything to choose. */
    val hasSettled: Boolean get() = !person?.settled.isNullOrEmpty()
    val hasDescriptions: Boolean
        get() = person?.let { if (withSettled) it.debts else it.open }.orEmpty().any { it.debt.description.isNotBlank() }
}
