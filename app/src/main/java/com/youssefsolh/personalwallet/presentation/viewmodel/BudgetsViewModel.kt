package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Monthly budgets per category, with this month's spending, and the form for one budget. */
@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val getBudgetStatus: GetBudgetStatusUseCase,
    private val getCategories: GetCategoriesUseCase,
    private val budgetRepository: BudgetRepository,
    choreSignal: ChoreSignal,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(BudgetsUiState())
    val uiState: StateFlow<BudgetsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /** The form that was open when Android closed the app, until the budgets it refers to are read. */
    private var keptForm = savedState.keptForm()

    init {
        savedState.keepForm {
            _uiState.value.form?.let {
                mapOf("budget" to it.existing?.id, "category" to it.category?.id, "amount" to it.amount)
            } ?: keptForm
        }
        viewModelScope.launch { choreSignal.finished.drop(1).collect { refresh() } }
    }

    /** Reads everything again. The screen calls it each time it comes to the front. */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val categories = resultOf { getCategories(TransactionType.EXPENSE).first() }.getOrDefault(emptyList())
            getBudgetStatus(System.currentTimeMillis()).fold(
                onSuccess = { overview ->
                    _uiState.update {
                        it.copy(overview = overview, categories = categories, isLoading = false, loadError = null)
                    }
                    reopenForm()
                },
                onFailure = { e ->
                    Log.w(TAG, "Loading budgets failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.budgets_load_failed)) }
                }
            )
        }
    }

    private fun reopenForm() {
        val kept = keptForm ?: return
        keptForm = null
        val state = _uiState.value
        val budgets = state.overview?.budgets.orEmpty()
        val edited = kept["budget"]?.let { id -> budgets.find { it.budget.id == id } ?: return }
        _uiState.update {
            it.copy(
                form = BudgetForm(
                    existing = edited?.budget,
                    category = edited?.category ?: state.categories.find { category -> category.id == kept["category"] },
                    amount = kept["amount"].orEmpty()
                )
            )
        }
    }

    fun startNew() = _uiState.update { it.copy(form = BudgetForm()) }

    /** The form shows the limit in the default currency, which is also what it is saved in. */
    fun startEdit(status: BudgetStatus) = _uiState.update {
        it.copy(
            form = BudgetForm(
                existing = status.budget,
                category = status.category,
                amount = MoneyFormatter.plain(status.limit, it.overview?.unit?.decimals ?: CurrencyDecimals.DEFAULT)
            )
        )
    }

    fun closeForm() = _uiState.update { it.copy(form = null) }

    fun onCategorySelected(category: Category) = updateForm { it.copy(category = category, categoryError = null) }

    fun onAmountChanged(amount: String) = updateForm { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    private fun updateForm(change: (BudgetForm) -> BudgetForm) =
        _uiState.update { state -> state.copy(form = state.form?.let(change)) }

    fun save() {
        val state = _uiState.value
        val form = state.form ?: return
        val overview = state.overview ?: return
        if (form.isSaving) return

        val limit = overview.budgets.firstOrNull { it.budget.id == form.existing?.id }?.limit
        val amount = readAmount(form.amount, overview.unit.decimals, stored = limit)
        val categoryId = form.category?.id ?: form.existing?.categoryId
        if (categoryId == null || amount !is MoneyParser.Result.Ok) {
            updateForm {
                it.copy(
                    categoryError = if (categoryId == null) uiText(R.string.error_category_required) else null,
                    amountError = (amount as? MoneyParser.Result.Error)?.toUiText(overview.unit.decimals)
                )
            }
            return
        }
        updateForm { it.copy(isSaving = true) }
        val now = System.currentTimeMillis()
        val budget = Budget(
            id = form.existing?.id ?: UUID.randomUUID().toString(),
            categoryId = categoryId,
            amount = amount.value,
            currency = overview.currencyCode,
            createdAt = form.existing?.createdAt ?: now,
            updatedAt = now
        )
        change(R.string.budget_save_failed) { budgetRepository.setBudget(budget) }
    }

    fun delete() {
        val form = _uiState.value.form ?: return
        val budget = form.existing ?: return
        if (form.isSaving) return
        updateForm { it.copy(isSaving = true) }
        change(R.string.budget_delete_failed) { budgetRepository.deleteBudget(budget.id) }
    }

    private fun change(failure: Int, work: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { work() }.fold(
                onSuccess = {
                    closeForm()
                    refresh()
                },
                onFailure = { e ->
                    Log.w(TAG, "Changing a budget failed", e)
                    updateForm { it.copy(isSaving = false, saveError = e.toUiText(failure)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "BudgetsViewModel"
    }
}

data class BudgetForm(
    /** The budget being changed; null for a new one. */
    val existing: Budget? = null,
    val category: Category? = null,
    val amount: String = "",
    val categoryError: UiText? = null,
    val amountError: UiText? = null,
    val saveError: UiText? = null,
    val isSaving: Boolean = false
)

data class BudgetsUiState(
    val overview: GetBudgetStatusUseCase.Budgets? = null,
    val categories: List<Category> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val form: BudgetForm? = null
) {
    /** The categories that have no budget yet. */
    val freeCategories: List<Category>
        get() {
            val taken = overview?.budgets.orEmpty().map { it.budget.categoryId }.toSet()
            return categories.filterNot { it.id in taken }
        }
}
