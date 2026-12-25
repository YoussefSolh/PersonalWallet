package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R

/**
 * What the arrow of a form does: leave, but ask first while there is something on the form that
 * would be lost. The back button, the back gesture and Esc do the same. As long as there is nothing
 * to ask they are left alone, so that Android shows during the gesture where it leads.
 *
 * [hasChanges] comes from the FormMemory of the view model.
 */
@Composable
fun askBeforeLeaving(hasChanges: Boolean, onLeave: () -> Unit): () -> Unit {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    // The form is still there while it fades out, and must not ask a second time. A screen that goes
    // on with something else, such as the next file or currency, asks about that again
    var hasLeft by remember(hasChanges) { mutableStateOf(false) }
    val hasToAsk = hasChanges && !hasLeft
    // What was tapped in the list beside the form. Otherwise the form is left by one of its own ways
    var goingTo by remember { mutableStateOf<(() -> Unit)?>(null) }

    BackHandler(enabled = hasToAsk) { isAsking = true }
    BeforeAnotherOpens(enabled = hasToAsk) { onLeaveForAnother ->
        goingTo = onLeaveForAnother
        isAsking = true
    }
    if (isAsking && hasToAsk) {
        DiscardDialog(
            onDiscard = {
                isAsking = false
                hasLeft = true
                (goingTo ?: onLeave)()
            },
            onKeep = {
                isAsking = false
                goingTo = null
            }
        )
    }
    return { if (hasToAsk) isAsking = true else onLeave() }
}

/**
 * What the arrow of a form does while it [isSaving]: nothing, and neither do the back button, the back
 * gesture and Esc. The form closes by itself in a moment. Whoever left before that would stop the
 * saving halfway, and nothing would say so.
 */
@Composable
fun stayWhileSaving(isSaving: Boolean, onNavigateBack: () -> Unit): () -> Unit {
    BackHandler(enabled = isSaving) { }
    BeforeAnotherOpens(enabled = isSaving) { }
    return { if (!isSaving) onNavigateBack() }
}

/** Asks before something that was entered and not saved is thrown away. */
@Composable
fun DiscardDialog(onDiscard: () -> Unit, onKeep: () -> Unit) = ConfirmDialog(
    title = stringResource(R.string.discard_title),
    message = stringResource(R.string.discard_message),
    confirmLabel = stringResource(R.string.discard_confirm),
    onConfirm = onDiscard,
    onDismiss = onKeep,
    destructive = true,
    dismissLabel = stringResource(R.string.discard_keep)
)

/** Goes on, usually out of the form, once what is on it [isSaved] or was deleted. There is a tick to feel then. */
@Composable
fun GoOnWhenSaved(isSaved: Boolean, onSaved: () -> Unit) {
    val view = LocalView.current
    val currentOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(isSaved) {
        if (isSaved) {
            view.confirmTick()
            currentOnSaved()
        }
    }
}
