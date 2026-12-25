package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * Whoever taps "Save" and sees nothing happen thinks that the app hangs, when the field that is
 * missing something is out of sight. So the first one of them comes into view.
 */
@Stable
class FormProblems {
    /** Goes up with each try to save. */
    internal var attempts by mutableIntStateOf(0)
        private set
    private var isLooking = false

    fun onTryToSave() {
        attempts++
        isLooking = true
    }

    /** The fields ask from top to bottom, so only the first one that has a problem is told to show it. */
    internal fun isFirst(): Boolean = isLooking.also { isLooking = false }
}

/** Null outside a form. */
val LocalFormProblems = staticCompositionLocalOf<FormProblems?> { null }

/** For a field in which something can be wrong. */
@Composable
internal fun Modifier.showsProblem(error: UiText?): Modifier {
    val problems = LocalFormProblems.current ?: return this
    val inView = remember { BringIntoViewRequester() }
    LaunchedEffect(error, problems.attempts) {
        if (error != null && problems.isFirst()) inView.bringIntoView()
    }
    return bringIntoViewRequester(inView)
}
