package com.youssefsolh.personalwallet.presentation.tags

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TagChange
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.usecase.ChangeTagUseCase
import com.youssefsolh.personalwallet.domain.util.joining
import com.youssefsolh.personalwallet.domain.util.tidyTag
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale
import javax.inject.Inject

/** All tags in use: a tag is renamed or deleted in every transaction at once, and that can be undone. */
@HiltViewModel
class TagsViewModel @Inject constructor(
    private val tagRepository: TagRepository,
    private val changeTag: ChangeTagUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(TagsUiState())
    val uiState: StateFlow<TagsUiState> = _uiState.asStateFlow()

    private var watching: Job? = null

    init {
        watch()
    }

    private fun watch() {
        watching?.cancel()
        watching = viewModelScope.launch {
            flow { emitAll(tagRepository.observeTags()) }
                .catch { e ->
                    Log.w(TAG, "Loading the tags failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.tags_load_failed)) }
                }
                .collect { tags ->
                    val collator = Collator.getInstance(Locale.getDefault())
                    _uiState.update {
                        it.copy(tags = tags.sortedWith { a, b -> collator.compare(a.name, b.name) }, isLoading = false, loadError = null)
                    }
                }
        }
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        watch()
    }

    fun rename(tag: String, newName: String) {
        val name = newName.tidyTag()
        if (name.isEmpty() || name == tag) return
        val isJoined = _uiState.value.tags.joining(tag, name) != null
        change(if (isJoined) uiText(R.string.tags_joined) else uiText(R.string.tag_renamed)) { changeTag.rename(tag, name) }
    }

    fun delete(tag: String) = change(uiText(R.string.tag_deleted)) { changeTag.delete(tag) }

    private fun change(done: UiText, change: suspend () -> Result<List<TagChange>>) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val result = change()
            _uiState.update { state ->
                result.fold(
                    // Nothing has changed when it was gone already
                    onSuccess = { if (it.isEmpty()) state.copy(isBusy = false) else state.copy(isBusy = false, message = done, undoable = it) },
                    onFailure = { e ->
                        Log.w(TAG, "Changing a tag failed", e)
                        state.copy(isBusy = false, message = e.toUiText(R.string.tag_change_failed), undoable = null)
                    }
                )
            }
        }
    }

    fun undo(changes: List<TagChange>) {
        viewModelScope.launch {
            changeTag.undo(changes).onFailure { e ->
                Log.w(TAG, "Undoing a change to a tag failed", e)
                _uiState.update { it.copy(message = uiText(R.string.undo_failed), undoable = null) }
            }
        }
    }

    fun onMessageShown() = _uiState.update { it.copy(message = null, undoable = null) }

    private companion object {
        const val TAG = "TagsViewModel"
    }
}

data class TagsUiState(
    /** In the order of the alphabet. */
    val tags: List<UsedTag> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val isBusy: Boolean = false,
    val message: UiText? = null,
    /** Comes with the message about it, for its Undo button. */
    val undoable: List<TagChange>? = null
)
