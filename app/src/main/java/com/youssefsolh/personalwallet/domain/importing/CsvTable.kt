package com.youssefsolh.personalwallet.domain.importing

/**
 * The rows of a text file. Only where each row starts is kept, and a row is cut into its cells
 * when they are asked for: a hundred thousand rows as lists of texts would not fit into the memory
 * of a small phone.
 */
class CsvTable private constructor(
    private val scanner: RowScanner,
    private val starts: IntArray,
    private val lines: IntArray
) {
    val separator: Char get() = scanner.separator

    /** Rows without any text do not count. */
    val size: Int get() = starts.size

    /** The cells of a row, without the spaces around them. */
    fun cells(row: Int): List<String> {
        val cells = ArrayList<String>()
        scanner.scan(starts[row]) { from, to, isQuoted ->
            if (cells.size < ImportLimits.MAX_COLUMNS) cells.add(scanner.text(from, to, isQuoted))
        }
        return cells
    }

    /** The line of the file on which the row starts, as an editor counts them. */
    fun line(row: Int): Int = lines[row]

    /** The same table without what comes after the first [rows], for looking at a few of them. */
    fun first(rows: Int): CsvTable =
        if (rows >= size) this else CsvTable(scanner, starts.copyOf(rows), lines.copyOf(rows))

    companion object {
        private val SEPARATORS = charArrayOf(',', ';', '\t', '|')
        private const val ROWS_TO_COMPARE = 100

        /** More of them, and the file does not use quotation marks to hold cells together. */
        private const val MAX_BROKEN_QUOTES = 1_000

        /** Lines above and below the table that do not count as rows of it. */
        private const val ROWS_BESIDES = 1_000

        /** [onStep] is told from time to time how much is done, from 0 to 1, and may throw to stop. */
        fun read(text: String, onStep: (Float) -> Unit = {}): CsvTable {
            // Excel understands a first line that names the separator, so some programs write one
            val named = NAMED_SEPARATOR.find(text.take(20))
            val start = named?.range?.let { it.last + 1 } ?: 0
            val separator = named?.groupValues?.get(1)?.single() ?: findSeparator(text)
            return index(RowScanner(text, separator, usesQuotes = true), start, onStep)
                ?: index(RowScanner(text, separator, usesQuotes = false), start, onStep)
                ?: throw ImportException(ImportFailure.NOT_A_TABLE)
        }

        private val NAMED_SEPARATOR = Regex("^\uFEFF?\"?sep=([,;\t|])\"?\r?\n", RegexOption.IGNORE_CASE)

        /** Null when quotation marks turn out to be only signs in the text. */
        private fun index(scanner: RowScanner, start: Int, onStep: (Float) -> Unit): CsvTable? {
            val starts = IntList()
            val lines = IntList()
            val length = scanner.length
            var brokenQuotes = 0
            var position = start
            var line = 1 + scanner.lineBreaks(0, start)
            var steps = 0
            while (position < length) {
                var hasText = false
                val next = scanner.scan(position, onBrokenQuote = { if (++brokenQuotes > MAX_BROKEN_QUOTES) return null }) { from, to, _ ->
                    if (to > from) hasText = true
                }
                if (hasText) {
                    starts.add(position)
                    lines.add(line)
                    if (starts.size > ImportLimits.MAX_ROWS + ROWS_BESIDES) throw ImportException(ImportFailure.TOO_MANY_ROWS)
                }
                line += scanner.lineBreaks(position, next)
                position = next
                if (++steps % 5_000 == 0) onStep(position.toFloat() / length)
            }
            if (starts.size == 0) throw ImportException(ImportFailure.EMPTY)
            return CsvTable(scanner, starts.toArray(), lines.toArray())
        }

        /**
         * The one that cuts most rows into the same number of cells. When two do, the one with more
         * cells: the comma of "-12,50" also cuts every row of a file that is separated by ";".
         */
        private fun findSeparator(text: String): Char {
            val sample = text.take(64 * 1024)
            val best = SEPARATORS.map { separator ->
                separator to maxOf(
                    regularity(RowScanner(sample, separator, usesQuotes = true)),
                    regularity(RowScanner(sample, separator, usesQuotes = false)) / 2
                )
            }.maxBy { it.second }
            if (best.second == 0.0) throw ImportException(ImportFailure.NOT_A_TABLE)
            return best.first
        }

        private fun regularity(scanner: RowScanner): Double {
            val widths = ArrayList<Int>()
            var brokenQuotes = 0
            var position = 0
            while (position < scanner.length && widths.size < ROWS_TO_COMPARE) {
                var cells = 0
                var hasText = false
                position = scanner.scan(position, onBrokenQuote = { if (++brokenQuotes > MAX_BROKEN_QUOTES) return 0.0 }) { from, to, _ ->
                    cells++
                    if (to > from) hasText = true
                }
                if (hasText) widths.add(cells)
            }
            val (width, count) = widths.filter { it > 1 }.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return 0.0
            // A letter has commas too. A table of two columns has one in every row, a wider one at least twice as many commas
            val isTable = if (width == 2) count * 2 >= widths.size else count > 1
            return if (isTable) count.toDouble() / widths.size * (1 + Math.log(width.toDouble())) else 0.0
        }
    }
}

/** Walks through a text that is cut into rows by line breaks and into cells by [separator]. */
private class RowScanner(private val text: String, val separator: Char, private val usesQuotes: Boolean) {

    val length: Int get() = text.length

    /** Hands each cell of the row that starts at [start] to [onCell], and returns where the next row starts. */
    inline fun scan(start: Int, onBrokenQuote: () -> Unit = {}, onCell: (from: Int, to: Int, isQuoted: Boolean) -> Unit): Int {
        var position = start
        while (true) {
            position = afterSpaces(position)
            var close = -1
            if (usesQuotes && position < text.length && text[position] == '"') {
                close = closingQuote(position)
                if (close < 0) onBrokenQuote()
            }
            if (close >= 0) {
                onCell(position + 1, close, true)
                position = afterSpaces(close + 1)
            } else {
                val from = position
                while (position < text.length && text[position] != separator && !isLineBreak(text[position])) position++
                var to = position
                while (to > from && isSpace(text[to - 1])) to--
                onCell(from, to, false)
            }
            if (position >= text.length) return position
            val end = text[position++]
            if (end == separator) continue
            return if (end == '\r' && position < text.length && text[position] == '\n') position + 1 else position
        }
    }

    fun text(from: Int, to: Int, isQuoted: Boolean): String {
        val content = text.substring(from, minOf(to, from + ImportLimits.MAX_CELL_LENGTH))
        return if (isQuoted) content.replace("\"\"", "\"").trim() else content
    }

    fun lineBreaks(from: Int, to: Int): Int {
        var count = 0
        for (index in from until to) {
            val char = text[index]
            if (char == '\n' || (char == '\r' && (index + 1 >= text.length || text[index + 1] != '\n'))) count++
        }
        return count
    }

    /**
     * Where the text that begins with the quotation mark at [open] ends, or -1 when no mark nearby
     * ends it. Then it is only a sign: without this, one stray mark would swallow the rest of the file.
     */
    fun closingQuote(open: Int): Int {
        var position = open + 1
        var lineBreaks = 0
        val end = minOf(text.length, open + ImportLimits.MAX_CELL_LENGTH)
        while (position < end) {
            val char = text[position]
            when {
                char == '"' && position + 1 < text.length && text[position + 1] == '"' -> position += 2
                char == '"' && endsCell(position + 1) -> return position
                char == '\n' && ++lineBreaks > MAX_LINES -> return -1
                else -> position++
            }
        }
        return -1
    }

    private fun endsCell(position: Int): Boolean {
        val next = afterSpaces(position)
        return next >= text.length || text[next] == separator || isLineBreak(text[next])
    }

    fun afterSpaces(position: Int): Int {
        var next = position
        while (next < text.length && isSpace(text[next])) next++
        return next
    }

    fun isSpace(char: Char) =
        (char == ' ' || char == '\t' || char == '\u00A0' || char == '\uFEFF' || char == '\u0000') && char != separator

    fun isLineBreak(char: Char) = char == '\n' || char == '\r'

    private companion object {
        /** Lines in one cell. */
        const val MAX_LINES = 100
    }
}

/** A list of numbers that does not make an object of each. */
private class IntList {
    private var items = IntArray(1_024)
    var size = 0
        private set

    fun add(item: Int) {
        if (size == items.size) items = items.copyOf(size * 2)
        items[size++] = item
    }

    fun toArray(): IntArray = items.copyOf(size)
}
