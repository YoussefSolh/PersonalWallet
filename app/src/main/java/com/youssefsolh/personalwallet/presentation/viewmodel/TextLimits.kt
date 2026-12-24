package com.youssefsolh.personalwallet.presentation.viewmodel

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText

/**
 * What a form says when more was typed or pasted into a field than there is room for. The field
 * keeps the beginning (see cutTo), and nobody should find out later that the end is missing.
 */
internal fun lengthError(text: String, limit: Int): UiText? =
    if (text.length > limit) uiText(R.string.error_text_too_long, limit) else null
