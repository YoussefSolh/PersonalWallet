package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** For fields: the eye takes in a form as a whole. */
val FORM_WIDTH = 560.dp

/** For texts, cards and settings: no line so long that the eye loses the way back to the next one. */
val PAGE_WIDTH = 640.dp

/**
 * Keeps what is wider than [width] in the middle of the window. Behind the modifier that scrolls,
 * the page can still be scrolled anywhere on the screen.
 */
fun Modifier.inTheMiddle(width: Dp = PAGE_WIDTH): Modifier = wrapContentWidth().widthIn(max = width).fillMaxWidth()

/**
 * A list that can be scrolled anywhere on the screen, while its lines stay in the middle of a wide
 * window: a line that is too long makes the eye lose the way from a name to its amount.
 */
@Composable
fun PageList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.() -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val side = ((maxWidth - PAGE_WIDTH) / 2).coerceAtLeast(0.dp)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = contentPadding + PaddingValues(horizontal = side),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

private val LOW_WINDOW = 480.dp

/** A phone held sideways, or half of a split screen: the keyboard takes most of what there is. */
@Composable
@ReadOnlyComposable
fun isWindowLow(): Boolean = LocalWindowInfo.current.containerDpSize.height < LOW_WINDOW
