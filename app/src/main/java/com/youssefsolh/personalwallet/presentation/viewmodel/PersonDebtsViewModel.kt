package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.PersonWithDebts
import com.youssefsolh.personalwallet.domain.model.byPerson
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.util.DebtTotal
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Who owes the user, and whom the user owes: one line for each person. */
@HiltViewModel
class PersonDebtsViewModel @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PersonDebtsUiState())
    val uiState: StateFlow<PersonDebtsUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    init {
        watch()
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        watch()
    }

    private fun watch() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            try {
                combine(debtRepository.getAll(), currencyRepository.getAllCurrencies()) { debts, currencies ->
                    val byCode = currencies.associateBy { it.code }
                    val now = System.currentTimeMillis()
                    val (open, settled) = debts.byPerson()
                        .map { person ->
                            PersonRow(
                                person = person,
                                total = DebtTotal.of(person.open, currencies),
                                unit = byCode.unitOf(person.debts.first().debt.currency),
                                isOverdue = person.open.any { it.isOverdue(now) }
                            )
                        }
                        .partition { it.person.open.isNotEmpty() }
                    PersonDebtsUiState(
                        // What needs attention first: overdue, then by due date, then the newest
                        open = open.sortedWith(
                            compareByDescending<PersonRow> { it.isOverdue }
                                .thenBy { it.person.open.first().debt.dueDate ?: Long.MAX_VALUE }
                                .thenByDescending { row -> row.person.open.maxOf { it.debt.date } }
                        ),
                        settled = settled,
                        total = DebtTotal.inDefaultCurrency(debts, currencies),
                        isLoading = false
                    )
                }.collect { _uiState.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading debts failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
    }

    private companion object {
        const val TAG = "PersonDebtsViewModel"
    }
}

/** How amounts in a currency are written, also when it has been deleted since. */
internal fun Map<String, Currency>.unitOf(code: String): MoneyUnit = this[code]?.unit ?: MoneyUnit.ofCode(code)

data class PersonDebtRow(
    val item: PersonDebtWithPayments,
    /** How the amounts are written. */
    val unit: MoneyUnit,
    val isOverdue: Boolean = false
)

/** Somebody in the list, with everything that is open between them and the user. */
data class PersonRow(
    val person: PersonWithDebts,
    val total: DebtTotal,
    /** How the amounts of the first debt are written. */
    val unit: MoneyUnit,
    val isOverdue: Boolean = false
)

data class PersonDebtsUiState(
    /** Those with whom something is open. */
    val open: List<PersonRow> = emptyList(),
    /** Those with whom everything is settled. */
    val settled: List<PersonRow> = emptyList(),
    /** What is open with all of them, in the default currency. */
    val total: DebtTotal = DebtTotal(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null
)
