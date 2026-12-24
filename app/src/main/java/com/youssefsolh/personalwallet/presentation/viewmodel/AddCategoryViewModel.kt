package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.CreateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateCategoryUseCase
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** The form for creating a category of the user's own, or editing one. */
@HiltViewModel
class AddCategoryViewModel @Inject constructor(
    private val createCategoryUseCase: CreateCategoryUseCase,
    private val updateCategoryUseCase: UpdateCategoryUseCase,
    private val getCategoryByIdUseCase: GetCategoryByIdUseCase,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddCategoryUiState())
    val uiState: StateFlow<AddCategoryUiState> = _uiState.asStateFlow()

    private var started = false
    private var existing: Category? = null

    /** Loads the form for a new category, or for [categoryId] when editing. Safe to call again. */
    fun start(categoryId: String?, initialType: TransactionType? = null) {
        if (started) return
        started = true
        if (categoryId == null) {
            if (initialType != null) _uiState.update { it.copy(type = initialType) }
            restoreForm()
            keepForm()
            return
        }

        keepForm()
        _uiState.update { it.copy(isEditMode = true, isLoading = true) }
        viewModelScope.launch {
            try {
                val category = getCategoryByIdUseCase(categoryId)
                    ?: throw DomainException(DomainError.CATEGORY_NOT_FOUND)
                existing = category
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        name = category.name,
                        icon = category.icon,
                        color = category.color,
                        type = category.type
                    )
                }
                restoreForm()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.category_load_failed)) }
            }
        }
    }

    private fun keepForm() = savedState.keepForm {
        _uiState.value.takeUnless { it.isLoading || it.isSaved }?.let {
            mapOf("name" to it.name, "icon" to it.icon, "color" to it.color, "type" to it.type.name)
        }
    }

    private fun restoreForm() {
        val form = savedState.keptForm() ?: return
        _uiState.update {
            it.copy(
                name = form["name"].orEmpty(),
                icon = form["icon"] ?: it.icon,
                color = form["color"] ?: it.color,
                type = form["type"]?.let { name -> TransactionType.valueOf(name) } ?: it.type
            )
        }
    }

    fun onNameChanged(name: String) = _uiState.update {
        it.copy(name = name.cutTo(Limits.NAME_LENGTH), nameError = lengthError(name, Limits.NAME_LENGTH))
    }

    /** Only for a new category: transactions already filed under it would no longer match its type. */
    fun onTypeChanged(type: TransactionType) =
        _uiState.update { if (it.isEditMode) it else it.copy(type = type) }

    fun onIconChanged(icon: String) = _uiState.update { it.copy(icon = icon) }

    fun onColorChanged(color: String) = _uiState.update { it.copy(color = color) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.isSaved) return

        val name = state.name.trim().cutTo(Limits.NAME_LENGTH)
        if (name.isEmpty()) {
            _uiState.update { it.copy(nameError = uiText(R.string.error_category_name_required)) }
            return
        }

        _uiState.update { it.copy(isSaving = true, nameError = null) }
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val category = existing
                if (category != null) {
                    updateCategoryUseCase(
                        category.copy(name = name, icon = state.icon, color = state.color, updatedAt = now)
                    )
                } else {
                    val id = UUID.randomUUID().toString()
                    _uiState.update { it.copy(createdId = id) }
                    createCategoryUseCase(
                        Category(
                            id = id,
                            name = name,
                            icon = state.icon,
                            color = state.color,
                            type = state.type,
                            isCustom = true,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.category_save_failed)) }
            }
        }
    }
}

data class AddCategoryUiState(
    val isEditMode: Boolean = false,
    val name: String = "",
    val icon: String = "💰",
    val color: String = "#2196F3",
    val type: TransactionType = TransactionType.EXPENSE,
    val nameError: UiText? = null,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The id a new category gets; it exists once [isSaved]. */
    val createdId: String? = null,
    /** The category to edit could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    val message: UiText? = null
)
