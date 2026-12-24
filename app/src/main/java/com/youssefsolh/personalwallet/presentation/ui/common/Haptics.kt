package com.youssefsolh.personalwallet.presentation.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

private val TICK =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK

/** A light tick in the hand when something was saved or deleted. Android leaves it out for whoever has switched off such feedback. */
fun View.confirmTick() {
    performHapticFeedback(TICK)
}

/**
 * Gives the tick when [stored] is another than a moment ago: one category less, one payment more, a
 * corrected name. It is null while nobody knows it yet.
 */
@Composable
fun TickWhenChanged(stored: Any?) {
    val view = LocalView.current
    val before = remember { mutableStateOf(stored) }
    LaunchedEffect(stored) {
        if (before.value != null && stored != null && stored != before.value) view.confirmTick()
        before.value = stored
    }
}
