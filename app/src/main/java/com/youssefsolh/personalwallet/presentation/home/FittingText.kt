package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/**
 * An amount in large type on one line. When it is too long for the line, or the user has set large
 * text, it gets smaller until it fits: a number that is cut or broken in two can be misread. So can
 * a title of one long word.
 */
@Composable
fun FittingText(text: String, style: TextStyle) = Text(
    text = text,
    style = style,
    maxLines = 1,
    softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize, stepSize = 1.sp)
)
