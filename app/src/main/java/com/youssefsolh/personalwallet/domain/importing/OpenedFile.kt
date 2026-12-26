package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone

/** A file the user has picked, once it is known to be a table. Nothing here is quick for a large file. */
class OpenedFile private constructor(
    private val table: CsvTable,
    /** The currencies of the app. */
    private val currencies: List<Currency>,
    private val now: Long,
    private val zone: TimeZone,
    locale: Locale
) {
    /** Without a currency in the app, it is probably the one people pay with where the phone is from. */
    private val defaultCurrency =
        currencies.firstOrNull { it.isDefault }?.code ?: CurrencyCatalog.codeForCountry(locale.country) ?: "USD"
    private val finder = ReadingFinder(table, defaultCurrency, now, currencies, locale)

    /** How the file seems to be meant. */
    fun findReading(): FileReading = finder.find()

    /** The same with other columns, see [ReadingFinder.withColumns]. */
    fun withColumns(reading: FileReading, columns: Map<ImportField, Int>): FileReading = finder.withColumns(reading, columns)

    /** The names of the columns, with an empty one where the file has none. */
    fun columnNames(reading: FileReading): List<String> = finder.columnNames(reading)

    /** Everything in the file. [onStep] is told how much is done, from 0 to 1, and may throw to stop. */
    fun read(reading: FileReading, onStep: (Float) -> Unit = {}): FileContent = EntryReader(table, reading, now, zone, currencies).read(onStep)

    /** The beginning of the file, as it is written and as it is read. */
    fun sample(reading: FileReading): FileSample {
        val rows = (reading.firstRow until minOf(table.size, reading.firstRow + LOOKED_THROUGH)).map { table.cells(it) }
        val names = finder.columnNames(reading)
        val content = if (reading.isComplete) {
            EntryReader(table.first(reading.firstRow + LOOKED_THROUGH), reading, now, zone, currencies).read()
        } else {
            null
        }
        val results = content?.let { read ->
            (read.entries.map { SampleRow(it.line, it) } + read.unreadable.map { SampleRow(it.line, problem = it) }).sortedBy { it.line }
        }
        return FileSample(
            columnNames = names,
            rows = rows.take(SHOWN_ROWS),
            examples = names.indices.map { column -> rows.firstNotNullOfOrNull { row -> row.getOrNull(column)?.takeIf { it.isNotEmpty() } }.orEmpty() },
            results = results.orEmpty().take(SHOWN_RESULTS),
            unknownTypes = unknownTypes(reading),
            dates = if (reading.isDateOrderSure) null else dateChoice(reading),
            amounts = reading.unclearAmount?.let { text -> amountChoice(text) }
        )
    }

    /** Words that the user has to explain, because nothing else says which way the money went. */
    private fun unknownTypes(reading: FileReading): List<String> {
        val type = reading.columns[ImportField.TYPE] ?: return emptyList()
        val amount = reading.columns[ImportField.AMOUNT] ?: return emptyList()
        if (ImportField.MONEY_IN in reading.columns || ImportField.MONEY_OUT in reading.columns) return emptyList()
        val words = LinkedHashSet<String>()
        for (row in reading.firstRow until table.size) {
            val cells = table.cells(row)
            if (WrittenAmount.parse(cells.getOrElse(amount) { "" })?.isNegative == true) return emptyList()
            val word = cells.getOrElse(type) { "" }
            if (word.isNotEmpty() && words.size < SHOWN_WORDS && RowKinds.of(word) == null) words.add(word)
        }
        return words.toList()
    }

    /** A date of the file that is another day in another order. */
    private fun dateChoice(reading: FileReading): Choice<DateOrder, Long>? {
        val column = reading.columns[ImportField.DATE] ?: return null
        return (reading.firstRow until table.size).asSequence().mapNotNull { table.cells(it).getOrNull(column) }.take(LOOKED_THROUGH)
            .firstNotNullOfOrNull { text ->
                val days = DateOrder.entries.mapNotNull { order -> DateReader(order, now, zone).read(text)?.let { order to it.millis } }
                // Reading it the other way round may be the same day too: 3/3/2026
                Choice(text, days.distinctBy { it.second }).takeIf { it.meanings.size > 1 }
            }
    }

    private fun amountChoice(text: String): Choice<Char, BigDecimal> = Choice(
        text,
        listOf('.', ',').mapNotNull { sign -> (AmountReader(sign).read(text) as? FileAmount.Number)?.let { sign to it.value.abs() } }
    )

    companion object {
        private const val LOOKED_THROUGH = 30
        private const val SHOWN_ROWS = 4
        private const val SHOWN_RESULTS = 6
        private const val SHOWN_WORDS = 8

        /** Fails with an [ImportException] when there is no table in the file. */
        fun open(
            bytes: ByteArray,
            alphabet: Alphabet?,
            currencies: List<Currency>,
            now: Long,
            zone: TimeZone = TimeZone.getDefault(),
            locale: Locale = Locale.getDefault(),
            onStep: (Float) -> Unit = {}
        ): OpenedFile = OpenedFile(CsvTable.read(FileText.decode(bytes, alphabet), onStep), currencies, now, zone, locale)
    }
}

/** The beginning of a file, for choosing its columns. */
class FileSample(
    /** As the file has them; empty where it has none. */
    val columnNames: List<String>,
    val rows: List<List<String>>,
    /** The first text of each column. */
    val examples: List<String>,
    /** What the app makes of the first rows. Empty as long as the most important columns are missing. */
    val results: List<SampleRow>,
    /** Words of the type column that nobody knows, where they matter. */
    val unknownTypes: List<String>,
    /** A date that could mean several days, or null when there is no doubt. */
    val dates: Choice<DateOrder, Long>?,
    /** An amount that could mean a thousand times as much, by the sign in front of the decimals. */
    val amounts: Choice<Char, BigDecimal>?
)

/** One of the first rows: a transaction, or a problem. */
class SampleRow(val line: Int, val entry: FileEntry? = null, val problem: UnreadableRow? = null)

/** A [text] of the file and what it can mean. */
class Choice<K, V>(val text: String, val meanings: List<Pair<K, V>>)
