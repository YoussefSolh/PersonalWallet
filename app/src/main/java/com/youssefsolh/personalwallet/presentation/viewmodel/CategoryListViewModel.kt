package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.DeleteCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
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

@HiltViewModel
class CategoryListViewModel @Inject constructor(
    private val getCategoriesUseCase: GetCategoriesUseCase,
    private val deleteCategoryUseCase: DeleteCategoryUseCase,
    private val savedEntries: SavedEntries
) : ViewModel() {

    private val _uiState = MutableStateFlow(CategoryListUiState())
    val uiState: StateFlow<CategoryListUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    init {
        watchCategories()
    }

    /** Starts over after the categories could not be loaded. */
    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        watchCategories()
    }

    private fun watchCategories() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            try {
                combine(
                    getCategoriesUseCase(TransactionType.EXPENSE),
                    getCategoriesUseCase(TransactionType.INCOME)
                ) { expense, income -> expense to income }
                    .collect { (expense, income) ->
                        _uiState.update {
                            it.copy(expense = expense, income = income, isLoading = false, loadError = null)
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.categories_load_failed)) }
            }
        }
    }

    fun delete(categoryId: String) {
        viewModelScope.launch {
            deleteCategoryUseCase(categoryId).fold(
                onSuccess = { deleted ->
                    savedEntries.announce(
                        uiText(R.string.deleted_notice, deleted.category.name),
                        Undo { deleteCategoryUseCase.undo(deleted).isSuccess }
                    )
                },
                onFailure = { e -> _uiState.update { it.copy(message = e.toUiText(R.string.category_delete_failed)) } }
            )
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}

data class CategoryListUiState(
    val expense: List<Category> = emptyList(),
    val income: List<Category> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val message: UiText? = null
)
