package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Says what was just saved, skipped or deleted, and takes it back when asked. */
@HiltViewModel
class SavedEntryViewModel @Inject constructor(
    private val savedEntries: SavedEntries,
    private val undoSavedEntry: UndoSavedEntryUseCase,
    private val choreSignal: ChoreSignal
) : ViewModel() {

    val notice: StateFlow<SavedEntryNotice?> = savedEntries.notice

    fun undo(notice: SavedEntryNotice) {
        val undo = notice.undo
            ?: notice.entry?.let { entry -> Undo(R.string.entry_undo_failed) { undoSavedEntry(entry).isSuccess } }
            ?: return
        viewModelScope.launch {
            // A report or a budget on the screen has read its numbers with this entry in them
            if (undo.act()) choreSignal.onFinished() else savedEntries.announce(uiText(undo.failure))
        }
    }

    fun onShown(notice: SavedEntryNotice) = savedEntries.onShown(notice)

    fun forget() = savedEntries.forget()
}

/**
 * The place for messages in the frame of the app. It is above the bottom bar when there is one
 * ([isAboveBar]), and leaves the round button free that most screens have there: after one
 * entry often comes the next.
 */
@Composable
fun SavedEntryMessage(viewModel: SavedEntryViewModel, hostState: SnackbarHostState, isAboveBar: Boolean) {
    val latest by viewModel.notice.collectAsStateWithLifecycle()
    // The one that is on the screen. Undoing it can bring the next one before it has gone
    val notice = latest
    SnackbarMessageEffect(
        message = notice?.text,
        snackbarHostState = hostState,
        onConsumed = { notice?.let(viewModel::onShown) },
        actionLabel = if (notice?.entry != null || notice?.undo != null) stringResource(R.string.action_undo) else null,
        // Written anew when the user hides or shows the amounts meanwhile
        actionKey = notice to areAmountsHidden,
        onAction = { notice?.let(viewModel::undo) }
    )
    SnackbarHost(
        hostState = hostState,
        modifier = (if (isAboveBar) Modifier else Modifier.navigationBarsPadding().imePadding()).padding(bottom = ROOM_FOR_BUTTON)
    )
}

/** The button and the space around it. */
private val ROOM_FOR_BUTTON = 72.dp
