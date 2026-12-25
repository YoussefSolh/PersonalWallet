package com.youssefsolh.personalwallet.presentation.guide

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import kotlin.math.roundToInt

/** One move of a tour as it is drawn. */
data class GuideBubble(
    val text: String,
    /** "Step 2 of 5" */
    val step: String? = null,
    val action: GuideAction,
    /** After it there is nothing more. */
    val isEnd: Boolean = false,
    /** "Not now" would do the same as the button that goes on. */
    val hasNotNow: Boolean = true,
    /** Tells one move from another, to ask for each anew what was read. */
    val key: Any = text
) {
    /** What only the user can do has no button that goes on. */
    @get:StringRes
    internal val goOn: Int?
        get() = when (action) {
            GuideAction.OPEN, GuideAction.SAVE -> null
            GuideAction.FILL, GuideAction.CHOOSE -> R.string.guide_next
            GuideAction.LOOK -> if (isEnd) R.string.guide_done else R.string.guide_next
            GuideAction.ASK -> R.string.guide_yes
        }
}

class GuideBubbleActions(val onGoOn: () -> Unit = {}, val onNotNow: () -> Unit = {}, val onEnd: () -> Unit = {})

/**
 * Darkens the page but for [target], which stays free to be tapped, and says beside it what to do. When there is no
 * room for both, the words come first and the target after them. [target] is in the coordinates of the window.
 */
@Composable
fun GuideOverlay(bubble: GuideBubble, target: Rect?, actions: GuideBubbleActions, modifier: Modifier = Modifier) {
    GuideLayer(modifier) { free, whole ->
        val density = LocalDensity.current
        val area = free.deflate(with(density) { MARGIN.roundToPx() })
        val hole = target?.translate(-whole.left, -whole.top)
            ?.let { IntRect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt()) }
            ?.takeIf { it.overlaps(free) }?.intersect(free)
        // The user may have come here by turning the phone, after having read it
        var hasRead by rememberSaveable(bubble.key) { mutableStateOf(false) }
        var sizes by remember(bubble, area.width, density) { mutableStateOf<BubbleSizes?>(null) }
        val measured = sizes
        if (measured == null) MeasuredBubble(bubble, area.width) { sizes = it }

        val gap = with(density) { GAP.roundToPx() }
        val place = if (hole != null && measured != null) bubblePlace(area, hole, measured, gap) else null
        val isSheet = hole == null || (place == null && !hasRead)

        Darkness(whole.size, hole.takeUnless { isSheet }, isFree = bubble.action != GuideAction.LOOK)
        // After what is on the page, which may want to hear of Back as well
        key(bubble.key, hole != null) { BackHandler(onBack = actions.onEnd) }

        if (measured != null) {
            when {
                isSheet -> Box(Modifier.placedIn(area), contentAlignment = Alignment.BottomCenter) {
                    val isFirst = hole != null
                    Bubble(
                        bubble = bubble,
                        actions = if (isFirst) GuideBubbleActions({ hasRead = true }, actions.onNotNow, actions.onEnd) else actions,
                        goOn = if (isFirst) R.string.guide_show_place else bubble.goOn,
                        modifier = Modifier.width(widthOf(measured.wide)),
                        inside = Modifier.verticalScroll(rememberScrollState())
                    )
                }

                place != null -> Bubble(
                    bubble = bubble,
                    actions = actions,
                    goOn = bubble.goOn,
                    modifier = Modifier.absoluteOffset { place.topLeft }.width(widthOf(place.size))
                )

                // It was read before. What is left are the ways on, at the side with more room
                else -> Box(
                    modifier = Modifier.placedIn(area),
                    contentAlignment = if (hole.top - area.top > area.bottom - hole.bottom) Alignment.TopCenter else Alignment.BottomCenter
                ) { OnlyButtons(bubble, actions) }
            }
        }
    }
}

@Composable
private fun widthOf(size: IntSize): Dp = with(LocalDensity.current) { size.width.toDp() }

@Composable
private fun Modifier.placedIn(area: IntRect): Modifier = with(LocalDensity.current) {
    absoluteOffset { area.topLeft }.size(area.width.toDp(), area.height.toDp())
}

/** The question after the first start, and what the tour says while the user is on another page: words without a place. */
@Composable
fun GuideSheet(
    title: String?,
    text: String,
    @StringRes yes: Int,
    onYes: () -> Unit,
    @StringRes no: Int,
    onNo: () -> Unit,
    /** Nothing else can be done before it is answered. */
    isQuestion: Boolean,
    modifier: Modifier = Modifier
) {
    GuideLayer(modifier) { free, whole ->
        val area = free.deflate(with(LocalDensity.current) { MARGIN.roundToPx() })
        if (isQuestion) {
            Darkness(whole.size, hole = null, isFree = false)
            BackHandler(onBack = onNo)
        }
        Box(Modifier.placedIn(area), contentAlignment = Alignment.BottomCenter) {
            BubbleSurface(Modifier.width(minOf(with(LocalDensity.current) { area.width.toDp() }, WIDEST))) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (title != null) {
                        Text(text = title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    Buttons(Modifier.fillMaxWidth()) {
                        TextButton(onClick = onNo) { Text(stringResource(no)) }
                        Button(onClick = onYes) { Text(stringResource(yes)) }
                    }
                }
            }
        }
    }
}

/** Over the whole window. [content] gets what the system's bars and the keyboard leave free, and where the layer itself is. */
@Composable
private fun GuideLayer(modifier: Modifier, content: @Composable (free: IntRect, whole: Rect) -> Unit) {
    // Known only after the first layout. Nothing of the tour is there before that
    var whole by remember { mutableStateOf<Rect?>(null) }
    Box(
        modifier = modifier
            .fillMaxSize()
            // Read out before the page
            .semantics {
                isTraversalGroup = true
                traversalIndex = -1f
            }
            .onGloballyPositioned { whole = it.boundsInRoot() },
        contentAlignment = AbsoluteAlignment.TopLeft
    ) {
        val size = whole ?: return@Box
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val insets = WindowInsets.safeDrawing
        val free = IntRect(
            left = insets.getLeft(density, direction),
            top = insets.getTop(density),
            right = size.width.roundToInt() - insets.getRight(density, direction),
            bottom = size.height.roundToInt() - insets.getBottom(density)
        )
        val least = with(density) { (MARGIN * 4).roundToPx() }
        if (free.width > least && free.height > least) content(free, size)
    }
}

/**
 * What lies over the page. Only the [hole] is left out, and only when it [isFree] do taps go through it. A screen
 * reader leaves out what is covered as a whole, so it finds what the tour speaks of and nothing else.
 */
@Composable
private fun Darkness(size: Size, hole: IntRect?, isFree: Boolean) {
    val edge = MaterialTheme.colorScheme.inversePrimary
    Canvas(modifier = Modifier.fillMaxSize()) {
        val path = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height))
        }
        if (hole != null) {
            val around = HOLE_MARGIN.toPx()
            val shape = RoundRect(
                Rect(hole.left - around, hole.top - around, hole.right + around, hole.bottom + around), CornerRadius(HOLE_CORNER.toPx())
            )
            path.addRoundRect(shape)
            drawPath(path, DARK)
            // Against a dark page the difference is small
            drawPath(Path().apply { addRoundRect(shape) }, edge, style = Stroke(HOLE_EDGE.toPx()))
        } else {
            drawPath(path, DARK)
        }
    }
    val right = size.width.roundToInt()
    val bottom = size.height.roundToInt()
    if (hole == null) {
        Cover(IntRect(0, 0, right, bottom))
    } else {
        Cover(IntRect(0, 0, right, hole.top))
        Cover(IntRect(0, hole.bottom, right, bottom))
        Cover(IntRect(0, hole.top, hole.left, hole.bottom))
        Cover(IntRect(hole.right, hole.top, right, hole.bottom))
        if (!isFree) Box(Modifier.placedIn(hole).catchTaps())
    }
}

/** Neither a finger nor a screen reader gets through it. Being a group makes it something that covers what lies below. */
@Composable
private fun Cover(part: IntRect) {
    if (part.width > 0 && part.height > 0) Box(Modifier.placedIn(part).catchTaps().semantics { selectableGroup() })
}

private fun Modifier.catchTaps(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent().changes.forEach { it.consume() }
    }
}

/** Finds out how high the bubble gets, at both widths. Nothing of it can be seen or heard. */
@Composable
private fun MeasuredBubble(bubble: GuideBubble, room: Int, onMeasured: (BubbleSizes) -> Unit) {
    val density = LocalDensity.current
    val wide = minOf(room, with(density) { WIDEST.roundToPx() })
    val narrow = minOf(room, with(density) { NARROW.roundToPx() })
    var sizes: BubbleSizes? = null
    Layout(
        content = { repeat(2) { Box { Bubble(bubble, GuideBubbleActions(), bubble.goOn) } } },
        // Told only when everything has its place: a change in the middle of that would be lost
        modifier = Modifier.clearAndSetSemantics { }.onGloballyPositioned { sizes?.let(onMeasured) }
    ) { measurables, _ ->
        val heights = listOf(wide, narrow).mapIndexed { index, width -> measurables[index].measure(Constraints.fixedWidth(width)).height }
        sizes = BubbleSizes(IntSize(wide, heights[0]), IntSize(narrow, heights[1]))
        layout(0, 0) { }
    }
}

@Composable
private fun Bubble(
    bubble: GuideBubble,
    actions: GuideBubbleActions,
    @StringRes goOn: Int?,
    modifier: Modifier = Modifier,
    /** For what is in it, to scroll it where it may be higher than the window. */
    inside: Modifier = Modifier
) {
    BubbleSurface(modifier) {
        Column(modifier = inside.fillMaxWidth()) {
            Row(modifier = Modifier.padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = bubble.step.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                CloseButton(actions.onEnd)
            }
            Text(
                text = bubble.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }
            )
            Buttons(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) { WaysOn(bubble, actions, goOn) }
        }
    }
}

@Composable
private fun OnlyButtons(bubble: GuideBubble, actions: GuideBubbleActions) = BubbleSurface {
    Buttons(Modifier.padding(horizontal = 8.dp)) {
        CloseButton(actions.onEnd)
        WaysOn(bubble, actions, bubble.goOn)
    }
}

@Composable
private fun WaysOn(bubble: GuideBubble, actions: GuideBubbleActions, @StringRes goOn: Int?) {
    if (bubble.hasNotNow) TextButton(onClick = actions.onNotNow) { Text(stringResource(R.string.guide_not_now)) }
    if (goOn != null) Button(onClick = actions.onGoOn) { Text(stringResource(goOn)) }
}

@Composable
private fun CloseButton(onClick: () -> Unit) = IconButton(onClick = onClick) {
    Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.guide_end))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Buttons(modifier: Modifier, content: @Composable () -> Unit) = FlowRow(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    itemVerticalAlignment = Alignment.CenterVertically
) { content() }

@Composable
private fun BubbleSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val name = stringResource(R.string.guide_pane)
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            // Screen readers say it when it appears, and then read what is in it
            .semantics { paneTitle = name },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        content = content
    )
}

private val DARK = Color.Black.copy(alpha = 0.6f)
private val MARGIN = 12.dp
private val GAP = 12.dp
private val HOLE_MARGIN = 4.dp
private val HOLE_CORNER = 12.dp
private val HOLE_EDGE = 2.dp
private val WIDEST = 420.dp
private val NARROW = 280.dp
