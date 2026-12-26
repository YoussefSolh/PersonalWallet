package com.youssefsolh.personalwallet.data.receipts

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tanh

/** What a network has read on a line, and how sure it was: 0 is certain, and the less the worse. */
internal class ReadLine(val text: String, val sureness: Float)

/**
 * A network of Tesseract that reads a line of print, run without Tesseract. It is made of the few kinds of layers that
 * the files of "tessdata_fast" have, and works with whole numbers of one byte like the original. The file comes from
 * scripts/make_receipt_networks.py. A file that is not as expected ends in an [IllegalArgumentException].
 */
internal class LineNetwork private constructor(private val letters: List<String>, codes: List<List<Int>>, private val layers: List<Layer>, private val last: Weights, private val nothing: Int) {

    /** The number of rows that a line must have. */
    val height: Int = (layers.first() as Input).height

    /** Some letters are written with several codes. */
    private val letterOf: Map<List<Int>, Int> = buildMap { codes.forEachIndexed { letter, code -> if (code !in this) put(code, letter) } }
    private val longestCode = codes.maxOf { it.size }

    fun read(line: GreyPicture): ReadLine {
        require(line.height == height)
        var plane = toPlane(line)
        for (layer in layers) plane = layer.run(plane)
        val input = ByteArray(plane.depth)
        val scores = FloatArray(last.rows)
        val codes = mutableListOf<Int>()
        val certain = mutableListOf<Float>()
        var before = -1
        var sureness = 0.0
        var marks = 0
        for (step in 0 until plane.height * plane.width) {
            plane.values.copyInto(input, 0, step * plane.depth, (step + 1) * plane.depth)
            last.multiply(input, scores)
            var best = 0
            for (code in 1 until scores.size) if (scores[code] > scores[best]) best = code
            if (best != nothing) {
                var sum = 0.0
                for (score in scores) sum += exp((score - scores[best]).toDouble())
                sureness -= ln(sum)
                marks++
                // The same code twice in a row is one letter that is wide
                if (best != before) {
                    codes += best
                    certain += 0f
                }
                certain[certain.lastIndex] = max(certain.last(), (1 / sum).toFloat())
            }
            before = best
        }
        return ReadLine(textOf(codes, certain), if (marks == 0) UNREADABLE else (sureness / marks).toFloat())
    }

    /** One wrong digit makes a wrong amount, so a digit that is not certain is only a sign that there is something. */
    private fun textOf(codes: List<Int>, certain: List<Float>): String = buildString {
        var place = 0
        while (place < codes.size) {
            val length = (min(longestCode, codes.size - place) downTo 1).firstOrNull { codes.subList(place, place + it) in letterOf }
            if (length != null) {
                val letter = letters.getOrElse(letterOf.getValue(codes.subList(place, place + length))) { "" }
                val isCertain = letter.none { it.isDigit() } || certain.subList(place, place + length).all { it >= CERTAIN_DIGIT }
                append(if (isCertain) letter else UNCERTAIN)
            }
            place += length ?: 1
        }
    }

    /** The letters become as dark, and the paper as bright, as those the network has learned with. */
    private fun toPlane(line: GreyPicture): Plane {
        val dark = IntArray(256)
        val bright = IntArray(256)
        val middle = line.height / 2 * line.width
        for (x in 1 until line.width - 1) {
            val before = line[middle + x - 1]
            val here = line[middle + x]
            val after = line[middle + x + 1]
            if (here < before && here <= after || here <= before && here < after) dark[here]++
            if (here > before && here >= after || here >= before && here > after) bright[here]++
        }
        val black = if (dark.sum() == 0) 0 else partOf(dark, 0.25f)
        val white = if (bright.sum() == 0) 255 else partOf(bright, 0.75f)
        val contrast = max(1f, (white - black) / 2f)
        val plane = Plane(line.height, line.width, 1)
        for (place in plane.values.indices) plane.values[place] = (128 * ((line[place] - black) / contrast - 1)).roundToInt().coerceIn(-127, 127).toByte()
        return plane
    }

    /** The value that [part] of all counted ones do not exceed. */
    private fun partOf(counts: IntArray, part: Float): Int {
        val wanted = counts.sum() * part
        var sum = 0
        return counts.indices.firstOrNull { value ->
            sum += counts[value]
            sum >= wanted
        } ?: 255
    }

    /** What goes from layer to layer: for every point of a line a few numbers. */
    private class Plane(val height: Int, val width: Int, val depth: Int) {
        val values = ByteArray(height * width * depth)
        fun at(y: Int, x: Int): Int = (y * width + x) * depth
    }

    private class Weights(val rows: Int, val columns: Int, private val values: ByteArray, private val scales: FloatArray) {
        /** The last column is added without an input. */
        fun multiply(input: ByteArray, output: FloatArray) {
            val inputs = columns - 1
            var place = 0
            for (row in 0 until rows) {
                var sum = 0
                for (column in 0 until inputs) sum += values[place + column] * input[column]
                sum += values[place + inputs] * 127
                output[row] = sum * scales[row]
                place += columns
            }
        }
    }

    private sealed interface Layer {
        fun run(input: Plane): Plane
    }

    private class Input(val height: Int) : Layer {
        override fun run(input: Plane) = input
    }

    /** Gives every point also what is around it. */
    private class Neighbors(private val reachX: Int, private val reachY: Int) : Layer {
        override fun run(input: Plane): Plane {
            val output = Plane(input.height, input.width, input.depth * (2 * reachX + 1) * (2 * reachY + 1))
            var place = 0
            for (y in 0 until input.height) for (x in 0 until input.width) for (nextX in x - reachX..x + reachX) for (nextY in y - reachY..y + reachY) {
                if (nextX in 0 until input.width && nextY in 0 until input.height) {
                    val from = input.at(nextY, nextX)
                    input.values.copyInto(output.values, place, from, from + input.depth)
                }
                place += input.depth
            }
            return output
        }
    }

    /** Makes one point of several, with the largest of their numbers. */
    private class Largest(private val stepX: Int, private val stepY: Int) : Layer {
        override fun run(input: Plane): Plane {
            val output = Plane(input.height / stepY, input.width / stepX, input.depth)
            for (y in 0 until output.height) for (x in 0 until output.width) for (number in 0 until input.depth) {
                var largest = -128
                for (row in y * stepY until (y + 1) * stepY) for (column in x * stepX until (x + 1) * stepX) {
                    largest = max(largest, input.values[input.at(row, column) + number].toInt())
                }
                output.values[output.at(y, x) + number] = largest.toByte()
            }
            return output
        }
    }

    private class Curved(private val weights: Weights) : Layer {
        override fun run(input: Plane): Plane {
            val output = Plane(input.height, input.width, weights.rows)
            val point = ByteArray(input.depth)
            val sums = FloatArray(weights.rows)
            for (place in 0 until input.height * input.width) {
                input.values.copyInto(point, 0, place * input.depth, (place + 1) * input.depth)
                weights.multiply(point, sums)
                for (number in sums.indices) output.values[place * weights.rows + number] = Curves.curve(sums[number]).toStep()
            }
            return output
        }
    }

    /** Goes along the rows and remembers. With [onlyEnd] it says only at the end of each row what it has made of it. */
    private class Memory(private val news: Weights, private val lets: Weights, private val keeps: Weights, private val shows: Weights, private val onlyEnd: Boolean) : Layer {
        override fun run(input: Plane): Plane {
            val size = news.rows
            val output = Plane(input.height, if (onlyEnd) 1 else input.width, size)
            val point = ByteArray(input.depth + size)
            val new = FloatArray(size)
            val let = FloatArray(size)
            val keep = FloatArray(size)
            val show = FloatArray(size)
            val state = FloatArray(size)
            for (y in 0 until input.height) {
                state.fill(0f)
                point.fill(0)
                for (x in 0 until input.width) {
                    input.values.copyInto(point, 0, input.at(y, x), input.at(y, x) + input.depth)
                    news.multiply(point, new)
                    lets.multiply(point, let)
                    keeps.multiply(point, keep)
                    shows.multiply(point, show)
                    for (cell in 0 until size) {
                        val now = (state[cell] * Curves.part(keep[cell]) + Curves.curve(new[cell]) * Curves.part(let[cell])).coerceIn(-100f, 100f)
                        state[cell] = now
                        point[input.depth + cell] = (Curves.curve(now) * Curves.part(show[cell])).toStep()
                    }
                    if (!onlyEnd || x == input.width - 1) point.copyInto(output.values, output.at(y, if (onlyEnd) 0 else x), input.depth, input.depth + size)
                }
            }
            return output
        }
    }

    private class Several(private val inside: List<Layer>) : Layer {
        override fun run(input: Plane): Plane = inside.fold(input) { plane, layer -> layer.run(plane) }
    }

    /** Runs [inside] on the picture turned around, and turns the result back. */
    private class Turned(private val inside: List<Layer>, private val isMirrored: Boolean) : Layer {
        override fun run(input: Plane): Plane {
            return turn(inside.fold(turn(input)) { plane, layer -> layer.run(plane) })
        }

        private fun turn(input: Plane): Plane {
            val output = if (isMirrored) Plane(input.height, input.width, input.depth) else Plane(input.width, input.height, input.depth)
            for (y in 0 until input.height) for (x in 0 until input.width) {
                val from = input.at(y, x)
                input.values.copyInto(output.values, if (isMirrored) output.at(y, input.width - 1 - x) else output.at(x, y), from, from + input.depth)
            }
            return output
        }
    }

    /** Read off a table, because it is needed millions of times. */
    private object Curves {
        private const val STEPS = 256
        private const val SIZE = 16 * STEPS
        private val tanhs = FloatArray(SIZE) { tanh(it / STEPS.toFloat()) }
        private val parts = FloatArray(SIZE) { (1 / (1 + exp(-it / STEPS.toDouble()))).toFloat() }

        fun curve(value: Float): Float = if (value < 0) -look(tanhs, -value) else look(tanhs, value)

        /** From 0 to 1. */
        fun part(value: Float): Float = if (value < 0) 1 - look(parts, -value) else look(parts, value)

        private fun look(table: FloatArray, value: Float): Float {
            val place = value * STEPS
            val step = place.toInt()
            return if (step >= SIZE - 1) 1f else table[step] + (table[step + 1] - table[step]) * (place - step)
        }
    }

    /** Reads a file, and trusts nothing in it. */
    private class Parser(private val file: ByteBuffer) {

        fun read(): LineNetwork {
            require(file.int == MAGIC && file.get().toInt() == VERSION)
            val letters = List(count(2, MOST_LETTERS)) { text(count(1, 60)) }
            val codes = List(count(2, MOST_LETTERS)) { List(count(1, 9)) { file.short.toInt() and 0xFFFF } }
            require(letters.isNotEmpty() && codes.isNotEmpty() && codes.all { it.isNotEmpty() })
            require(kind() == SERIES)
            val flags = skipHeader()
            val children = count(4, MOST_LAYERS)
            require(children > 2)
            val layers = mutableListOf<Layer>()
            var depth = 1
            repeat(children - 1) {
                val (layer, itsDepth) = layer(depth, level = 0)
                layers += layer
                depth = itsDepth
            }
            require(layers.first() is Input && kind() == SOFTMAX)
            skipHeader()
            val last = weights(depth)
            skipRates(flags)
            // How it was trained: a text and three numbers
            skip(count(4, 1_000))
            skip(12)
            val nothing = file.int
            require(nothing in 0 until last.rows)
            return LineNetwork(letters, codes, layers, last, nothing)
        }

        /** The next layer, and how many numbers it gives for each point. */
        private fun layer(depth: Int, level: Int): Pair<Layer, Int> {
            require(level < DEEPEST)
            val kind = kind()
            val flags = skipHeader()
            return when (kind) {
                INPUT -> {
                    val (_, height, width, itsDepth, _) = List(5) { file.int }
                    require(height in 8..100 && width == 0 && itsDepth == 1)
                    Input(height) to 1
                }
                NEIGHBORS -> {
                    val (x, y) = List(2) { file.int }
                    require(x in 0..3 && y in 0..3)
                    Neighbors(x, y) to depth * (2 * x + 1) * (2 * y + 1)
                }
                LARGEST -> {
                    val (x, y) = List(2) { file.int }
                    require(x in 1..8 && y in 1..8)
                    Largest(x, y) to depth
                }
                CURVED -> weights(depth).let { Curved(it) to it.rows }
                MEMORY, MEMORY_OF_ROW -> {
                    val inputs = file.int
                    val news = weights(inputs)
                    require(inputs == depth + news.rows)
                    val others = List(3) { weights(inputs).also { require(it.rows == news.rows) } }
                    Memory(news, others[0], others[1], others[2], onlyEnd = kind == MEMORY_OF_ROW) to news.rows
                }
                MIRRORED, TRANSPOSED, SERIES -> {
                    val inside = mutableListOf<Layer>()
                    var itsDepth = depth
                    repeat(count(4, MOST_LAYERS)) {
                        val (layer, next) = layer(itsDepth, level + 1)
                        require(layer !is Input)
                        inside += layer
                        itsDepth = next
                    }
                    skipRates(flags)
                    (if (kind == SERIES) Several(inside) else Turned(inside, isMirrored = kind == MIRRORED)) to itsDepth
                }
                else -> throw IllegalArgumentException("Layer $kind is not known")
            }
        }

        /** A kind of layer is written with its name. */
        private fun kind(): String {
            require(file.get().toInt() == 0)
            return text(count(4, 20))
        }

        /** Two notes about the training, the flags, three sizes and a name. */
        private fun skipHeader(): Int {
            skip(2)
            val flags = file.int
            skip(12)
            skip(count(4, 100))
            return flags
        }

        /** Only for training. */
        private fun skipRates(flags: Int) {
            if (flags and RATES_FLAG != 0) skip(count(4, 100) * 4)
        }

        private fun weights(inputs: Int): Weights {
            val mode = count(1, 255)
            require(mode and WHOLE_NUMBERS == WHOLE_NUMBERS)
            val rows = file.int
            val columns = file.int
            require(rows in 1..MOST_ROWS && columns == inputs + 1 && columns <= MOST_ROWS)
            skip(1)
            require(rows * columns <= file.remaining())
            val values = ByteArray(rows * columns).also { file.get(it) }
            val scales = file.int
            require(scales in rows..MOST_ROWS && scales * 8 <= file.remaining())
            val all = FloatArray(scales) { (file.double / 127).toFloat() }
            require(all.all { it.isFinite() })
            return Weights(rows, columns, values, all)
        }

        private fun text(length: Int): String = ByteArray(length).also { file.get(it) }.decodeToString()

        private fun skip(bytes: Int) {
            require(bytes in 0..file.remaining())
            file.position(file.position() + bytes)
        }

        /** A number of so many [bytes] that is at most [most]. */
        private fun count(bytes: Int, most: Int): Int {
            val count = when (bytes) {
                1 -> file.get().toInt() and 0xFF
                2 -> file.short.toInt() and 0xFFFF
                else -> file.int
            }
            require(count in 0..most)
            return count
        }
    }

    companion object {
        private fun Float.toStep(): Byte = (this * 127).roundToInt().coerceIn(-127, 127).toByte()

        /** For a line on which there is nothing. */
        const val UNREADABLE = -10f

        /** Tried on drawn receipts: with it no proven total was wrong, and few more stayed empty. */
        private const val CERTAIN_DIGIT = 0.9f

        /** Stands for a digit that can't be read for sure. */
        const val UNCERTAIN = '?'

        /** "LINE" */
        private const val MAGIC = 0x454E494C
        private const val VERSION = 1
        private const val MOST_LETTERS = 1_000
        private const val MOST_LAYERS = 20
        private const val MOST_ROWS = 2_000
        private const val DEEPEST = 4
        private const val RATES_FLAG = 64
        private const val WHOLE_NUMBERS = 129

        // The kinds of layers, by the names that Tesseract gives them
        private const val INPUT = "Input"
        private const val NEIGHBORS = "Convolve"
        private const val LARGEST = "Maxpool"
        private const val SERIES = "Series"
        private const val MIRRORED = "RTLReversed"
        private const val TRANSPOSED = "XYTranspose"
        private const val MEMORY = "LSTM"
        private const val MEMORY_OF_ROW = "SummLSTM"
        private const val CURVED = "Tanh"
        private const val SOFTMAX = "Softmax"

        fun of(file: ByteArray): LineNetwork = try {
            Parser(ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)).read()
        } catch (e: BufferUnderflowException) {
            throw IllegalArgumentException("The file ends too early", e)
        }
    }
}
