package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import kotlinx.serialization.Serializable
import java.util.Calendar
import java.util.Locale

/** How the rows of a file are to be understood. The app finds it, and the user corrects it where it guessed wrong. */
@Serializable
data class FileReading(
    /** The app that wrote the file, or null when its columns are not known. */
    val app: SourceApp? = null,
    /** The row with the names of the columns, or null when there is none. */
    val headerRow: Int? = null,
    /** The first row that can be a transaction. Above it are the names and titles. */
    val firstRow: Int = 0,
    val columns: Map<ImportField, Int> = emptyMap(),
    val dateOrder: DateOrder = DateOrder.DAY_FIRST,
    /** False when the dates could be read in another order as well, so that the user is asked. */
    val isDateOrderSure: Boolean = true,
    /** The sign in front of the decimals. */
    val decimalSign: Char = '.',
    /** An amount that could also mean a thousand times as much, for asking the user. Null when there is no doubt. */
    val unclearAmount: String? = null,
    /** What the amounts are in where no column says it. */
    val currency: String = "USD",
    /** Whether the file or the user says so. Otherwise it is only the currency most people here use. */
    val isCurrencyKnown: Boolean = false,
    /** Whether an amount without a minus was spent. Only where no word or column tells it. */
    val plainIsExpense: Boolean = false,
    /**
     * What the words in the type column mean where the app does not know them. The empty word stands for the amounts of a
     * file where neither a word nor a sign says which way the money went.
     */
    val typeWords: Map<String, RowKind> = emptyMap(),
    /** The format itself says that what was spent has a minus. A file with nothing but deposits has none all the same. */
    val isSignKnown: Boolean = false
) {
    /** Enough to read a file at all. */
    val isComplete: Boolean
        get() = ImportField.DATE in columns && AMOUNTS.any { it in columns }

    /** Whether the app may go on without asking. */
    val isSure: Boolean get() = isComplete && isDateOrderSure && unclearAmount == null

    /** Whether it is the minus alone that says which way the money went, so that it can be the other way round. */
    val dependsOnMinus: Boolean
        get() = app == null && !isSignKnown && ImportField.TYPE !in columns && ImportField.MONEY_IN !in columns && ImportField.MONEY_OUT !in columns

    companion object {
        val AMOUNTS = setOf(ImportField.AMOUNT, ImportField.MONEY_IN, ImportField.MONEY_OUT)
    }
}

/** Finds out how a table is to be read: from the names of its columns, and from what is in them. */
class ReadingFinder(
    private val table: CsvTable,
    private val defaultCurrency: String,
    private val now: Long,
    /** The currencies of the app. */
    currencies: List<Currency> = emptyList(),
    private val locale: Locale = Locale.getDefault()
) {
    private val marks = CurrencyMarks(defaultCurrency, currencies)
    private val thisYear = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)

    fun find(): FileReading {
        val headerRow = findHeader()
        val names = headerRow?.let { table.cells(it) }.orEmpty()
        val folded = names.map { ColumnNames.fold(it) }
        val format = KnownFormats.find(folded)
        val ofStatement = StatementFiles.columns(names).takeIf { format == null }
        val start = FileReading(
            app = format?.app, headerRow = headerRow, firstRow = headerRow?.plus(1) ?: firstDataRow() ?: 0, isSignKnown = ofStatement != null
        )
        val columns = format?.columns(folded)?.let { completeKnown(it, names) } ?: ofStatement ?: guessColumns(folded, Sample(start.firstRow))
        return settle(start.copy(typeWords = format?.typeWords.orEmpty()), columns)
    }

    /** The same file with [columns] that the user has chosen. What they said about the other columns stays. */
    fun withColumns(reading: FileReading, columns: Map<ImportField, Int>): FileReading {
        val settled = settle(reading, columns)
        fun isSame(vararg fields: ImportField) = fields.all { reading.columns[it] == columns[it] }
        val sameDate = isSame(ImportField.DATE)
        val sameAmounts = isSame(ImportField.AMOUNT, ImportField.MONEY_IN, ImportField.MONEY_OUT)
        val sameType = isSame(ImportField.TYPE)
        return settled.copy(
            dateOrder = if (sameDate) reading.dateOrder else settled.dateOrder,
            decimalSign = if (sameAmounts) reading.decimalSign else settled.decimalSign,
            currency = if (sameAmounts) reading.currency else settled.currency,
            isCurrencyKnown = if (sameAmounts) reading.isCurrencyKnown || settled.isCurrencyKnown else settled.isCurrencyKnown,
            plainIsExpense = if (sameAmounts && sameType) reading.plainIsExpense else settled.plainIsExpense,
            typeWords = (if (sameType) reading.typeWords else emptyMap()).let { if (sameAmounts) it else it - "" }
        )
    }

    /** The names of the columns, with an empty one where the file has none. */
    fun columnNames(reading: FileReading): List<String> {
        val names = reading.headerRow?.let { table.cells(it) }.orEmpty()
        val width = (reading.firstRow until minOf(table.size, reading.firstRow + SAMPLE)).maxOfOrNull { table.cells(it).size } ?: 0
        return List(maxOf(names.size, width)) { names.getOrElse(it) { "" } }
    }

    /** Everything that depends on what is in the columns. */
    private fun settle(reading: FileReading, columns: Map<ImportField, Int>): FileReading {
        val dates = columns[ImportField.DATE]?.let { DateReader.findOrder(texts(reading, it), now, locale) }
        val amountColumns = columns.filterKeys { it in FileReading.AMOUNTS }.values
        val amounts = amountColumns.asSequence().flatMap { texts(reading, it) }
        val stated = currencyOf(reading, columns, amounts)
        val currency = stated ?: defaultCurrency
        val decimals = AmountReader.findDecimalSign(
            amounts,
            threeDecimals = CurrencyDecimals.of(currency) == 3,
            // This app never separates thousands in a file
            hasThousands = reading.app != SourceApp.THIS_APP
        )
        val hasMinus = amounts.any { WrittenAmount.parse(it)?.isNegative == true }
        return reading.copy(
            columns = columns,
            dateOrder = dates?.order ?: reading.dateOrder,
            isDateOrderSure = dates?.isSure ?: true,
            decimalSign = decimals.sign,
            unclearAmount = decimals.example.takeIf { !decimals.isSure },
            currency = currency,
            isCurrencyKnown = stated != null || ImportField.CURRENCY in columns,
            // Without a minus only the user knows, unless the name of the column says it
            plainIsExpense = reading.app == null && !reading.isSignKnown && ImportField.TYPE !in columns && !hasMinus &&
                columns[ImportField.AMOUNT]?.let { ColumnNames.isSpent(names(reading).getOrElse(it) { "" }) } == true
        )
    }

    private fun texts(reading: FileReading, column: Int): Sequence<String> =
        (reading.firstRow until table.size).asSequence().map { table.cells(it).getOrElse(column) { "" } }.filter { it.isNotEmpty() }

    private fun names(reading: FileReading): List<String> = reading.headerRow?.let { table.cells(it) }.orEmpty()

    /** The currency that the name of the column has, or that stands next to the amounts. */
    private fun currencyOf(reading: FileReading, columns: Map<ImportField, Int>, amounts: Sequence<String>): String? {
        val names = names(reading)
        val inName = columns.filterKeys { it in FileReading.AMOUNTS }.values.firstNotNullOfOrNull { column ->
            names.getOrNull(column)?.let { marks.inName(it) ?: marks.ofMark(it) }
        }
        return inName
            ?: amounts.take(SAMPLE).mapNotNull { WrittenAmount.parse(it)?.mark?.let(marks::ofMark) }.firstOrNull()
    }

    /** Money Manager names the column with the amounts after the main currency, when it has no other one. */
    private fun completeKnown(columns: Map<ImportField, Int>, names: List<String>): Map<ImportField, Int> {
        if (ImportField.AMOUNT in columns || ImportField.MONEY_IN in columns) return columns
        val column = names.indexOfFirst { marks.ofMark(it) != null }
        return if (column < 0) columns else columns + (ImportField.AMOUNT to column)
    }

    /**
     * The row whose cells are the names of columns. Banks put titles and the number of the account
     * above it. A row of names in a language the app does not know stands right above the first data.
     */
    private fun findHeader(): Int? {
        val rows = 0 until minOf(table.size, HEADER_ROWS)
        rows.firstOrNull { row -> KnownFormats.find(table.cells(row).map { ColumnNames.fold(it) }) != null }?.let { return it }
        val named = rows.map { row -> row to ColumnNames.assign(table.cells(row).map { ColumnNames.fold(it) }).keys }
            .filter { (_, fields) -> ImportField.DATE in fields && fields.any { it in FileReading.AMOUNTS } }
            .maxByOrNull { (_, fields) -> fields.size }
        if (named != null) return named.first
        val first = firstDataRow() ?: return null
        val above = table.cells(maxOf(0, first - 1))
        val data = table.cells(first)
        // Some banks end each row with a comma more than the names
        val areNames = above.size <= data.size && data.drop(above.size).all { it.isEmpty() } && above.all { it.isNotEmpty() && !it.first().isDigit() }
        return (first - 1).takeIf { it >= 0 && areNames }
    }

    /** The first row with a date and a number. */
    private fun firstDataRow(): Int? = (0 until minOf(table.size, SAMPLE)).firstOrNull { row ->
        val cells = table.cells(row)
        cells.any(::isDate) && cells.any { !isDate(it) && isNumber(it) }
    }

    private fun isDate(text: String): Boolean {
        if (text.none { it.isDigit() }) return false
        val written = WrittenDate.parse(text) ?: return false
        return written.isWhole && DateOrder.entries.any { written.inOrder(it, thisYear) != null }
    }

    private fun isNumber(text: String) = text.any { it.isDigit() } && WrittenAmount.parse(text)?.mark?.let { it.length <= 5 } == true

    /** What is in the columns of the first rows. */
    private inner class Sample(firstRow: Int) {
        private val rows = (firstRow until minOf(table.size, firstRow + SAMPLE)).map { table.cells(it) }
        val width = rows.maxOfOrNull { it.size } ?: 0
        private val cache = HashMap<Int, Content>()

        fun of(column: Int): Content = cache.getOrPut(column) { Content(rows.mapNotNull { it.getOrNull(column) }.filter { it.isNotEmpty() }) }
    }

    private inner class Content(val texts: List<String>) {
        val different = texts.toSet()
        val length = texts.sumOf { it.length }

        /** Whether [count] in a hundred of the texts are like this. A column without any text may be anything. */
        fun mostly(count: Int, isLikeThis: (String) -> Boolean): Boolean = texts.count(isLikeThis) * 100 >= texts.size * count

        val areDates by lazy { texts.isNotEmpty() && mostly(60, ::isDate) }
        val areNumbers by lazy { mostly(60) { isNumber(it) && !isDate(it) } }
        val hasMinus by lazy { texts.any { WrittenAmount.parse(it)?.isNegative == true } }
        val hasDecimals by lazy { texts.any { text -> text.any { it == '.' || it == ',' } } }
    }

    private fun guessColumns(names: List<String>, sample: Sample): Map<ImportField, Int> {
        val columns = ColumnNames.assign(names, fits = { field, column -> fits(field, sample.of(column)) }).toMutableMap()
        val free = (0 until sample.width).filter { it !in columns.values }.toMutableList()
        fun give(field: ImportField, column: Int?) {
            if (field in columns || column == null) return
            columns[field] = column
            free.remove(column)
        }

        give(ImportField.DATE, free.firstOrNull { sample.of(it).areDates })
        if (columns.keys.none { it in FileReading.AMOUNTS }) {
            val numbers = free.filter { sample.of(it).texts.isNotEmpty() && sample.of(it).areNumbers }
            give(ImportField.AMOUNT, numbers.firstOrNull { sample.of(it).hasMinus } ?: numbers.firstOrNull { sample.of(it).hasDecimals } ?: numbers.firstOrNull())
        }
        give(ImportField.CURRENCY, free.firstOrNull { column -> !ColumnNames.isForeign(names.getOrElse(column) { "" }) && sample.of(column).texts.isNotEmpty() && sample.of(column).mostly(90) { marks.ofMark(it) != null } })
        give(ImportField.TYPE, free.firstOrNull { column -> sample.of(column).let { it.different.size > 1 && it.mostly(90) { word -> RowKinds.of(word) != null } } })
        give(
            ImportField.DESCRIPTION,
            free.filter { sample.of(it).let { content -> content.texts.isNotEmpty() && !content.areDates && !content.areNumbers } }
                .maxByOrNull { sample.of(it).length }
        )
        chooseAmounts(columns, sample)
        dropOthersAccounts(columns, sample)
        return columns
    }

    private fun fits(field: ImportField, content: Content): Boolean = when (field) {
        ImportField.DATE -> content.areDates
        // "Tag" is a day in German
        ImportField.TAGS -> !content.areDates && !content.areNumbers
        ImportField.TIME -> content.mostly(80) { TimeOfDay.parse(it) != null } && !content.areDates
        ImportField.AMOUNT, ImportField.MONEY_IN, ImportField.MONEY_OUT, ImportField.BALANCE, ImportField.FEE -> content.areNumbers
        // The kinds of payment a bank tells apart, "Card", "Standing order", say nothing about in or out
        ImportField.TYPE -> content.different.size <= 4 || content.mostly(50) { RowKinds.of(it) != null }
        ImportField.CURRENCY -> content.different.size <= 40 && content.different.all { it.length <= 6 }
        ImportField.WALLET, ImportField.OTHER_WALLET -> content.different.size <= 50
        ImportField.CATEGORY, ImportField.SUBCATEGORY -> content.different.size <= 40 || content.different.size * 2 < content.texts.size
        // Some banks have "Debit" and "Credit" in a column called "Details"
        ImportField.DESCRIPTION -> !content.areDates && content.texts.isNotEmpty() && !content.areNumbers &&
            !content.mostly(60) { RowKinds.of(it) != null }
        else -> true
    }

    /** One amount, or one for each direction, but not both. */
    private fun chooseAmounts(columns: MutableMap<ImportField, Int>, sample: Sample) {
        val hasBoth = ImportField.MONEY_IN in columns && ImportField.MONEY_OUT in columns
        val amount = columns[ImportField.AMOUNT]
        when {
            hasBoth && (amount == null || !sample.of(amount).hasMinus) -> columns.remove(ImportField.AMOUNT)
            amount != null -> {
                columns.remove(ImportField.MONEY_IN)
                columns.remove(ImportField.MONEY_OUT)
            }
        }
    }

    /**
     * In the file of a bank "to account" is someone else's account. It is a wallet of the user only
     * if money also goes out of it somewhere in the file.
     */
    private fun dropOthersAccounts(columns: MutableMap<ImportField, Int>, sample: Sample) {
        val other = columns[ImportField.OTHER_WALLET] ?: return
        val own = columns[ImportField.WALLET]?.let { sample.of(it).different }.orEmpty()
        if (sample.of(other).different.none { it in own }) columns.remove(ImportField.OTHER_WALLET)
    }

    private companion object {
        const val HEADER_ROWS = 40
        const val SAMPLE = 300
    }
}
