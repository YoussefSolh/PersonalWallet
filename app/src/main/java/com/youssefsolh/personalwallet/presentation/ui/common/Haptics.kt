package com.youssefsolh.personalwallet.presentation.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

private val TICK =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK

/** A light tick in the hand when something was saved or deleted. Android leaves it out for whoever has switched off such feedback. */
fun View.confirmTick() {
    performHapticFeedback(TICK)
}
