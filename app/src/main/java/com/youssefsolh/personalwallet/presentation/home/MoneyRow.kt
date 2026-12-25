package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** From this size of text on, two things next to each other get a line each. */
private const val LARGE_TEXT = 1.4f

/** Whether the user has set text so large that it needs another layout. */
@Composable
@ReadOnlyComposable
fun isTextLarge(): Boolean = LocalDensity.current.fontScale >= LARGE_TEXT

/**
 * One line of a list about money: a picture, what it is, and how much. Every line has the same
 * height, so that many fit on a screen and the amounts are below each other. When the text is
 * large, nothing is cut off, and the amount gets a line of its own.
 */
@Composable
fun MoneyRow(
    title: String,
    amount: String,
    /** The whole line as one sentence, for screen readers. They read nothing else of it. */
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    /** More than one where a line has something to explain. */
    subtitleLines: Int = 1,
    /** More below the title than the one line of a [subtitle]. The line is higher then. */
    details: (@Composable () -> Unit)? = null,
    amountColor: Color = MaterialTheme.colorScheme.onSurface,
    /** Something small below the amount. */
    note: String? = null,
    /** Small signs behind the title. */
    marks: List<ImageVector> = emptyList(),
    /** Whether it is chosen, in a list to choose several from. The line is a check box then. */
    isChosen: Boolean? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val isLarge = isTextLarge()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isChosen == null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier.toggleable(value = isChosen, role = Role.Checkbox) { onClick() }
                }
            )
            .semantics { contentDescription = description }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clearAndSetSemantics { },
            verticalAlignment = if (isLarge) Alignment.Top else Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isChosen != null) Checkbox(checked = isChosen, onCheckedChange = null, modifier = Modifier.padding(8.dp))
            leading?.invoke()
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (isLarge) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    marks.forEach { mark ->
                        Icon(
                            imageVector = mark,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!subtitle.isNullOrEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (isLarge) Int.MAX_VALUE else subtitleLines,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                details?.invoke()
                if (isLarge) Amount(amount, amountColor, note, Alignment.Start)
            }
            if (!isLarge) Amount(amount, amountColor, note, Alignment.End)
        }
    }
}

@Composable
private fun Amount(amount: String, color: Color, note: String?, alignment: Alignment.Horizontal) {
    Column(horizontalAlignment = alignment) {
        Text(
            text = amount,
            style = MaterialTheme.typography.titleMedium,
            color = color
        )
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
