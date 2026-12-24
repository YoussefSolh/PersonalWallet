package com.youssefsolh.personalwallet.presentation.people

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import com.youssefsolh.personalwallet.presentation.people.StatementLine.Kind
import com.youssefsolh.personalwallet.ui.theme.LightColorScheme
import kotlin.math.ceil

/**
 * Draws a statement as a picture. It looks the same whatever this phone is set to, because somebody
 * else gets it: dark letters on white, in a size that is easy to read in a messenger.
 */
object StatementPainter {

    /** The width of most phones, so that nothing has to be made larger or smaller. */
    private const val WIDTH = 1080
    private const val MARGIN = 72
    private const val INDENT = 36

    /** Between a text and its amount. */
    private const val GAP = 32

    /** An amount gets this much of the line at most. */
    private const val MOST_FOR_AMOUNT = 0.6f

    private class Look(val size: Float, val color: Int, val isBold: Boolean = false, val spaceAbove: Int, val indent: Int = 0)

    private val dark = LightColorScheme.onSurface.toArgb()
    private val quiet = LightColorScheme.onSurfaceVariant.toArgb()
    private val green = LightColorScheme.primary.toArgb()

    private fun lookOf(kind: Kind): Look = when (kind) {
        Kind.NAME -> Look(size = 64f, color = dark, isBold = true, spaceAbove = 0)
        Kind.DATE -> Look(size = 38f, color = quiet, spaceAbove = 4)
        Kind.TOTAL -> Look(size = 42f, color = dark, spaceAbove = 40)
        Kind.NOTE -> Look(size = 38f, color = quiet, spaceAbove = 4)
        Kind.HEADING -> Look(size = 46f, color = dark, isBold = true, spaceAbove = 88)
        Kind.DEBT -> Look(size = 42f, color = dark, spaceAbove = 28)
        Kind.DETAIL -> Look(size = 38f, color = quiet, spaceAbove = 8, indent = INDENT)
        Kind.RESULT -> Look(size = 38f, color = dark, isBold = true, spaceAbove = 8, indent = INDENT)
    }

    /** The amount of a total stands below its text, large enough to be seen first. */
    private val totalAmount = Look(size = 88f, color = green, isBold = true, spaceAbove = 0)

    /** A piece of text and its place in the picture. */
    private class Piece(val layout: StaticLayout, val left: Int, val top: Int)

    fun paint(lines: List<StatementLine>, isRightToLeft: Boolean): Bitmap {
        val pieces = mutableListOf<Piece>()
        val dividers = mutableListOf<Int>()
        var bottom = MARGIN
        for (line in lines) {
            val look = lookOf(line.kind)
            bottom += look.spaceAbove
            if (line.kind == Kind.HEADING) dividers += bottom - look.spaceAbove / 2
            val inside = WIDTH - 2 * MARGIN - look.indent
            // The side where the line begins has the indent
            val left = if (isRightToLeft) MARGIN else MARGIN + look.indent
            if (line.amount == null || line.kind == Kind.TOTAL) {
                val layouts = listOfNotNull(
                    layOut(line.text, paintFor(look), inside, isRightToLeft),
                    line.amount?.let { layOut(it, paintFor(totalAmount).fitting(it, inside), inside, isRightToLeft) }
                )
                for (layout in layouts) {
                    pieces += Piece(layout, left, bottom)
                    bottom += layout.height
                }
            } else {
                val paint = paintFor(look).fitting(line.amount, (inside * MOST_FOR_AMOUNT).toInt())
                val amountWidth = widthOf(line.amount, paint)
                val textWidth = inside - amountWidth - GAP
                // At the far end, so that all amounts are below each other
                val amount = layOut(line.amount, paint, amountWidth, isRightToLeft, Layout.Alignment.ALIGN_OPPOSITE)
                val text = layOut(line.text, paintFor(look), textWidth, isRightToLeft)
                pieces += Piece(amount, if (isRightToLeft) left else left + textWidth + GAP, bottom)
                pieces += Piece(text, if (isRightToLeft) left + amountWidth + GAP else left, bottom)
                bottom += maxOf(text.height, amount.height)
            }
        }
        val picture = createBitmap(WIDTH, bottom + MARGIN)
        val canvas = Canvas(picture)
        canvas.drawColor(Color.WHITE)
        val divider = Paint().apply {
            color = LightColorScheme.outlineVariant.toArgb()
            strokeWidth = 2f
        }
        dividers.forEach { canvas.drawLine(MARGIN.toFloat(), it.toFloat(), (WIDTH - MARGIN).toFloat(), it.toFloat(), divider) }
        for (piece in pieces) {
            canvas.save()
            canvas.translate(piece.left.toFloat(), piece.top.toFloat())
            piece.layout.draw(canvas)
            canvas.restore()
        }
        return picture
    }

    private fun paintFor(look: Look) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = look.size
        color = look.color
        typeface = if (look.isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        // Digits of one width, as on the screens
        fontFeatureSettings = "tnum"
    }

    private fun widthOf(text: String, paint: TextPaint): Int = ceil(Layout.getDesiredWidth(text, paint)).toInt() + 1

    /** An amount that is broken in two can be misread. A very long one gets smaller instead. */
    private fun TextPaint.fitting(amount: String, width: Int): TextPaint = apply {
        val wanted = Layout.getDesiredWidth(amount, this)
        // A little less than there is, because letters don't shrink evenly
        if (wanted > width) textSize *= width / wanted * 0.98f
    }

    private fun layOut(
        text: String,
        paint: TextPaint,
        width: Int,
        isRightToLeft: Boolean,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setTextDirection(if (isRightToLeft) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
        .setAlignment(alignment)
        .setLineSpacing(0f, 1.1f)
        .build()
}
