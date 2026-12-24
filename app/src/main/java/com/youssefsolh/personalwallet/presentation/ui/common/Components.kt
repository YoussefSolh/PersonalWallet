package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.ui.HoldStartScreen
import kotlinx.coroutines.withTimeoutOrNull

/** Centered spinner for a screen or list that is still loading. At the start of the app the start screen stays instead. */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    HoldStartScreen()
    val label = stringResource(R.string.state_loading)
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = label })
    }
}

/** What a list shows when it has nothing in it, with an optional button for the next step. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .inTheMiddle(FORM_WIDTH)
            .padding(horizontal = 32.dp, vertical = if (isWindowLow()) 16.dp else 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StateIcon(icon)
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        action?.invoke()
    }
}

/** A failed load, with a way to try again when there is one. */
@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .inTheMiddle(FORM_WIDTH)
            .padding(horizontal = 32.dp, vertical = if (isWindowLow()) 16.dp else 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        StateIcon(Icons.Default.ErrorOutline, isError = true)
        Text(
            text = stringResource(R.string.state_error_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        }
    }
}

/** The symbol above the words of a screen that has only words to show: an empty, failed or locked one. */
@Composable
fun StateIcon(icon: ImageVector, isError: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    // The words matter more, and what can be done
    val isSmall = isWindowLow()
    Box(
        modifier = Modifier
            .size(if (isSmall) 48.dp else 88.dp)
            .background(if (isError) colors.errorContainer else colors.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(if (isSmall) 24.dp else 40.dp),
            tint = if (isError) colors.onErrorContainer else colors.onSecondaryContainer
        )
    }
}

/**
 * A name where there is no room to grow, such as that of a tab: one line, which gets smaller instead
 * of breaking in the middle of a word. It follows the phone's text size, but only up to a third more.
 */
@Composable
fun FixedPlaceLabel(text: String) {
    val density = LocalDensity.current
    val size = LocalTextStyle.current.fontSize
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Text(
            text = text,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = size * 0.6f, maxFontSize = size, stepSize = 0.5.sp)
        )
    }
}

/**
 * A button next to or below a more important one. Its words have the colour of everything that can be
 * tapped: in Material's grey it looks switched off.
 */
@Composable
fun QuietButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (isDestructive) colors.error else colors.primary),
        border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant),
        content = content
    )
}

/**
 * The title in a top bar. A long one, or one in large text, goes on in a second line, for which the
 * bar grows. Where there is little height it stays in one.
 */
@Composable
fun PageTitle(text: String) =
    Text(text = text, maxLines = if (isWindowLow()) 1 else 2, overflow = TextOverflow.Ellipsis)

/** The back arrow for a top bar. */
@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.action_back)
        )
    }
}

/**
 * The floating button that adds something to a list. Material hides the text of this kind
 * of button from screen readers and reads out the icon's description, so the icon has the label.
 */
@Composable
fun AddButton(label: String, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(Icons.Default.Add, contentDescription = label) },
        text = { Text(label) }
    )
}

/**
 * Says what is missing in a total because it has no exchange rate: the [names] of wallets or
 * currencies. Nothing is shown when there are none.
 */
@Composable
fun WithoutRateNote(
    names: List<String>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign: TextAlign? = null
) {
    if (names.isEmpty()) return
    Text(
        text = stringResource(R.string.without_rate_note, formatList(names)),
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        textAlign = textAlign
    )
}

/** A section title that screen readers announce as a heading. */
@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.semantics { heading() }
    )
}

/** For the small pictures at the start of a line. A share of the size, so that they look alike in every size. */
val PictureShape = RoundedCornerShape(percent = 33)

/** A category's emoji on its colour. The emoji is decoration; the name next to it is what gets read out. */
@Composable
fun CategoryAvatar(
    icon: String,
    colorHex: String?,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    // Sized in dp, and with a style of its own because the height of a line grows with the font
    // setting too: either would push the emoji out of its box
    val style = TextStyle(fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() })
    Surface(
        modifier = modifier.size(size),
        shape = PictureShape,
        color = parseColorOrNull(colorHex) ?: MaterialTheme.colorScheme.primaryContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = icon,
                style = style,
                modifier = Modifier.clearAndSetSemantics { }
            )
        }
    }
}

/** A "#RRGGBB" colour, or null when the text is not a colour (for example from an edited backup). */
fun parseColorOrNull(hex: String?): Color? = try {
    hex?.takeIf { it.isNotBlank() }?.let { Color(it.toColorInt()) }
} catch (e: IllegalArgumentException) {
    null
}

/**
 * Where the frame around all screens shows its messages, such as the one about an entry that was
 * saved from a form that is no longer there. Null where there is no frame, as in a picture test.
 */
val LocalFrameMessages = staticCompositionLocalOf<SnackbarHostState?> { null }

/**
 * Shows [message] in a snackbar. It counts as shown, and [onConsumed] is called, only once
 * the snackbar has gone: when the phone is turned or the app is locked meanwhile, it comes
 * back, together with its button. A newer message takes its place at once.
 *
 * With an [actionLabel] the snackbar has a button, such as "Undo", that calls [onAction], and stays
 * long enough to reach it. [actionKey] is what the button acts on; it tells two messages with the
 * same text apart.
 */
@Composable
fun SnackbarMessageEffect(
    message: UiText?,
    snackbarHostState: SnackbarHostState,
    onConsumed: () -> Unit,
    actionLabel: String? = null,
    actionKey: Any? = null,
    onAction: () -> Unit = {}
) {
    val context = LocalContext.current
    val frame = LocalFrameMessages.current
    LaunchedEffect(message, actionKey) {
        if (message == null) return@LaunchedEffect
        // Both are in the same place, and what the screen has to say is newer
        if (snackbarHostState !== frame) frame?.currentSnackbarData?.dismiss()
        val text = message.asString(context)
        val result = when {
            actionLabel == null -> snackbarHostState.showSnackbar(text)
            context.isReadOut -> withTimeoutOrNull(READ_OUT_MILLIS) {
                snackbarHostState.showSnackbar(text, actionLabel, withDismissAction = true, duration = SnackbarDuration.Indefinite)
            }
            else -> snackbarHostState.showSnackbar(text, actionLabel, duration = SnackbarDuration.Long)
        }
        if (result == SnackbarResult.ActionPerformed) onAction()
        onConsumed()
    }
}

/** Whether a screen reader is on, with which it takes longer to hear a message and to find its button. */
private val Context.isReadOut: Boolean
    get() = getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

/** Ten times as long as for others, and a little more. */
private const val READ_OUT_MILLIS = 120_000L

/** For a card that opens something. Without it a screen reader only says that it can be tapped. */
fun Modifier.asButton(): Modifier = semantics { role = Role.Button }
