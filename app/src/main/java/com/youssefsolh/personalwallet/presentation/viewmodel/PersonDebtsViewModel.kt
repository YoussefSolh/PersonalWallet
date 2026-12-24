package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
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
import java.math.BigDecimal
import javax.inject.Inject

/** Who owes the user, and whom the user owes. */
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
                    val rows = debts.map { PersonDebtRow(it, byCode.unitOf(it.debt.currency), it.isOverdue(now)) }
                    val (settled, open) = rows.partition { it.item.isSettled }
                    PersonDebtsUiState(
                        // What needs attention first: overdue, then by due date, then the newest
                        open = open.sortedWith(
                            compareByDescending<PersonDebtRow> { it.isOverdue }
                                .thenBy { it.item.debt.dueDate ?: Long.MAX_VALUE }
                                .thenByDescending { it.item.debt.date }
                        ),
                        settled = settled,
                        owedToUser = total(open, DebtDirection.LENT, byCode),
                        owedByUser = total(open, DebtDirection.BORROWED, byCode),
                        totalsUnit = currencies.firstOrNull { it.isDefault }?.unit ?: MoneyUnit(symbol = ""),
                        convertedTo = currencies.firstOrNull { it.isDefault }?.code?.takeIf { default ->
                            open.any { it.item.debt.currency != default && byCode[it.item.debt.currency]?.hasRate == true }
                        },
                        withoutRate = open.map { it.item.debt.currency }.distinct().sorted()
                            .filterNot { byCode[it]?.hasRate == true },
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

    /**
     * What is left of the open debts in one direction, in the default currency at today's rates.
     * The ones in a currency without a rate are not in it, see [PersonDebtsUiState.withoutRate].
     */
    private fun total(rows: List<PersonDebtRow>, direction: DebtDirection, currencies: Map<String, Currency>): BigDecimal {
        val default = currencies.values.firstOrNull { it.isDefault } ?: return BigDecimal.ZERO
        return rows.filter { it.item.debt.direction == direction }
            .mapNotNull { currencies[it.item.debt.currency]?.convert(it.item.remaining, default) }
            .fold(BigDecimal.ZERO, BigDecimal::add)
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

data class PersonDebtsUiState(
    val open: List<PersonDebtRow> = emptyList(),
    val settled: List<PersonDebtRow> = emptyList(),
    val owedToUser: BigDecimal = BigDecimal.ZERO,
    val owedByUser: BigDecimal = BigDecimal.ZERO,
    /** How the two totals are written. */
    val totalsUnit: MoneyUnit = MoneyUnit(symbol = ""),
    /** The code of the default currency when debts in other currencies are in the totals, converted to it. */
    val convertedTo: String? = null,
    /** The codes of currencies whose debts are missing in the totals, because they have no exchange rate. */
    val withoutRate: List<String> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null
)
