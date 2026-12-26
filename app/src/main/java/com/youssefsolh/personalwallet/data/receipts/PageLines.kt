package com.youssefsolh.personalwallet.data.receipts

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A straight strip of the picture with a few words on it. */
internal class Strip(
    private val slope: Float,
    private val offset: Float,
    private val from: Float,
    private val to: Float,
    private val above: Float,
    private val below: Float
) {
    /** The strip as a picture of its own with [height] rows. */
    fun cutFrom(picture: GreyPicture, height: Int): GreyPicture? {
        val scale = (above + below) / height
        val width = ((to - from) / scale).toInt()
        if (width < height / 3 || width > WIDEST) return null
        // When it becomes smaller, several points make up a pixel
        val points = max(1, scale.roundToInt())
        val pixels = ByteArray(width * height)
        for (row in 0 until height) {
            for (column in 0 until width) {
                var sum = 0f
                for (inY in 0 until points) {
                    for (inX in 0 until points) {
                        val x = from + (column + (inX + 0.5f) / points) * scale - 0.5f
                        val y = slope * x + offset - above + (row + (inY + 0.5f) / points) * scale - 0.5f
                        sum += picture.at(x, y)
                    }
                }
                pixels[row * width + column] = (sum / (points * points)).roundToInt().toByte()
            }
        }
        return GreyPicture(width, height, pixels)
    }

    private companion object {
        const val WIDEST = 4_000
    }
}

/**
 * Finds the lines of print on the photo of a receipt, which may lie a little crooked, in uneven light, on a table. A
 * line is cut where it has a wide gap, because a network that reads lines makes things up in one.
 */
internal class PageLines(private val picture: GreyPicture) {
    private val width = picture.width
    private val height = picture.height

    /** The size of the letters, or 0 when there are none. */
    var letterHeight = 0f
        private set

    /** A connected piece of ink: a letter, a part of one, or something else. */
    private class Piece(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val middleX get() = (left + right) / 2f
        val middleY get() = (top + bottom) / 2f
        val height get() = bottom - top + 1
        val width get() = right - left + 1
    }

    private class Line(val slope: Float, val offset: Float, val above: Float, val below: Float, pieces: List<Piece>) {
        val spans: MutableList<Pair<Int, Int>> = pieces.mapTo(mutableListOf()) { it.left to it.right }
        var from = spans.minOf { it.first }
        var to = spans.maxOf { it.second }
    }

    /** From top to bottom, and each from left to right. [mayGoOn] is asked now and then. */
    fun find(mayGoOn: () -> Unit = {}): List<List<Strip>> {
        val pieces = piecesOf(inkOf(mayGoOn), mayGoOn)
        val heights = pieces.map { it.height }.filter { it >= SMALLEST_LETTER }.sorted()
        if (heights.size < FEWEST_LETTERS) return emptyList()
        val size = heights[heights.size / 2].toFloat()
        letterHeight = size
        val usual = pieces.filter { it.height <= size * 2.6f && it.width <= size * 14 }
        val (letters, marks) = usual.partition { it.height >= size * 0.55f }
        val slope = slopeOf(letters)
        val lines = chain(letters.sortedBy { it.middleX }, slope, size).filter { it.size > 1 }.map { straighten(it, slope, size) }
        // Points, commas and the dots of Arabic letters
        for (mark in marks) {
            for (line in lines) {
                val middle = line.slope * mark.middleX + line.offset
                val isNear = mark.bottom < middle + size && mark.top > middle - size * 1.2f && mark.middleX > line.from - size * 3 && mark.middleX < line.to + size * 3
                if (isNear) {
                    line.from = min(line.from, mark.left)
                    line.to = max(line.to, mark.right)
                    if (mark.width > 2) line.spans += mark.left to mark.right
                }
            }
        }
        return lines.sortedBy { it.slope * width / 2 + it.offset }.map { it.strips(size) }.filter { it.isNotEmpty() }
    }

    /** 1 where a pixel is clearly darker than what is around it. */
    private fun inkOf(mayGoOn: () -> Unit): ByteArray {
        // How much darker, for all pixels at once, says what is clear on this photo: a pale receipt has weak letters
        val counts = IntArray(256)
        forEachDifference(mayGoOn) { _, difference -> if (difference > 0) counts[min(255, difference.toInt())]++ }
        val all = counts.sum()
        var darkest = 255
        var seen = 0
        while (darkest > 0 && seen < all * 0.04f) seen += counts[darkest--]
        val least = max(5f, darkest * 0.4f)
        val ink = ByteArray(width * height)
        forEachDifference(mayGoOn) { place, difference -> if (difference > least) ink[place] = 1 }
        return ink
    }

    /** How much darker each pixel is than the mean of the square around it. Kept as sums of columns, which takes no memory to speak of. */
    private inline fun forEachDifference(mayGoOn: () -> Unit, use: (place: Int, difference: Float) -> Unit) {
        val reach = max(12, min(width, height) / 40)
        val columns = IntArray(width)
        for (row in 0 until min(height, reach)) for (x in 0 until width) columns[x] += picture[row * width + x]
        for (y in 0 until height) {
            if (y and 63 == 0) mayGoOn()
            if (y + reach < height) for (x in 0 until width) columns[x] += picture[(y + reach) * width + x]
            if (y - reach - 1 >= 0) for (x in 0 until width) columns[x] -= picture[(y - reach - 1) * width + x]
            val rows = min(height, y + reach + 1) - max(0, y - reach)
            var sum = 0
            for (x in 0 until min(width, reach)) sum += columns[x]
            for (x in 0 until width) {
                if (x + reach < width) sum += columns[x + reach]
                if (x - reach - 1 >= 0) sum -= columns[x - reach - 1]
                val across = min(width, x + reach + 1) - max(0, x - reach)
                val place = y * width + x
                use(place, sum.toFloat() / (rows * across) - picture[place])
            }
        }
    }

    /** Follows the ink from pixel to pixel. What has been seen is wiped out, so nothing else has to be kept. */
    private fun piecesOf(ink: ByteArray, mayGoOn: () -> Unit): List<Piece> {
        val pieces = mutableListOf<Piece>()
        var waiting = IntArray(4_096)
        for (start in ink.indices) {
            if (start and 0xFFFFF == 0) mayGoOn()
            if (ink[start].toInt() == 0) continue
            ink[start] = 0
            waiting[0] = start
            var count = 1
            var pixels = 0
            var left = width
            var right = 0
            var top = height
            var bottom = 0
            while (count > 0) {
                val place = waiting[--count]
                val x = place % width
                val y = place / width
                pixels++
                left = min(left, x)
                right = max(right, x)
                top = min(top, y)
                bottom = max(bottom, y)
                for (row in max(0, y - 1)..min(height - 1, y + 1)) {
                    for (column in max(0, x - 1)..min(width - 1, x + 1)) {
                        val next = row * width + column
                        if (ink[next].toInt() != 0) {
                            ink[next] = 0
                            if (count == waiting.size) waiting = waiting.copyOf(count * 2)
                            waiting[count++] = next
                        }
                    }
                }
            }
            if (pixels >= FEWEST_PIXELS) pieces += Piece(left, top, right, bottom)
            // Grain all over the photo: there is nothing to read
            if (pieces.size > MOST_PIECES) return emptyList()
        }
        return pieces
    }

    /** The slope at which the letters stand in the sharpest rows. */
    private fun slopeOf(letters: List<Piece>): Float {
        val rows = IntArray(2 * height + width + 4)
        return (-50..50).map { it * 0.004f }.maxByOrNull { slope ->
            rows.fill(0)
            letters.forEach { rows[(it.middleY - slope * it.middleX + width / 2f).toInt().coerceIn(2, rows.size - 3)]++ }
            var sharpness = 0L
            for (row in 2 until rows.size - 2) {
                val near = (rows[row - 2] + 2 * rows[row - 1] + 3 * rows[row] + 2 * rows[row + 1] + rows[row + 2]).toLong()
                sharpness += near * near
            }
            sharpness
        } ?: 0f
    }

    /** Puts each letter to the line whose last letters point at it. */
    private fun chain(letters: List<Piece>, slope: Float, size: Float): List<List<Piece>> {
        val lines = mutableListOf<MutableList<Piece>>()
        for (letter in letters) {
            var nearest: MutableList<Piece>? = null
            var distance = size * 0.62f
            for (line in lines) {
                var sum = 0f
                val last = max(0, line.size - 6)
                for (place in last until line.size) sum += line[place].middleY + slope * (letter.middleX - line[place].middleX)
                val away = abs(letter.middleY - sum / (line.size - last))
                if (away < distance) {
                    distance = away
                    nearest = line
                }
            }
            if (nearest != null) nearest += letter else lines += mutableListOf(letter)
        }
        return lines
    }

    /** The straight line through the letters, and how far they reach above and below it. */
    private fun straighten(letters: List<Piece>, pageSlope: Float, size: Float): Line {
        val meanX = letters.map { it.middleX.toDouble() }.average()
        val meanY = letters.map { it.middleY.toDouble() }.average()
        val spread = letters.sumOf { (it.middleX - meanX) * (it.middleX - meanX) }
        val isLong = letters.maxOf { it.right } - letters.minOf { it.left } > size * 8 && spread > 0
        val own = if (isLong) (letters.sumOf { (it.middleX - meanX) * (it.middleY - meanY) } / spread).toFloat() else pageSlope
        val slope = if (abs(own - pageSlope) > 0.06f) pageSlope else own
        val offset = (meanY - slope * meanX).toFloat()
        fun mostly(values: List<Float>) = values.sorted()[(values.size * 0.95f).toInt()]
        val above = mostly(letters.map { slope * it.middleX + offset - it.top })
        val below = mostly(letters.map { it.bottom - slope * it.middleX - offset })
        return Line(slope, offset, max(above, size * 0.6f) + size * 0.18f, max(below, size * 0.6f) + size * 0.18f, letters)
    }

    private fun Line.strips(size: Float): List<Strip> {
        val parts = mutableListOf<Pair<Int, Int>>()
        for (span in spans.sortedBy { it.first }) {
            val last = parts.lastOrNull()
            if (last == null || span.first - last.second > size * 2.2f) parts += span else parts[parts.lastIndex] = last.first to max(last.second, span.second)
        }
        return parts.filter { it.second - it.first >= size * 0.4f }.map { (from, to) -> Strip(slope, offset, from - size / 2, to + size / 2, above, below) }
    }

    private companion object {
        const val SMALLEST_LETTER = 7
        const val FEWEST_LETTERS = 5
        const val FEWEST_PIXELS = 8
        const val MOST_PIECES = 20_000
    }
}
