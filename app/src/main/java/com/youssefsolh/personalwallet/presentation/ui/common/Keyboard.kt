package com.youssefsolh.personalwallet.presentation.ui.common

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat

/**
 * Esc on a real keyboard, for the window this is in. Dialogs and menus close with it by themselves,
 * so it gets here only when none is open.
 */
@Composable
fun OnEscape(onEscape: () -> Unit) {
    val view = LocalView.current
    val currentOnEscape by rememberUpdatedState(onEscape)
    DisposableEffect(view) {
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
            val isEscape = event.keyCode == KeyEvent.KEYCODE_ESCAPE
            if (isEscape && event.action == KeyEvent.ACTION_UP && !event.isCanceled) currentOnEscape()
            isEscape
        }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
}
