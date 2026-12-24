package com.youssefsolh.personalwallet.presentation.people

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.PersonWithDebts
import com.youssefsolh.personalwallet.domain.model.byPerson
import com.youssefsolh.personalwallet.domain.model.withPerson
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.util.DebtTotal
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.OpenBalance
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.openBalances
import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.domain.util.tidyName
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.lengthError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Everything between the user and one person, and correcting that person's name. */
@HiltViewModel
class PersonViewModel @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    private val attachmentRepository: AttachmentRepository,
    private val personDebtUseCase: PersonDebtUseCase,
    private val recordedPayments: RecordedPayments,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(PersonUiState())
    val uiState: StateFlow<PersonUiState> = _uiState.asStateFlow()

    private val nameForm = FormMemory(savedState, _uiState) { state ->
        state.rename?.takeUnless { state.isBusy }?.let { mapOf(NEW_NAME to it.text) }
    }

    /** The user has typed another name, which would be lost. */
    val hasNewName: Flow<Boolean> = nameForm.hasChanges

    /** Who the page is about. It changes when the name is corrected. */
    private val name = MutableStateFlow("")
    private var watchJob: Job? = null

    /** Shows the person of this [name]. Safe to call again. */
    fun start(name: String) {
        if (watchJob != null) return
        // The page may have been opened with a name that was corrected since
        this.name.value = savedState[CORRECTED_NAME] ?: name
        nameForm.kept()?.get(NEW_NAME)?.let { text -> _uiState.update { it.copy(rename = RenameForm(text)) } }
        watch()
        viewModelScope.launch {
            recordedPayments.latest.collect { payment ->
                if (payment != null && personKey(payment.person) == personKey(this@PersonViewModel.name.value)) {
                    _uiState.update { it.copy(message = payment.text, undoable = payment) }
                }
            }
        }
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
                    debtRepository.getAll(),
                    currencyRepository.getAllCurrencies(),
                    attachmentRepository.observeRecordsWithPhotos(),
                    name
                ) { debts, currencies, withPhotos, name -> Loaded(name, debts, currencies, withPhotos) }
                    .collect { loaded -> _uiState.update { it.filledFrom(loaded) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading the debts with a person failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
    }

    private class Loaded(
        val name: String,
        val debts: List<PersonDebtWithPayments>,
        val currencies: List<Currency>,
        val withPhotos: Set<String>
    )

    private fun PersonUiState.filledFrom(loaded: Loaded): PersonUiState {
        val person = loaded.debts.withPerson(loaded.name)
        // The debts have their new name before the page does
        if (person == null && isBusy) return this
        val open = person?.open.orEmpty()
        return copy(
            name = person?.name ?: loaded.name,
            person = person,
            total = DebtTotal.of(open, loaded.currencies),
            balances = open.openBalances(),
            units = loaded.currencies.associate { it.code to it.unit },
            withPhotos = loaded.withPhotos,
            others = loaded.debts.byPerson().map { it.name }.filter { personKey(it) != personKey(loaded.name) },
            now = System.currentTimeMillis(),
            isLoading = false,
            loadError = null
        )
    }

    // The name

    fun startRenaming() = nameForm.filledIn { _uiState.update { it.copy(rename = RenameForm(it.name)) } }

    fun stopRenaming() = _uiState.update { it.copy(rename = null) }

    fun onNewNameChanged(text: String) = _uiState.update {
        it.copy(rename = it.rename?.copy(text = text.cutTo(Limits.NAME_LENGTH), error = lengthError(text, Limits.NAME_LENGTH)))
    }

    /** Asks first when the name belongs to somebody else already: nobody could tell the two apart again. */
    fun saveName() {
        val state = _uiState.value
        val form = state.rename ?: return
        val newName = tidyName(form.text)
        val key = personKey(newName)
        val other = state.others.firstOrNull { personKey(it) == key }
        when {
            key.isEmpty() -> _uiState.update { it.copy(rename = form.copy(error = uiText(R.string.error_person_required))) }
            newName == state.name -> stopRenaming()
            other != null -> _uiState.update { it.copy(rename = form.copy(joinsWith = other)) }
            else -> renameTo(newName)
        }
    }

    /** The answer to that question. */
    fun join() {
        _uiState.value.rename?.joinsWith?.let(::renameTo)
    }

    /** Back to the name as it was typed. */
    fun dontJoin() = _uiState.update { it.copy(rename = it.rename?.copy(joinsWith = null)) }

    private fun renameTo(newName: String) = change(R.string.person_rename_failed) {
        personDebtUseCase.rename(_uiState.value.name, newName).onSuccess {
            savedState[CORRECTED_NAME] = newName
            name.value = newName
            _uiState.update { it.copy(rename = null, message = uiText(R.string.person_renamed)) }
        }
    }

    // The last payment

    fun undoPayment(payment: RecordedPayment) = change(R.string.person_payment_undo_failed) {
        personDebtUseCase.undoPayments(payment.parts)
    }

    fun onMessageShown() {
        _uiState.value.undoable?.let(recordedPayments::onShown)
        _uiState.update { it.copy(message = null, undoable = null) }
    }

    /** One change at a time. */
    private fun change(@StringRes failure: Int, work: suspend () -> Result<Unit>) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val result = work()
            _uiState.update { state ->
                result.fold(
                    onSuccess = { state.copy(isBusy = false) },
                    onFailure = { e ->
                        Log.w(TAG, "Changing the debts with a person failed", e)
                        state.copy(isBusy = false, rename = null, message = e.toUiText(failure), undoable = null)
                    }
                )
            }
        }
    }

    private companion object {
        const val TAG = "PersonViewModel"
        const val CORRECTED_NAME = "corrected_name"
        const val NEW_NAME = "new_name"
    }
}

data class RenameForm(
    val text: String,
    val error: UiText? = null,
    /** Somebody else has this name. The user is asked whether the two are one person. */
    val joinsWith: String? = null
)

data class PersonUiState(
    val name: String = "",
    /** Null when there are no debts with this person any more, and while [isLoading]. */
    val person: PersonWithDebts? = null,
    val total: DebtTotal = DebtTotal(),
    /** What is open in each currency. */
    val balances: List<OpenBalance> = emptyList(),
    /** How amounts are written, by the code of the currency. */
    val units: Map<String, MoneyUnit> = emptyMap(),
    /** The ids of the debts, and of other records, that have a photo. */
    val withPhotos: Set<String> = emptySet(),
    /** The names of everybody else the user has debts with. */
    val others: List<String> = emptyList(),
    val now: Long = 0L,
    val rename: RenameForm? = null,
    val isBusy: Boolean = false,
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val message: UiText? = null,
    /** Comes with the message that something was paid, for its Undo button. */
    val undoable: RecordedPayment? = null
) {
    fun unitOf(currency: String): MoneyUnit = units[currency] ?: MoneyUnit.ofCode(currency)

    /** Both owe each other something in the same currency, so it can be set off. */
    val canSettleUp: Boolean get() = balances.any { it.isBothWays }
}
