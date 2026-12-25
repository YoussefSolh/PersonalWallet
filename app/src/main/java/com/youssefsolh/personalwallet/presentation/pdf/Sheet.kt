package com.youssefsolh.personalwallet.presentation.pdf

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.youssefsolh.personalwallet.domain.pdf.Paper
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartScale
import com.youssefsolh.personalwallet.ui.theme.LightChartColors
import com.youssefsolh.personalwallet.ui.theme.LightColorScheme
import java.math.BigDecimal
import kotlin.math.ceil

private val dark = LightColorScheme.onSurface.toArgb()
private val quiet = LightColorScheme.onSurfaceVariant.toArgb()

/** What a text looks like. Sizes are in points. */
internal enum class Look(val size: Float, val color: Int, val isBold: Boolean = false) {
    TITLE(20f, dark, isBold = true),
    PERIOD(13f, dark),
    HEADING(13f, dark, isBold = true),
    FIGURE(16f, dark, isBold = true),
    TEXT(9f, dark),
    STRONG(9f, dark, isBold = true),
    QUIET(9f, quiet),
    NOTE(8f, quiet),
    COLUMN(8f, quiet, isBold = true),
    AXIS(7.5f, quiet)
}

/** [share] is how much of the width it gets, compared with the others. Amounts stand at the far end, one below the other. */
internal class Column(val heading: String, val share: Float = 1f, val isAmount: Boolean = false)

internal class Cell(
    val text: String,
    val look: Look = Look.TEXT,
    val mostLines: Int = 2,
    val indent: Int = 0,
    /** Smaller rather than broken or cut, as all amounts are. */
    val isWhole: Boolean = false
)

/** One of the numbers that matter most. */
internal class Figure(val label: String, val amount: String, val notes: List<String>)

/** What came in and went out during one step of the chart. */
internal class Bars(val label: String, val income: BigDecimal, val expense: BigDecimal)

/**
 * Pages that fill up from top to bottom. What does not fit any more goes to the next page, and there
 * a table begins with its headings again.
 *
 * A page is kept as the list of what is drawn on it. That takes little memory, stays text, and can be
 * drawn again into any canvas.
 */
internal class Sheet(private val paper: Paper, private val isRightToLeft: Boolean) {

    private val pages = ArrayList<Picture>()
    private var canvas: Canvas? = null
    private var y = MARGIN
    private val inside = paper.width - 2 * MARGIN
    private val bottom = paper.height - MARGIN - FOOTER_HEIGHT

    private val line = Paint().apply {
        color = LightColorScheme.outlineVariant.toArgb()
        strokeWidth = 0.5f
        style = Paint.Style.STROKE
        isAntiAlias = true
    }
    private val strongLine = Paint(line).apply { color = LightColorScheme.outline.toArgb() }

    private val paints = Look.entries.associateWith { look ->
        // Laid out for paper: no letter is moved to where a pixel of a screen would be
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            hinting = Paint.HINTING_OFF
            textSize = look.size
            color = look.color
            typeface = if (look.isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            // One sign for "fi" can't be found any more by who searches for the two letters
            fontFeatureSettings = "'liga' 0"
        }
    }

    val pageCount: Int get() = pages.size

    fun draw(canvas: Canvas, index: Int) {
        if (hasHeadings) endTable()
        finishPage()
        canvas.drawPicture(pages[index])
    }

    /** On its own, because only at the end it is known how many pages there are. */
    fun drawFooter(canvas: Canvas, text: String, page: String) {
        val number = layOut(page, Look.NOTE, inside / 3, isAtEnd = true)
        val top = paper.height - MARGIN - number.height
        val width = inside * 2 / 3 - GAP
        canvas.place(layOut(text, Look.NOTE, width), 0, width, top)
        canvas.place(number, inside - inside / 3, inside / 3, top)
    }

    // Pages

    private fun startPage(): Canvas {
        finishPage()
        val page = Picture()
        pages += page
        y = MARGIN
        return page.beginRecording(paper.width, paper.height).also { canvas = it }
    }

    private fun finishPage() {
        if (canvas == null) return
        pages.last().endRecording()
        canvas = null
    }

    /** The page on which there is room for this [height], and that is a new one if need be. */
    private fun pageFor(height: Int): Canvas = canvas?.takeIf { y + height <= bottom } ?: startPage()

    // Text

    private data class Key(val text: String, val look: Look, val width: Int, val isAtEnd: Boolean, val mostLines: Int, val fits: Boolean)

    /** Dates, categories and wallets stand in row after row. Laying them out takes most of the time. */
    private val layouts = LruCache<Key, StaticLayout>(KEPT_LAYOUTS)

    /** With [fits] the text gets smaller instead of being broken or cut: half an amount can be misread. */
    private fun layOut(text: String, look: Look, width: Int, isAtEnd: Boolean = false, mostLines: Int = 1, fits: Boolean = false): StaticLayout {
        val key = Key(text, look, width, isAtEnd, mostLines, fits)
        return layouts[key] ?: make(key).also { layouts.put(key, it) }
    }

    private fun make(key: Key): StaticLayout = with(key) {
        var paint = paints.getValue(look)
        if (fits) {
            val wanted = Layout.getDesiredWidth(text, paint)
            // A little less than there is, because letters don't shrink evenly
            if (wanted > width) paint = TextPaint(paint).apply { textSize *= width / wanted * 0.98f }
        }
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setTextDirection(if (isRightToLeft) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setAlignment(if (isAtEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(mostLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            // The letters of some scripts are higher than those of others
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setUseLineSpacingFromFallbacks(true) }
            .build()
    }

    /** [start] is counted from where reading begins, which is on the right in some languages. */
    private fun Canvas.place(layout: StaticLayout, start: Int, width: Int, top: Int) =
        withTranslation(left(start, width).toFloat(), top.toFloat()) { layout.draw(this) }

    private fun left(start: Int, width: Int): Int = if (isRightToLeft) paper.width - MARGIN - start - width else MARGIN + start

    fun text(text: String, look: Look, above: Int = 0, mostLines: Int = 5) {
        val layout = layOut(text, look, inside, mostLines = mostLines)
        val page = pageFor(above + layout.height)
        y += above
        page.place(layout, 0, inside, y)
        y += layout.height
    }

    /** Never the last thing on a page: there is room for at least [needed] below it. */
    fun heading(text: String, note: String? = null, needed: Int = ROOM_BELOW_HEADING) {
        val title = layOut(text, Look.HEADING, inside, mostLines = 2)
        val small = note?.let { layOut(it, Look.NOTE, inside, mostLines = 4) }
        val height = title.height + if (small == null) 0 else small.height + 2
        val page = pageFor(ABOVE_HEADING + height + needed)
        if (y > MARGIN) y += ABOVE_HEADING
        page.place(title, 0, inside, y)
        if (small != null) page.place(small, 0, inside, y + title.height + 2)
        y += height + 6
    }

    fun figures(figures: List<Figure>) {
        val width = (inside - GAP * (figures.size - 1)) / figures.size
        val room = width - 2 * PADDING
        val columns = figures.map { figure ->
            listOf(
                layOut(figure.label, Look.QUIET, room, mostLines = 2),
                layOut(figure.amount, Look.FIGURE, room, fits = true)
            ) + figure.notes.map { layOut(it, Look.NOTE, room, mostLines = 2) }
        }
        // The amounts are on one line, also when only one of the names needs two
        val labelHeight = columns.maxOf { it.first().height }
        val height = labelHeight + columns.maxOf { column -> column.drop(1).sumOf { it.height + 2 } } + 2 * PADDING
        val page = pageFor(height + 14)
        y += 14
        columns.forEachIndexed { index, column ->
            val start = index * (width + GAP)
            val left = left(start, width).toFloat()
            page.drawRoundRect(RectF(left, y.toFloat(), left + width, (y + height).toFloat()), 6f, 6f, line)
            var top = y + PADDING
            column.forEachIndexed { part, layout ->
                page.place(layout, start + PADDING, room, top)
                top += if (part == 0) labelHeight + 2 else layout.height + 2
            }
        }
        y += height
    }

    // Tables

    private class Place(val column: Column, val start: Int, val width: Int)

    private var table: List<Place> = emptyList()
    private var hasHeadings = false
    private var spaceAbove = 0

    /** The headings come with the first row, so they never stand alone at the end of a page. */
    fun table(columns: List<Column>, above: Int = 0) {
        val room = inside - GAP * (columns.size - 1)
        val shares = columns.sumOf { it.share.toDouble() }
        var start = 0
        table = columns.map { column ->
            // The last one reaches to the margin
            val width = if (column === columns.last()) inside - start else (room * column.share / shares).toInt()
            Place(column, start, width).also { start += width + GAP }
        }
        hasHeadings = false
        spaceAbove = above
    }

    /**
     * A row that is never broken in two. [more] are further lines of it that begin below the first one,
     * with null for the columns that have nothing there. One that is [isPart] belongs to the row above.
     * With [hasTotalNext] it stays together with the sum below it.
     */
    fun row(cells: List<Cell?>, more: List<List<Cell?>> = emptyList(), isPart: Boolean = false, hasTotalNext: Boolean = false) {
        val lines = (listOf(cells) + more).map { Line(it) }
        // Below the first line of only those columns that go on: a long description may stand next to all of them
        val steps = lines.mapIndexed { number, line ->
            if (number > 0 || more.isEmpty()) line.height else line.heightOf(lines[1].columns)
        }
        val height = maxOf(lines.first().height, steps.sum() + LINE_GAP * (steps.size - 1))
        val above = if (isPart) LINE_GAP else 2 * ROW_PADDING
        val headings = Line(table.map { Cell(it.column.heading, Look.COLUMN) }, isHeading = true)
        val needed = (if (hasHeadings) above else spaceAbove + headings.height + HEADING_GAP) + height + ROW_PADDING
        val below = if (hasTotalNext) height + 2 * ROW_PADDING else 0
        if (canvas == null || y + needed + below > bottom) {
            startPage()
            hasHeadings = false
            spaceAbove = 0
        }
        val page = checkNotNull(canvas)
        if (!hasHeadings) {
            y += spaceAbove
            headings.draw(page, y)
            y += headings.height + HEADING_GAP
            page.drawAcross(strongLine)
            y += ROW_PADDING
            hasHeadings = true
        } else if (isPart) {
            y += LINE_GAP
        } else {
            y += ROW_PADDING
            page.drawAcross(line)
            y += ROW_PADDING
        }
        var top = y
        lines.forEachIndexed { number, line ->
            line.draw(page, top)
            top += steps[number] + LINE_GAP
        }
        y += height
    }

    /** Texts next to each other, all standing on the same line, although the letters of some scripts are higher than others. */
    private inner class Line(private val cells: List<Cell?>, isHeading: Boolean = false) {
        private val layouts = cells.mapIndexed { index, cell -> cell?.let { layOut(it, table[index], isHeading) } }
        private val baseline = layouts.maxOf { it?.getLineBaseline(0) ?: 0 }

        val columns: List<Int> get() = layouts.indices.filter { layouts[it] != null }
        val height: Int = heightOf(columns)

        fun heightOf(columns: List<Int>): Int =
            columns.maxOfOrNull { index -> layouts[index]?.let { baseline - it.getLineBaseline(0) + it.height } ?: 0 } ?: 0

        fun draw(page: Canvas, top: Int) = layouts.forEachIndexed { index, layout ->
            val indent = cells[index]?.indent ?: 0
            if (layout != null) {
                page.place(layout, table[index].start + indent, table[index].width - indent, top + baseline - layout.getLineBaseline(0))
            }
        }
    }

    private fun layOut(cell: Cell, place: Place, isHeading: Boolean): StaticLayout {
        val isWhole = !isHeading && (place.column.isAmount || cell.isWhole)
        return layOut(
            cell.text, cell.look, place.width - cell.indent,
            isAtEnd = place.column.isAmount, mostLines = if (isWhole) 1 else cell.mostLines, fits = isWhole
        )
    }

    /** Whether the text needs no second line in this column. */
    fun isShort(text: String, column: Int): Boolean =
        Layout.getDesiredWidth(text, paints.getValue(Look.TEXT)) <= table[column].width

    private fun Canvas.drawAcross(paint: Paint) =
        drawLine(MARGIN.toFloat(), y.toFloat(), (paper.width - MARGIN).toFloat(), y.toFloat(), paint)

    fun endTable() {
        y += ROW_PADDING
        canvas?.drawAcross(line)
        y += 2
        hasHeadings = false
    }

    // The chart

    private val incomePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LightChartColors.income.toArgb() }
    private val expenseFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LightChartColors.expense.copy(alpha = 0.3f).toArgb() }
    private val expenseLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LightChartColors.expense.toArgb()
        style = Paint.Style.STROKE
        // Half of the line falls outside of the bar and is cut off
        strokeWidth = 2f
    }

    /** The same picture as on the reports page. The two kinds of bars can also be told apart on a print without colours. */
    fun chart(groups: List<Bars>, words: PdfWords, income: String, expenses: String) {
        val page = pageFor(CHART_HEIGHT)
        val start = legend(page, income, 0) { box -> page.drawRect(box, incomePaint) }
        legend(page, expenses, start + 16) { box -> page.drawHollow(Path().apply { addRect(box, Path.Direction.CW) }) }

        val ticks = ChartScale.ticks(groups.maxOf { maxOf(it.income, it.expense) })
        val top = ticks.last()
        val numbers = words.axis(ticks).map { layOut(it, Look.AXIS, AXIS_WIDTH, isAtEnd = true, fits = true) }
        val plotTop = y + 24f
        val plotBottom = (y + CHART_HEIGHT - 16).toFloat()
        val plotStart = AXIS_WIDTH + 6
        val plotWidth = inside - plotStart
        val plotLeft = left(plotStart, plotWidth).toFloat()
        ticks.forEachIndexed { index, tick ->
            val height = plotBottom - ChartScale.fraction(tick, top) * (plotBottom - plotTop)
            page.drawLine(plotLeft, height, plotLeft + plotWidth, height, if (index == 0) strongLine else line)
            page.place(numbers[index], 0, AXIS_WIDTH, (height - numbers[index].height / 2f).toInt())
        }

        val slot = plotWidth.toFloat() / groups.size
        val barWidth = minOf(MOST_BAR_WIDTH, slot * 0.35f)
        // A label that is wider than its place takes some of the next one's, which is then left out
        val widest = groups.maxOf { Layout.getDesiredWidth(it.label, paints.getValue(Look.AXIS)) }
        val every = ceil((widest + 4) / slot).toInt().coerceIn(1, groups.size)
        val labelWidth = minOf((slot * every).toInt(), plotWidth)
        groups.forEachIndexed { index, group ->
            val middle = if (isRightToLeft) plotLeft + plotWidth - (index + 0.5f) * slot else plotLeft + (index + 0.5f) * slot
            fun bar(amount: BigDecimal, isFirst: Boolean): Path? {
                val fraction = ChartScale.fraction(amount, top)
                if (fraction <= 0f) return null
                val left = if (isFirst != isRightToLeft) middle - barWidth - 0.5f else middle + 0.5f
                // Little is not nothing
                val height = maxOf(1f, fraction * (plotBottom - plotTop))
                val corner = minOf(2f, height)
                val corners = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
                return Path().apply { addRoundRect(RectF(left, plotBottom - height, left + barWidth, plotBottom), corners, Path.Direction.CW) }
            }
            bar(group.income, isFirst = true)?.let { page.drawPath(it, incomePaint) }
            bar(group.expense, isFirst = false)?.let { page.drawHollow(it) }
            if (index % every == 0) {
                val label = centred(group.label, labelWidth)
                val left = (middle - labelWidth / 2f).coerceIn(plotLeft - 8f, plotLeft + plotWidth - labelWidth + 8f)
                page.withTranslation(left, plotBottom + 4) { label.draw(this) }
            }
        }
        y += CHART_HEIGHT
    }

    private fun centred(text: String, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paints.getValue(Look.AXIS), width)
            .setTextDirection(if (isRightToLeft) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(1)
            .setIncludePad(false)
            .build()

    private fun Canvas.drawHollow(shape: Path) {
        drawPath(shape, expenseFill)
        withClip(shape) { drawPath(shape, expenseLine) }
    }

    /** Returns where it ends. */
    private fun legend(page: Canvas, text: String, start: Int, drawBox: (RectF) -> Unit): Int {
        val width = minOf(ceil(Layout.getDesiredWidth(text, paints.getValue(Look.NOTE))).toInt() + 1, inside / 2 - 40)
        val layout = layOut(text, Look.NOTE, width)
        val left = left(start, LEGEND_BOX).toFloat()
        val middle = y + layout.height / 2f
        drawBox(RectF(left, middle - LEGEND_BOX / 2f, left + LEGEND_BOX, middle + LEGEND_BOX / 2f))
        page.place(layout, start + LEGEND_BOX + 4, width, y)
        return start + LEGEND_BOX + 4 + width
    }

    companion object {
        const val CHART_HEIGHT = 160
        private const val MARGIN = 40
        private const val FOOTER_HEIGHT = 20
        private const val GAP = 10
        private const val PADDING = 8
        private const val ROW_PADDING = 3
        private const val LINE_GAP = 2
        private const val HEADING_GAP = 4
        private const val ABOVE_HEADING = 22
        private const val ROOM_BELOW_HEADING = 110
        private const val AXIS_WIDTH = 36
        private const val LEGEND_BOX = 7
        private const val MOST_BAR_WIDTH = 14f
        private const val KEPT_LAYOUTS = 300
    }
}
