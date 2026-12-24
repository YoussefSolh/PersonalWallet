package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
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
import java.util.UUID
import javax.inject.Inject

/**
 * The form for a debt with a person. When editing, only the name, the note and the due date
 * can change: the money has already moved.
 */
@HiltViewModel
class EditPersonDebtViewModel @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val personDebtUseCase: PersonDebtUseCase,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditPersonDebtUiState())
    val uiState: StateFlow<EditPersonDebtUiState> = _uiState.asStateFlow()

    private var started = false
    private var debtId: String? = null

    /** Loads the form for a new debt, or for [debtId] when editing. Safe to call again. */
    fun start(debtId: String?) {
        if (started) return
        started = true
        this.debtId = debtId
        savedState.keepForm {
            _uiState.value.takeUnless { it.isLoading || it.isSaved }?.let {
                mapOf(
                    "direction" to it.direction.name,
                    "person" to it.person,
                    "amount" to it.amount,
                    "wallet" to it.walletId,
                    "currency" to it.currencyCode,
                    "description" to it.description,
                    "date" to it.date.toString(),
                    "due" to it.dueDate?.toString()
                )
            }
        }
        viewModelScope.launch {
            resultOf {
                if (debtId != null) {
                    val debt = debtRepository.getById(debtId)?.debt ?: throw DomainException(DomainError.DEBT_NOT_FOUND)
                    _uiState.update {
                        it.copy(
                            isEditMode = true,
                            direction = debt.direction,
                            person = debt.person,
                            description = debt.description,
                            dueDate = debt.dueDate,
                            date = debt.date,
                            isLoading = false
                        )
                    }
                } else {
                    val wallets = getAllWalletsUseCase().first().everyday()
                    val currencies = currencyRepository.getAllCurrencies().first()
                    _uiState.update {
                        it.copy(
                            wallets = wallets,
                            walletId = wallets.firstOrNull()?.id,
                            currencies = currencies,
                            currencyCode = currencies.firstOrNull { currency -> currency.isDefault }?.code,
                            date = System.currentTimeMillis(),
                            isLoading = false
                        )
                    }
                }
                restoreForm()
            }.onFailure { e ->
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
    }

    private fun restoreForm() {
        val form = savedState.keptForm() ?: return
        _uiState.update {
            it.copy(
                direction = form["direction"]?.let { name -> DebtDirection.valueOf(name) } ?: it.direction,
                person = form["person"].orEmpty(),
                amount = form["amount"].orEmpty(),
                walletId = form["wallet"],
                currencyCode = form["currency"],
                description = form["description"].orEmpty(),
                date = form["date"]?.toLongOrNull() ?: it.date,
                dueDate = form["due"]?.toLongOrNull()
            )
        }
    }

    fun onDirectionSelected(direction: DebtDirection) = _uiState.update { it.copy(direction = direction) }

    fun onPersonChanged(person: String) = _uiState.update {
        it.copy(person = person.cutTo(Limits.NAME_LENGTH), personError = lengthError(person, Limits.NAME_LENGTH))
    }

    fun onAmountChanged(amount: String) =
        _uiState.update { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    /** Null when the money does not go through a wallet of the app. */
    fun onWalletSelected(wallet: Wallet?) = _uiState.update { it.copy(walletId = wallet?.id) }

    fun onCurrencySelected(currency: Currency) =
        _uiState.update { it.copy(currencyCode = currency.code, currencyError = null) }

    fun onDescriptionChanged(description: String) = _uiState.update {
        it.copy(
            description = description.cutTo(Limits.DESCRIPTION_LENGTH),
            descriptionError = lengthError(description, Limits.DESCRIPTION_LENGTH)
        )
    }

    fun onDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(date = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.date))
    }

    /** The debt is overdue only once the whole day has passed. Null for no due date. */
    fun onDueDatePicked(pickerMillis: Long?) =
        _uiState.update { it.copy(dueDate = pickerMillis?.let { day -> PickerDates.endOfDay(day) }) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.isSaved) return

        val person = state.person.trim().cutTo(Limits.NAME_LENGTH)
        val description = state.description.trim().cutTo(Limits.DESCRIPTION_LENGTH)
        val personError = if (person.isEmpty()) uiText(R.string.error_person_required) else null
        val id = debtId
        if (id != null) {
            if (personError != null) {
                _uiState.update { it.copy(personError = personError) }
                return
            }
            write { personDebtUseCase.edit(id, person, description, state.dueDate) }
            return
        }

        val decimals = state.unit?.decimals ?: CurrencyDecimals.DEFAULT
        val amount = MoneyParser.parsePlain(state.amount, decimals)
        val currency = state.wallet?.currency ?: state.currencyCode
        if (personError != null || amount !is MoneyParser.Result.Ok || currency == null) {
            _uiState.update {
                it.copy(
                    personError = personError,
                    amountError = (amount as? MoneyParser.Result.Error)?.toUiText(decimals),
                    currencyError = if (currency == null) uiText(R.string.error_currency_required) else null
                )
            }
            return
        }
        val debt = PersonDebt(
            id = UUID.randomUUID().toString(),
            person = person,
            direction = state.direction,
            amount = amount.value,
            currency = currency,
            description = description,
            date = state.date,
            dueDate = state.dueDate
        )
        write { personDebtUseCase.add(debt, state.wallet?.id) }
    }

    private fun write(work: suspend () -> Result<Unit>) {
        _uiState.update { it.copy(isSaving = true, personError = null, amountError = null, currencyError = null) }
        viewModelScope.launch {
            work().fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isSaved = true) } },
                onFailure = { e ->
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.debt_save_failed)) }
                }
            )
        }
    }
}

data class EditPersonDebtUiState(
    val isEditMode: Boolean = false,
    val direction: DebtDirection = DebtDirection.LENT,
    val person: String = "",
    val amount: String = "",
    val wallets: List<Wallet> = emptyList(),
    /** Null when the money does not go through a wallet of the app. */
    val walletId: String? = null,
    val currencies: List<Currency> = emptyList(),
    /** Only asked for without a wallet, which has a currency of its own. */
    val currencyCode: String? = null,
    val description: String = "",
    val date: Long = 0L,
    val dueDate: Long? = null,
    val personError: UiText? = null,
    val amountError: UiText? = null,
    val currencyError: UiText? = null,
    val descriptionError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val wallet: Wallet? get() = wallets.firstOrNull { it.id == walletId }
    val currency: Currency? get() = currencies.firstOrNull { it.code == currencyCode }

    /** How the amount is written; null while no currency is chosen. */
    val unit: MoneyUnit? get() = wallet?.unit ?: currency?.unit
}
