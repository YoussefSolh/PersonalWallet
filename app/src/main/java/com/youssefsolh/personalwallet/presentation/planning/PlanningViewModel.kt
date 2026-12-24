package com.youssefsolh.personalwallet.presentation.planning

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetUpcomingUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow
import com.youssefsolh.personalwallet.presentation.viewmodel.unitOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The Planning tab: the few most important lines of each part. A part that fails does not take the others with it. */
@HiltViewModel
class PlanningViewModel @Inject constructor(
    private val getBudgetStatus: GetBudgetStatusUseCase,
    private val getUpcoming: GetUpcomingUseCase,
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    choreSignal: ChoreSignal
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlanningUiState())
    val uiState: StateFlow<PlanningUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var loadJob: Job? = null

    init {
        viewModelScope.launch { choreSignal.finished.drop(1).collect { refresh() } }
    }

    /** Reads everything again. The screen calls it each time it comes to the front, when another day may have begun. */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            launch {
                val budgets = getBudgetStatus(now()).onFailure { Log.w(TAG, "Loading budgets failed", it) }
                _uiState.update { state ->
                    state.copy(
                        budgets = part(budgets.map { it.budgets }),
                        budgetUnit = budgets.getOrNull()?.unit ?: state.budgetUnit,
                        areBudgetsLeftOut = budgets.getOrNull()?.withoutRate.orEmpty().isNotEmpty()
                    )
                }
            }
            launch { watch(upcoming()) { part -> _uiState.update { it.copy(bills = part) } } }
            launch { watch(openDebts()) { part -> _uiState.update { it.copy(debts = part) } } }
        }
    }

    /** What is next, however far away it is: the tab shows the first few of it. */
    private fun upcoming(): Flow<List<RecurringRow>> = getUpcoming.observe(days = FAR_AHEAD, now = now).map { entries ->
        val today = LocalDays.number(now())
        entries.map {
            RecurringRow(
                rule = it.rule,
                category = it.category,
                fromWallet = it.fromWallet,
                toWallet = it.toWallet,
                openDates = if (it.isWaiting) 1 else 0,
                daysLeft = (LocalDays.number(it.date) - today).toInt()
            )
        }
    }

    /** What needs attention first: by due date, then the newest. */
    private fun openDebts(): Flow<List<PlanningDebt>> = flow {
        emitAll(
            combine(debtRepository.getAll(), currencyRepository.getAllCurrencies()) { debts, currencies ->
                val byCode = currencies.associateBy { it.code }
                val today = LocalDays.number(now())
                debts.filterNot { it.isSettled }
                    .sortedWith(
                        compareBy<PersonDebtWithPayments> { it.debt.dueDate ?: Long.MAX_VALUE }.thenByDescending { it.debt.date }
                    )
                    .map { item ->
                        PlanningDebt(
                            item = item,
                            unit = byCode.unitOf(item.debt.currency),
                            daysLeft = item.debt.dueDate?.let { (LocalDays.number(it) - today).toInt() }
                        )
                    }
            }
        )
    }

    private suspend fun <T> watch(items: Flow<List<T>>, show: (PlanningPart<T>) -> Unit) {
        resultOf { items.collect { show(part(Result.success(it))) } }
            .onFailure { e ->
                Log.w(TAG, "Loading a part of the planning tab failed", e)
                show(part(Result.failure(e)))
            }
    }

    private fun <T> part(items: Result<List<T>>): PlanningPart<T> = items.fold(
        onSuccess = { PlanningPart(items = it.take(LINES), isLoading = false) },
        onFailure = { PlanningPart(isLoading = false, hasFailed = true) }
    )

    private companion object {
        const val TAG = "PlanningViewModel"

        /** So many lines each part has. The rest is on its own screen. */
        const val LINES = 3
        const val FAR_AHEAD = 10 * 366
    }
}

/** One part of the tab with its first lines. */
data class PlanningPart<out T>(
    val items: List<T> = emptyList(),
    val isLoading: Boolean = true,
    val hasFailed: Boolean = false
)

/** A debt that is not paid back yet. */
data class PlanningDebt(
    val item: PersonDebtWithPayments,
    /** How amounts in its currency are written. */
    val unit: MoneyUnit,
    /** Until it is due: 0 today, below that when the day has passed. Null without a due date. */
    val daysLeft: Int?
)

data class PlanningUiState(
    /** The most used-up first. */
    val budgets: PlanningPart<BudgetStatus> = PlanningPart(),
    /** How the amounts of the budgets are written. */
    val budgetUnit: MoneyUnit = MoneyUnit(symbol = ""),
    /** Something about budgets can't be told, because a currency has no exchange rate. Their own screen says which. */
    val areBudgetsLeftOut: Boolean = false,
    /** Bills that are due, then what comes next. */
    val bills: PlanningPart<RecurringRow> = PlanningPart(),
    val debts: PlanningPart<PlanningDebt> = PlanningPart()
)
