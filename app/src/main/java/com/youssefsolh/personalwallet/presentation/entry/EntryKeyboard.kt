package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController

/**
 * The keyboard of the form. It is up as soon as a new form opens, and comes back after whatever
 * took it away: a menu, a dialog, the page with the categories, a rotation. When the user has put
 * it away, it stays away.
 */
class EntryKeyboard(private var isWanted: Boolean) {

    /** The field to type into when no other one has been chosen. */
    val amountField = FocusRequester()

    /** Whether the user is in one of the fields. */
    var isInField = false
    private var isUp = false
    private var controller: SoftwareKeyboardController? = null

    /** Something is about to take the place of the form. If the keyboard is up now, it comes back afterwards. */
    fun stepAside() {
        if (isUp) isWanted = true
    }

    /** Makes room to look at the form. */
    fun putAway() {
        isWanted = false
        controller?.hide()
    }

    /** Belongs right behind the fields: only there they can be asked to take the focus. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun Effect() {
        val controller = LocalSoftwareKeyboardController.current
        SideEffect { this.controller = controller }
        val window = LocalWindowInfo.current
        val isVisible = WindowInsets.isImeVisible
        SideEffect { isUp = isVisible }
        LaunchedEffect(this) {
            // The keyboard only comes to a window that is in front, which is not yet so when the app has just been opened
            snapshotFlow { window.isWindowFocused }.collect { isInFront ->
                if (isWanted && !isInField) amountField.requestFocus()
                if (isWanted && isInFront) {
                    isWanted = false
                    controller?.show()
                }
            }
        }
        DisposableEffect(this) {
            onDispose {
                stepAside()
                isUp = false
                isInField = false
            }
        }
    }

    companion object {
        val Saver: Saver<EntryKeyboard, Boolean> = Saver(save = { it.isWanted || it.isUp }, restore = { EntryKeyboard(it) })
    }
}

/** [opens]: whether it comes up by itself, as it does for a new entry. */
@Composable
fun rememberEntryKeyboard(opens: Boolean): EntryKeyboard = rememberSaveable(saver = EntryKeyboard.Saver) { EntryKeyboard(opens) }
