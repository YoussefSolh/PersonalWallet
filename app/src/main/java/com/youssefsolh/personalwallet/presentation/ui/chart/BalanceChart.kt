package com.youssefsolh.personalwallet.presentation.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.math.max

/** One point of the line: the short text under it and how much there is. */
@Immutable
data class ChartPoint(val label: String, val value: BigDecimal)

private val LineWidth = 2.dp
private val DotRadius = 4.dp

/**
 * How much there will be, as a line from today on. It is dashed, because nobody knows the days to come; only the first
 * point is certain. The [marked] one has a ring around it. Works like [IncomeExpenseChart]: a tap selects the point
 * above or below it, and a screen reader hears the [description], so offer the numbers as a table as well.
 *
 * What [isPast] leads up to today: the line is solid, and the last point is the one with the dot.
 */
@Composable
fun BalanceChart(
    points: List<ChartPoint>,
    marked: Int?,
    selectedIndex: Int?,
    onSelectedIndexChange: (Int?) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    isPast: Boolean = false
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainerHighest
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val zeroColor = MaterialTheme.colorScheme.outline
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val ticks = remember(points) {
        ChartScale.ticksBetween(points.minOfOrNull { it.value } ?: BigDecimal.ZERO, points.maxOfOrNull { it.value } ?: BigDecimal.ZERO)
    }
    val bottom = ticks.first()
    val top = ticks.last()
    val magnitude = ChartScale.magnitudeFor(
        largest = maxOf(top, bottom.negate()),
        inTenThousands = booleanResource(R.bool.chart_counts_in_ten_thousands),
        inLakhs = booleanResource(R.bool.chart_counts_in_lakhs)
    )
    val tickLabels = ticks.map { axisLabel(it, magnitude) }
    val tickLayouts = remember(tickLabels, labelStyle, textMeasurer) { tickLabels.map { textMeasurer.measure(it, labelStyle) } }
    val pointLayouts = remember(points, labelStyle, textMeasurer) { points.map { textMeasurer.measure(it.label, labelStyle) } }
    val gutter = tickLayouts.maxOf { it.size.width } + with(LocalDensity.current) { AxisGap.toPx() }

    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelectedIndexChange by rememberUpdatedState(onSelectedIndexChange)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(ChartHeight)
            .semantics { contentDescription = description }
            .pointerInput(points.size, gutter, rtl) {
                detectTapGestures { position ->
                    val index = groupIndexAt(position.x, size.width.toFloat(), gutter, points.size, rtl)
                    currentOnSelectedIndexChange(if (index == currentSelectedIndex) null else index)
                }
            }
    ) {
        val labelHeight = pointLayouts.maxOfOrNull { it.size.height } ?: 0
        // Half a line at both ends, so that the outer numbers are not cut off and stay clear of the names below
        val halfLine = tickLayouts.last().size.height / 2f
        val plotBottom = size.height - labelHeight - LabelGap.toPx() - (if (bottom.signum() < 0) halfLine else 0f)
        val plotLeft = if (rtl) 0f else gutter
        val plotRight = if (rtl) size.width - gutter else size.width
        val plotHeight = plotBottom - halfLine
        val plotWidth = plotRight - plotLeft
        if (plotHeight <= 0f || plotWidth <= 0f || points.isEmpty()) return@Canvas

        fun y(value: BigDecimal) = plotBottom - ChartScale.fractionBetween(value, bottom, top) * plotHeight
        val slotWidth = plotWidth / points.size
        // The earliest is where reading starts: on the right in right-to-left languages
        fun x(index: Int) = (index + 0.5f).let { if (rtl) plotRight - it * slotWidth else plotLeft + it * slotWidth }

        val hairline = 1.dp.toPx()
        ticks.forEachIndexed { index, tick ->
            val lineY = y(tick)
            drawLine(
                color = if (tick.signum() == 0) zeroColor else gridColor,
                start = Offset(plotLeft, lineY), end = Offset(plotRight, lineY), strokeWidth = hairline
            )
            val layout = tickLayouts[index]
            val labelX = if (rtl) plotRight + AxisGap.toPx() else gutter - AxisGap.toPx() - layout.size.width
            drawText(textLayoutResult = layout, topLeft = Offset(labelX, lineY - layout.size.height / 2f))
        }

        val selected = selectedIndex?.takeIf { it in points.indices }
        selected?.let { drawLine(zeroColor, Offset(x(it), halfLine), Offset(x(it), plotBottom), hairline) }

        val line = Path().apply {
            points.forEachIndexed { index, point -> if (index == 0) moveTo(x(index), y(point.value)) else lineTo(x(index), y(point.value)) }
        }
        val dash = LineWidth.toPx() * 3
        drawPath(
            path = line,
            color = lineColor,
            style = Stroke(
                width = LineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round,
                pathEffect = if (isPast) null else PathEffect.dashPathEffect(floatArrayOf(dash, dash))
            )
        )
        val today = if (isPast) points.lastIndex else 0
        points.forEachIndexed { index, point ->
            val centre = Offset(x(index), y(point.value))
            when (index) {
                today, selected -> {
                    // The surface around it keeps it apart from the line
                    drawCircle(surface, DotRadius.toPx() + LineWidth.toPx(), centre)
                    drawCircle(lineColor, DotRadius.toPx(), centre)
                }
                marked -> {
                    drawCircle(surface, DotRadius.toPx() + LineWidth.toPx(), centre)
                    drawCircle(lineColor, DotRadius.toPx(), centre, style = Stroke(LineWidth.toPx()))
                }
            }
        }

        val widestLabel = pointLayouts.maxOf { it.size.width }
        val labelEvery = ceil((widestLabel + LabelSpacing.toPx()) / slotWidth).toInt().coerceAtLeast(1)
        points.indices.filter { it % labelEvery == 0 }.forEach { index ->
            val layout = pointLayouts[index]
            val labelX = (x(index) - layout.size.width / 2f).coerceIn(plotLeft, max(plotLeft, plotRight - layout.size.width))
            drawText(textLayoutResult = layout, topLeft = Offset(labelX, size.height - labelHeight))
        }
    }
}
