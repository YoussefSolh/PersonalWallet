package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp

/**
 * An amount in large type on one line. When it is too long for the line, or the user has set large
 * text, it gets smaller until it fits: a number that is cut or broken in two can be misread.
 */
@Composable
fun FittingText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    BoxWithConstraints(modifier = modifier) {
        val measurer = rememberTextMeasurer()
        val fitting = remember(text, style, constraints.maxWidth, measurer) {
            generateSequence(style) { it.copy(fontSize = it.fontSize * STEP, lineHeight = it.lineHeight * STEP) }
                .first { size ->
                    size.fontSize <= SMALLEST ||
                        measurer.measure(text, size, softWrap = false, maxLines = 1).size.width <= constraints.maxWidth
                }
        }
        Text(text = text, style = fitting, color = color, softWrap = false, maxLines = 1)
    }
}

private const val STEP = 0.92f
private val SMALLEST = 12.sp
