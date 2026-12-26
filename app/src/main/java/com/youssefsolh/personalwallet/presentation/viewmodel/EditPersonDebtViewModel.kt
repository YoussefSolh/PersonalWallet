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
import com.youssefsolh.personalwallet.domain.model.byPerson
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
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
import kotlinx.coroutines.flow.Flow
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
    private val addCurrency: AddCurrencyUseCase,
    private val getOnlineRate: GetOnlineRateUseCase,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditPersonDebtUiState())
    val uiState: StateFlow<EditPersonDebtUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isLoading || it.isSaved }?.let {
            mapOf(
                "direction" to it.direction.name,
                "person" to it.person,
                "amount" to it.amount,
                "wallet" to it.walletId,
                "currency" to it.currencyCode,
                "rate" to it.newCurrency?.rate?.text,
                "fetched" to it.newCurrency?.rate?.fetchedAt?.toString(),
                "description" to it.description,
                "date" to it.date.toString(),
                "due" to it.dueDate?.toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false
    private var debtId: String? = null

    /** Loads the form for a new debt, with a [person] if it is known, or for [debtId] when editing. Safe to call again. */
    fun start(debtId: String?, person: String? = null) {
        if (started) return
        started = true
        this.debtId = debtId
        viewModelScope.launch {
            resultOf {
                if (debtId != null) {
                    val debt = debtRepository.getById(debtId)?.debt ?: throw DomainException(DomainError.DEBT_NOT_FOUND)
                    form.filledIn {
                        _uiState.update {
                            it.copy(
                                isEditMode = true,
                                isOfExpense = debt.expenseId != null,
                                direction = debt.direction,
                                person = debt.person,
                                description = debt.description,
                                dueDate = debt.dueDate,
                                date = debt.date,
                                isLoading = false
                            )
                        }
                    }
                } else {
                    val wallets = getAllWalletsUseCase().first().everyday()
                    val currencies = currencyRepository.getAllCurrencies().first()
                    form.filledIn {
                        _uiState.update {
                            it.copy(
                                person = person.orEmpty(),
                                wallets = wallets,
                                walletId = wallets.firstOrNull()?.id,
                                currencies = currencies,
                                currencyCode = currencies.firstOrNull { currency -> currency.isDefault }?.code,
                                date = System.currentTimeMillis(),
                                isLoading = false
                            )
                        }
                    }
                }
                restoreForm()
            }.onFailure { e ->
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
        viewModelScope.launch {
            // Only a help: without it the form works as well
            resultOf { debtRepository.getAll().first().byPerson().map { it.name } }
                .onSuccess { names -> _uiState.update { it.copy(knownPeople = names) } }
        }
    }

    private fun restoreForm() {
        val kept = form.kept() ?: return
        _uiState.update {
            it.copy(
                direction = kept["direction"]?.let { name -> DebtDirection.valueOf(name) } ?: it.direction,
                person = kept["person"].orEmpty(),
                amount = kept["amount"].orEmpty(),
                walletId = kept["wallet"],
                currencyCode = kept["currency"],
                newCurrency = NewCurrency.restored(kept["currency"], kept["rate"], kept["fetched"]),
                description = kept["description"].orEmpty(),
                date = kept["date"]?.toLongOrNull() ?: it.date,
                dueDate = kept["due"]?.toLongOrNull()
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

    /** A currency of the app, or any other from the list of all. */
    fun onCurrencyChosen(chosen: CatalogCurrency) = _uiState.update { state ->
        state.copy(
            currencyCode = chosen.code,
            currencyError = null,
            newCurrency = NewCurrency(chosen).takeIf { state.currencies.none { it.code == chosen.code } }
        )
    }

    /** The user has added one of their own on the way, on a screen of its own. */
    fun onCurrencyAdded(code: String) {
        viewModelScope.launch {
            val currencies = resultOf { currencyRepository.getAllCurrencies().first() }.getOrDefault(_uiState.value.currencies)
            _uiState.update { it.copy(currencies = currencies, currencyCode = code, currencyError = null, newCurrency = null) }
        }
    }

    fun onRateChanged(text: String) = updateNewCurrency { it.copy(rate = it.rate.typed(text)) }

    fun fetchRate() {
        val new = _uiState.value.newCurrency ?: return
        if (new.rate.isFetching) return
        viewModelScope.launch {
            getOnlineRate.fetchInto(new.currency.code) { change ->
                // Unless another currency was chosen while the answer was on its way
                updateNewCurrency { if (it.currency.code == new.currency.code) it.copy(rate = change(it.rate)) else it }
            }
        }
    }

    private fun updateNewCurrency(change: (NewCurrency) -> NewCurrency) =
        _uiState.update { it.copy(newCurrency = it.newCurrency?.let(change)) }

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
        val newCurrency = state.newCurrency?.takeIf { state.wallet == null }?.checked()
        if (personError != null || amount !is MoneyParser.Result.Ok || currency == null || newCurrency?.rate?.error != null) {
            _uiState.update {
                it.copy(
                    personError = personError,
                    amountError = (amount as? MoneyParser.Result.Error)?.toUiText(decimals),
                    currencyError = if (currency == null) uiText(R.string.error_currency_required) else null,
                    newCurrency = newCurrency ?: it.newCurrency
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
        write {
            resultOf {
                // It stays in the app even when the debt cannot be saved: then it can be chosen again
                if (newCurrency != null) add(newCurrency.toCurrency(now = System.currentTimeMillis()))
                personDebtUseCase.add(debt, state.wallet?.id).getOrThrow()
            }
        }
    }

    private suspend fun add(currency: Currency) {
        addCurrency(currency).getOrThrow()
        _uiState.update { it.copy(currencies = it.currencies + currency, newCurrency = null) }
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
    /** It came from a shared expense, where its amount and date are changed. */
    val isOfExpense: Boolean = false,
    val direction: DebtDirection = DebtDirection.LENT,
    val person: String = "",
    /** The names of all people there are debts with already, the most recent first. */
    val knownPeople: List<String> = emptyList(),
    val amount: String = "",
    val wallets: List<Wallet> = emptyList(),
    /** Null when the money does not go through a wallet of the app. */
    val walletId: String? = null,
    /** The currencies of the app. */
    val currencies: List<Currency> = emptyList(),
    /** Only asked for without a wallet, which has a currency of its own. */
    val currencyCode: String? = null,
    /** Set when the chosen currency is not in the app yet. It is added together with the debt. */
    val newCurrency: NewCurrency? = null,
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
    val currency: Currency?
        get() = currencies.firstOrNull { it.code == currencyCode } ?: newCurrency?.preview(others = currencies)

    /** What the rate of a new currency is counted from. Null while there is no currency at all. */
    val defaultCurrencyCode: String? get() = currencies.firstOrNull { it.isDefault }?.code

    /** How the amount is written; null while no currency is chosen. */
    val unit: MoneyUnit? get() = wallet?.unit ?: currency?.unit
}
