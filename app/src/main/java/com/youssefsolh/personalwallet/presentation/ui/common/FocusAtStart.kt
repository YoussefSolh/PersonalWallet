package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * Puts the cursor into a field when its window opens, once. To be called inside the window: one that has only just been
 * made can't take the cursor yet, and then the keyboard would stay away.
 */
@Composable
fun FocusAtStart(field: FocusRequester, isWanted: Boolean = true) {
    val isWindowReady = LocalWindowInfo.current.isWindowFocused
    var isDone by remember { mutableStateOf(false) }
    LaunchedEffect(isWindowReady) {
        if (isWindowReady && isWanted && !isDone) {
            isDone = true
            field.requestFocus()
        }
    }
}
