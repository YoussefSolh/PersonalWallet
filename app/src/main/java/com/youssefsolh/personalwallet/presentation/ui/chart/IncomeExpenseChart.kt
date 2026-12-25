package com.youssefsolh.personalwallet.presentation.ui.chart

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.formatNumber
import com.youssefsolh.personalwallet.presentation.ui.common.unlessHidden
import com.youssefsolh.personalwallet.ui.theme.chartColors
import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** One pair of bars: what came in and what went out during one step of the period. */
@Immutable
data class ChartGroup(
    /** The short text under the pair, such as "Mon" or "Mar 2". */
    val label: String,
    val income: BigDecimal,
    val expense: BigDecimal
)

internal val ChartHeight = 200.dp
private val MaxBarWidth = 16.dp
private val MinBarHeight = 2.dp
private val BarGap = 2.dp
private val BarCorner = 4.dp
private val BarOutline = 1.5.dp
private const val HOLLOW_ALPHA = 0.3f
internal val AxisGap = 8.dp
internal val LabelGap = 6.dp
internal val LabelSpacing = 6.dp

/**
 * Income and spending side by side for each step of a period, on one value axis.
 *
 * Tapping a pair of bars selects it, so the screen can show its exact amounts; tapping
 * it again, or beside the plot, clears the selection. A screen reader gets the chart as
 * one item, read out as [description]: offer the same numbers as a table next to it.
 */
@Composable
fun IncomeExpenseChart(
    groups: List<ChartGroup>,
    selectedIndex: Int?,
    onSelectedIndexChange: (Int?) -> Unit,
    description: String,
    modifier: Modifier = Modifier
) {
    val barColors = MaterialTheme.chartColors
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val baselineColor = MaterialTheme.colorScheme.outline
    val highlightColor = MaterialTheme.colorScheme.secondaryContainer
    // Axis text is in the theme's text colour: the bars carry the colour, not the words
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val largest = groups.maxOfOrNull { maxOf(it.income, it.expense) } ?: BigDecimal.ZERO
    val ticks = remember(largest) { ChartScale.ticks(largest) }
    val top = ticks.last()
    val magnitude = ChartScale.magnitudeFor(
        largest = top,
        inTenThousands = booleanResource(R.bool.chart_counts_in_ten_thousands),
        inLakhs = booleanResource(R.bool.chart_counts_in_lakhs)
    )
    val tickLabels = ticks.map { axisLabel(it, magnitude) }
    val tickLayouts = remember(tickLabels, labelStyle, textMeasurer) {
        tickLabels.map { textMeasurer.measure(it, labelStyle) }
    }
    val groupLayouts = remember(groups, labelStyle, textMeasurer) {
        groups.map { textMeasurer.measure(it.label, labelStyle) }
    }
    // Room beside the plot for the widest number on the value axis
    val gutter = tickLayouts.maxOf { it.size.width } + with(LocalDensity.current) { AxisGap.toPx() }

    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelectedIndexChange by rememberUpdatedState(onSelectedIndexChange)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(ChartHeight)
            .semantics { contentDescription = description }
            .pointerInput(groups.size, gutter, rtl) {
                detectTapGestures { position ->
                    // The whole column of a pair is its target, which is easier to hit than a bar
                    val index = groupIndexAt(position.x, size.width.toFloat(), gutter, groups.size, rtl)
                    currentOnSelectedIndexChange(if (index == currentSelectedIndex) null else index)
                }
            }
    ) {
        val labelHeight = groupLayouts.maxOfOrNull { it.size.height } ?: 0
        // Half a line above the plot, so the top number is not cut off
        val plotTop = tickLayouts.last().size.height / 2f
        val plotBottom = size.height - labelHeight - LabelGap.toPx()
        val plotLeft = if (rtl) 0f else gutter
        val plotRight = if (rtl) size.width - gutter else size.width
        val plotHeight = plotBottom - plotTop
        val plotWidth = plotRight - plotLeft
        if (plotHeight <= 0f || plotWidth <= 0f) return@Canvas

        val slotWidth = plotWidth / max(groups.size, 1)
        // The first step of the period is where reading starts: on the right in right-to-left languages
        fun slotLeft(index: Int) = if (rtl) plotRight - (index + 1) * slotWidth else plotLeft + index * slotWidth

        selectedIndex?.takeIf { it in groups.indices }?.let { index ->
            drawRoundRect(
                color = highlightColor,
                topLeft = Offset(slotLeft(index), plotTop),
                size = Size(slotWidth, plotHeight),
                cornerRadius = CornerRadius(BarCorner.toPx(), BarCorner.toPx())
            )
        }

        val hairline = 1.dp.toPx()
        ticks.forEachIndexed { index, tick ->
            val y = plotBottom - ChartScale.fraction(tick, top) * plotHeight
            if (index > 0) {
                drawLine(color = gridColor, start = Offset(plotLeft, y), end = Offset(plotRight, y), strokeWidth = hairline)
            }
            val layout = tickLayouts[index]
            val x = if (rtl) plotRight + AxisGap.toPx() else gutter - AxisGap.toPx() - layout.size.width
            drawText(textLayoutResult = layout, topLeft = Offset(x, y - layout.size.height / 2f))
        }

        val gap = BarGap.toPx()
        val barWidth = min(MaxBarWidth.toPx(), (slotWidth * 0.7f - gap) / 2f).coerceAtLeast(1f)
        val pairWidth = barWidth * 2 + gap
        groups.forEachIndexed { index, group ->
            val pairLeft = slotLeft(index) + (slotWidth - pairWidth) / 2f
            // Income comes first in reading order
            val incomeLeft = if (rtl) pairLeft + barWidth + gap else pairLeft
            val expenseLeft = if (rtl) pairLeft else pairLeft + barWidth + gap
            drawBar(incomeLeft, barWidth, ChartScale.fraction(group.income, top), plotBottom, plotHeight, barColors.income)
            drawBar(expenseLeft, barWidth, ChartScale.fraction(group.expense, top), plotBottom, plotHeight, barColors.expense, hollow = true)
        }

        // Drawn after the bars, so they stand on the line
        drawLine(color = baselineColor, start = Offset(plotLeft, plotBottom), end = Offset(plotRight, plotBottom), strokeWidth = hairline)

        // With many steps the labels would run into each other: name every second or third one
        val widestLabel = groupLayouts.maxOfOrNull { it.size.width } ?: 0
        val labelEvery = ceil((widestLabel + LabelSpacing.toPx()) / slotWidth).toInt().coerceAtLeast(1)
        groups.indices.forEach { index ->
            if (index % labelEvery == 0) {
                val layout = groupLayouts[index]
                val centre = slotLeft(index) + slotWidth / 2f
                val x = (centre - layout.size.width / 2f).coerceIn(plotLeft, max(plotLeft, plotRight - layout.size.width))
                drawText(textLayoutResult = layout, topLeft = Offset(x, plotBottom + LabelGap.toPx()))
            }
        }
    }
}

/** A bar standing on [baseline]: square at the bottom, rounded at the end that shows the value. */
private fun DrawScope.drawBar(
    left: Float,
    width: Float,
    fraction: Float,
    baseline: Float,
    plotHeight: Float,
    color: Color,
    hollow: Boolean = false
) {
    if (fraction <= 0f) return
    // A small amount keeps a sliver, so "a little" does not look like "nothing"
    val height = max(fraction * plotHeight, MinBarHeight.toPx())
    val radius = min(BarCorner.toPx(), min(width / 2f, height))
    val corner = CornerRadius(radius, radius)
    val bar = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(left, baseline - height, left + width, baseline),
                topLeft = corner,
                topRight = corner
            )
        )
    }
    if (!hollow) {
        drawPath(path = bar, color = color)
        return
    }
    // Outlined, so that the two kinds of bars can be told apart without their colours
    drawPath(path = bar, color = color, alpha = HOLLOW_ALPHA)
    clipPath(bar) {
        // Half of the line falls outside of the bar and is cut off
        drawPath(path = bar, color = color, style = Stroke(width = BarOutline.toPx() * 2))
    }
}

/**
 * Which pair of bars a tap at [x] lands on, or null when it is beside the plot. The value
 * axis takes [gutter] at the start of the chart's [width]: on the left, or on the right
 * when [rtl].
 */
internal fun groupIndexAt(x: Float, width: Float, gutter: Float, count: Int, rtl: Boolean): Int? {
    val plotWidth = width - gutter
    if (count <= 0 || plotWidth <= 0f) return null
    val fromPlotLeft = x - (if (rtl) 0f else gutter)
    if (fromPlotLeft < 0f || fromPlotLeft >= plotWidth) return null
    val slot = (fromPlotLeft / (plotWidth / count)).toInt().coerceIn(0, count - 1)
    return if (rtl) count - 1 - slot else slot
}

/** A number on the value axis, shortened to thousands, millions or billions on a large axis. */
@Composable
internal fun axisLabel(value: BigDecimal, magnitude: ChartScale.Magnitude): String = unlessHidden {
    if (value.signum() == 0) return formatNumber(BigDecimal.ZERO)
    val number = formatNumber(ChartScale.inMagnitude(value, magnitude))
    magnitude.labelRes()?.let { stringResource(it, number) } ?: number
}

/** The text that says what a number on the axis is counted in, or null when it says so itself. */
@StringRes
internal fun ChartScale.Magnitude.labelRes(): Int? = when (this) {
    ChartScale.Magnitude.ONES -> null
    ChartScale.Magnitude.THOUSANDS -> R.string.chart_axis_thousands
    ChartScale.Magnitude.TEN_THOUSANDS -> R.string.chart_axis_ten_thousands
    ChartScale.Magnitude.MILLIONS, ChartScale.Magnitude.LAKHS -> R.string.chart_axis_millions
    ChartScale.Magnitude.HUNDRED_MILLIONS -> R.string.chart_axis_hundred_millions
    ChartScale.Magnitude.BILLIONS, ChartScale.Magnitude.CRORES -> R.string.chart_axis_billions
}

/** The dot that ties a name in a legend to the bars of its colour. [hollow] for the outlined ones. */
@Composable
fun LegendDot(color: Color, modifier: Modifier = Modifier, hollow: Boolean = false) {
    Box(
        modifier = modifier
            .size(10.dp)
            .background(color = if (hollow) color.copy(alpha = HOLLOW_ALPHA) else color, shape = CircleShape)
            .border(width = BarOutline, color = color, shape = CircleShape)
    )
}
