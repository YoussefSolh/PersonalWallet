package com.youssefsolh.personalwallet.presentation.planning

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.DeleteBudgetUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveBudgetUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.of
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** The form for one budget: what it is for, how much, for how long, and what happens to the rest. */
@HiltViewModel
class EditBudgetViewModel @Inject constructor(
    private val getBudgetStatus: GetBudgetStatusUseCase,
    private val getCategories: GetCategoriesUseCase,
    private val getPeriods: GetPeriodsUseCase,
    private val saveBudget: SaveBudgetUseCase,
    private val deleteBudget: DeleteBudgetUseCase,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditBudgetUiState())
    val uiState: StateFlow<EditBudgetUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isLoading || it.isDone }?.let {
            mapOf(
                "all" to it.isForAllSpending.toString(),
                "category" to it.category?.id,
                "amount" to it.amount,
                "period" to it.period.name,
                "start" to it.startDate.toString(),
                "carries" to it.carriesOver.toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var started = false
    private var currencyCode = ""

    /** What the amount field showed at first, for a budget that exists. */
    private var shownAmount: String? = null

    /** Loads the form for a new budget, or for [budgetId]. Safe to call again. */
    fun start(budgetId: String?) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = budgetId != null) }
        viewModelScope.launch {
            resultOf {
                val overview = getBudgetStatus(now()).getOrThrow()
                val periods = getPeriods()
                currencyCode = overview.currencyCode
                val taken = overview.budgets.map { it.budget.categoryId }.toSet()
                val status = budgetId?.let { id -> overview.budgets.firstOrNull { it.budget.id == id } }
                if (budgetId != null && status == null) {
                    _uiState.update { it.copy(isLoading = false, loadError = uiText(R.string.budget_not_found)) }
                    return@launch
                }
                val loaded = EditBudgetUiState(
                    isEditMode = budgetId != null,
                    existing = status?.budget,
                    isForAllSpending = status?.budget?.isForAllSpending ?: false,
                    canBeForAllSpending = Budget.ALL_SPENDING !in taken,
                    category = status?.category,
                    categories = getCategories(TransactionType.EXPENSE).first().filterNot { it.id in taken },
                    // In the default currency, which is what the list shows and what a new limit is in
                    amount = status?.let { MoneyFormatter.plain(it.limit - it.carriedOver, overview.unit.decimals) }.orEmpty(),
                    period = status?.budget?.period ?: BudgetPeriod.MONTH,
                    startDate = status?.budget?.startDate ?: now(),
                    carriesOver = status?.budget?.carriesOver ?: false,
                    unit = overview.unit,
                    periods = periods,
                    now = now(),
                    isLoading = false
                )
                shownAmount = loaded.amount.takeIf { status != null }
                form.filledIn { _uiState.value = loaded }
                form.kept()?.let { kept -> _uiState.update { it.restored(kept) } }
            }.onFailure { e ->
                Log.w(TAG, "Loading a budget failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.budget_load_failed)) }
            }
        }
    }

    private fun EditBudgetUiState.restored(kept: Map<String, String?>) = copy(
        isForAllSpending = kept["all"].toBoolean(),
        category = category ?: categories.firstOrNull { it.id == kept["category"] },
        amount = kept["amount"].orEmpty(),
        period = kept["period"]?.let { BudgetPeriod.valueOf(it) } ?: period,
        startDate = kept["start"]?.toLongOrNull() ?: startDate,
        carriesOver = kept["carries"].toBoolean()
    )

    fun onForAllSelected(forAll: Boolean) = _uiState.update { it.copy(isForAllSpending = forAll, categoryError = null) }

    fun onCategorySelected(category: Category) = _uiState.update { it.copy(category = category, categoryError = null) }

    fun onAmountChanged(amount: String) =
        _uiState.update { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    fun onPeriodSelected(period: BudgetPeriod) = _uiState.update { it.copy(period = period) }

    fun onStartPicked(pickerMillis: Long) = _uiState.update {
        it.copy(startDate = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.startDate))
    }

    fun onCarriesOverChanged(carriesOver: Boolean) = _uiState.update { it.copy(carriesOver = carriesOver) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.isDone) return

        val existing = state.existing
        val decimals = state.unit?.decimals ?: CurrencyDecimals.DEFAULT
        // A limit that nobody has touched keeps the currency it was set in
        val kept = existing?.takeIf { state.amount == shownAmount }
        val amount = if (kept != null) MoneyParser.Result.Ok(kept.amount) else MoneyParser.parsePlain(state.amount, decimals)
        val categoryId = existing?.categoryId ?: if (state.isForAllSpending) Budget.ALL_SPENDING else state.category?.id
        if (categoryId == null || amount !is MoneyParser.Result.Ok) {
            _uiState.update {
                it.copy(
                    categoryError = if (categoryId == null) uiText(R.string.error_category_required) else null,
                    amountError = (amount as? MoneyParser.Result.Error)?.toUiText(decimals)
                )
            }
            return
        }
        val budget = Budget(
            id = existing?.id ?: UUID.randomUUID().toString(),
            categoryId = categoryId,
            amount = amount.value,
            currency = kept?.currency ?: currencyCode,
            period = state.period,
            startDate = state.startDate,
            carriesOver = state.carriesOver
        )
        write(R.string.budget_save_failed) { saveBudget(budget, now()).getOrThrow() }
    }

    fun delete() {
        val state = _uiState.value
        val budget = state.existing ?: return
        if (state.isSaving || state.isDone) return
        write(R.string.budget_delete_failed) {
            deleteBudget(budget).getOrThrow()
            savedEntries.announce(
                uiText(R.string.deleted_notice, budgetName(budget, state.category)),
                Undo { deleteBudget.undo(budget).getOrDefault(false) }
            )
            _uiState.update { it.copy(isDeleted = true) }
        }
    }

    private fun write(failure: Int, work: suspend () -> Unit) {
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            resultOf { work() }.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isDone = true) } },
                onFailure = { e ->
                    Log.w(TAG, "Changing a budget failed", e)
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(failure)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "EditBudgetViewModel"
    }
}

data class EditBudgetUiState(
    val isEditMode: Boolean = false,
    /** The budget being changed; null for a new one. */
    val existing: Budget? = null,
    val isForAllSpending: Boolean = false,
    /** False when there is a budget for all spending already. */
    val canBeForAllSpending: Boolean = true,
    val category: Category? = null,
    /** The ones that have no budget yet. */
    val categories: List<Category> = emptyList(),
    /** As plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    val period: BudgetPeriod = BudgetPeriod.MONTH,
    /** A day on which the two weeks start. */
    val startDate: Long = 0L,
    val carriesOver: Boolean = false,
    /** How the limit is written. */
    val unit: MoneyUnit? = null,
    val periods: Periods? = null,
    /** When the form was opened. */
    val now: Long = 0L,
    val categoryError: UiText? = null,
    val amountError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    /** Saved or deleted: the screen should close. */
    val isDone: Boolean = false,
    /** Comes with [isDone]: there is no budget any more to go back to. */
    val isDeleted: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    /** The period that is going on with what is chosen now. */
    val currentPeriod: ReportBuckets.Range?
        get() = periods?.of(
            Budget(id = "", categoryId = "", amount = BigDecimal.ZERO, currency = "", period = period, startDate = startDate),
            now
        )
}
