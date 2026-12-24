package com.youssefsolh.personalwallet.presentation.deleted

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.DeletedEntry
import com.youssefsolh.personalwallet.domain.usecase.RecentlyDeleted
import com.youssefsolh.personalwallet.domain.usecase.RecentlyDeletedUseCase
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The transactions that were deleted lately: some can be chosen, to put them back or to delete them for good. */
@HiltViewModel
class DeletedViewModel @Inject constructor(
    private val recentlyDeleted: RecentlyDeletedUseCase,
    @Background private val background: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeletedUiState())
    val uiState: StateFlow<DeletedUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** When the page was last in front. Null before it is. */
    private val shownAt = MutableStateFlow<Long?>(null)

    init {
        watch()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watch() {
        viewModelScope.launch {
            shownAt.flatMapLatest { now -> if (now == null) flow { } else load(now) }.collect { result ->
                _uiState.update { state ->
                    result.fold(
                        onSuccess = { deleted ->
                            val ids = deleted.entries.map { it.id }.toSet()
                            state.copy(
                                entries = deleted.entries, lostIds = deleted.lostIds, chosen = state.chosen intersect ids,
                                today = now(), isLoading = false, loadError = null
                            )
                        },
                        onFailure = { e -> state.copy(isLoading = false, loadError = e.toUiText(R.string.deleted_load_failed)) }
                    )
                }
            }
        }
    }

    /** A failure ends this reading, but not the page: [onShown] and [retry] read again. */
    private fun load(now: Long) = flow { emitAll(recentlyDeleted.observe(now).map { Result.success(it) }) }
        .flowOn(background)
        .catch { e ->
            Log.w(TAG, "Loading what was deleted failed", e)
            emit(Result.failure<RecentlyDeleted>(e))
        }

    /** The screen came to the front. By now some may be a day closer to their end. */
    fun onShown() {
        shownAt.value = now()
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        onShown()
    }

    fun onToggled(id: String) = _uiState.update { it.copy(chosen = if (id in it.chosen) it.chosen - id else it.chosen + id) }

    /** Chooses all, or none when all of them are chosen. */
    fun onAllToggled() = _uiState.update { state ->
        state.copy(chosen = if (state.areAllChosen) emptySet() else state.entries.map { it.id }.toSet())
    }

    fun putBack() {
        val ids = _uiState.value.chosen
        act {
            recentlyDeleted.putBack(ids).fold(
                onSuccess = { stayed ->
                    if (stayed > 0) UiText.Counted(R.plurals.deleted_stay, stayed) else UiText.Counted(R.plurals.deleted_put_back, ids.size)
                },
                onFailure = { e -> failure(e) }
            )
        }
    }

    fun deleteForGood(what: DeletedForGood) {
        val ids = _uiState.value.run { if (what == DeletedForGood.LOST) lostIds.toSet() else chosen }
        act {
            recentlyDeleted.deleteForGood(ids).fold(
                onSuccess = { uiText(R.string.deleted_for_good_done) },
                onFailure = { e -> failure(e) }
            )
        }
    }

    private fun failure(e: Throwable): UiText {
        Log.w(TAG, "Changing what was deleted failed", e)
        return e.toUiText(R.string.deleted_change_failed)
    }

    /** One at a time. The list follows by itself, and [change] returns what to say about it. */
    private fun act(change: suspend () -> UiText) {
        if (_uiState.value.isWorking) return
        _uiState.update { it.copy(isWorking = true) }
        viewModelScope.launch {
            val message = change()
            _uiState.update { it.copy(isWorking = false, message = message) }
        }
    }

    fun onMessageShown() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val TAG = "DeletedViewModel"
    }
}

/** What the user can delete for good: those they have chosen, or all that can't be put back. */
enum class DeletedForGood { CHOSEN, LOST }

data class DeletedUiState(
    val entries: List<DeletedEntry> = emptyList(),
    /** Those that can't be put back. */
    val lostIds: List<String> = emptyList(),
    val chosen: Set<String> = emptySet(),
    /** Any moment of the current day. */
    val today: Long = 0L,
    val isLoading: Boolean = true,
    /** Something is being put back or deleted. */
    val isWorking: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val areAllChosen: Boolean get() = chosen.size == entries.size
}
