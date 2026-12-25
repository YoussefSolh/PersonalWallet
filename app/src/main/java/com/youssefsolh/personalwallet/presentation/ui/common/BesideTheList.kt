package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/*
 * What screens need to know of a wide window, where a list stays on the screen beside what was opened from
 * it. The panes themselves are in presentation/navigation/Panes.kt. Without them all of this does nothing.
 */

/** The lines of the list that something can be opened from. */
class ListLines(
    /** The key of the line that is open beside the list. */
    private val open: String?,
    private val onTapped: (key: String?) -> Unit
) {
    fun isOpen(key: String): Boolean = key == open

    /** Notes which line [open] comes from. */
    fun tap(key: String, open: () -> Unit) {
        onTapped(key)
        open()
        // A line that opened a dialog has not opened a page
        onTapped(null)
    }
}

val LocalListLines = staticCompositionLocalOf<ListLines?> { null }

/** For the tap on a line: opens what [onClick] does, and remembers that it was the line with this [key]. */
@Composable
fun opening(key: String, onClick: () -> Unit): () -> Unit {
    val lines = LocalListLines.current ?: return onClick
    return { lines.tap(key, onClick) }
}

/** Marks the line as long as it is open beside the list: for the eye with a bar and another ground, and for screen readers. */
@Composable
fun Modifier.markedWhileOpen(key: String): Modifier {
    if (LocalListLines.current?.isOpen(key) != true) return this
    val color = MaterialTheme.colorScheme.primary
    return semantics { selected = true }
        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .drawWithContent {
            drawContent()
            val width = 4.dp.toPx()
            val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
            drawRect(color, topLeft = Offset(x, 0f), size = Size(width, size.height))
        }
}

/**
 * The form that is open beside a list. A tap in the list would take its place, so the form is asked first,
 * as it is before Back.
 */
class OpenForm {
    private val questions = mutableListOf<(onLeave: () -> Unit) -> Unit>()

    /** Goes on with [onLeave] at once, or when the user has said that what they entered may go. */
    fun leave(onLeave: () -> Unit) {
        val question = questions.lastOrNull()
        if (question == null) onLeave() else question(onLeave)
    }

    internal fun add(question: (onLeave: () -> Unit) -> Unit) {
        questions += question
    }

    internal fun remove(question: (onLeave: () -> Unit) -> Unit) {
        questions -= question
    }
}

val LocalOpenForm = staticCompositionLocalOf<OpenForm?> { null }

/** While it is [enabled], [question] decides whether something from the list may take the place of this page. */
@Composable
fun BeforeAnotherOpens(enabled: Boolean, question: (onLeave: () -> Unit) -> Unit) {
    val form = LocalOpenForm.current ?: return
    if (!enabled) return
    val current by rememberUpdatedState(question)
    DisposableEffect(form) {
        val asked: (() -> Unit) -> Unit = { onLeave -> current(onLeave) }
        form.add(asked)
        onDispose { form.remove(asked) }
    }
}
