package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.splitIntoTags
import com.youssefsolh.personalwallet.domain.util.tidyTags
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.TimeZone

/**
 * Reads the rows of a [table] as transactions, the way [reading] says, and turns what the known
 * apps mean by their words into what this app means: two rows into one transfer, a category called
 * "To 'Savings'" into the other wallet, a corrected balance into a balance adjustment.
 */
class EntryReader(
    private val table: CsvTable,
    private val reading: FileReading,
    now: Long,
    zone: TimeZone = TimeZone.getDefault(),
    /** The currencies of the app. */
    currencies: List<Currency> = emptyList()
) {
    private val app = reading.app

    /** In its own files this app means exactly what it has written. */
    private val isOwn = app == SourceApp.THIS_APP
    private val columns = IntArray(ImportField.entries.size) { reading.columns[ImportField.entries[it]] ?: -1 }
    private val header = reading.headerRow?.let { table.cells(it) }
    private val dates = DateReader(reading.dateOrder, now, zone)
    private val amounts = AmountReader(reading.decimalSign)
    private val marks = CurrencyMarks(reading.currency, currencies)
    private val decimals = currencies.associateTo(HashMap()) { it.code to it.decimals }
    private val hasTwoColumns = ImportField.MONEY_IN in reading.columns || ImportField.MONEY_OUT in reading.columns

    /** Whether what went out has a minus although it has a column of its own. */
    private val outHasMinus: Boolean by lazy {
        val signs = (reading.firstRow until minOf(table.size, reading.firstRow + 1_000))
            .mapNotNull { amounts.read(table.cells(it)[ImportField.MONEY_OUT]) as? FileAmount.Number }.map { it.value.signum() }
        signs.count { it < 0 } * 2 > signs.count { it != 0 }
    }

    /** What a row is for. The word in its type column can say it, or the habits of an app. */
    private enum class Role { ENTRY, TRANSFER, BALANCE }

    private sealed interface Outcome
    private class Failed(val problem: RowProblem) : Outcome
    private class Row(
        val place: Int,
        val line: Int,
        val kind: RowKind?,
        val moment: FileMoment,
        /** With the sign it has in the file. Of two columns, what came in less what went out. */
        val amount: BigDecimal,
        val currency: String
    ) : Outcome {
        var role = Role.ENTRY
        var isIn = false
        var wallet = ""
        var category: FileCategory? = null
        var description = ""
        var tags = emptyList<String>()
        var id: String? = null
        var partNote = ""
        var balance: BigDecimal? = null

        /** The word in the type column that nobody knows. */
        var unknownType: String? = null

        /** Of a transfer: the wallet on the other side, as far as the row tells. */
        var otherWallet = ""
        var receivedAmount: BigDecimal? = null
        var receivedCurrency: String? = null

        /** The row is a whole transfer, not one half. */
        var isWhole = false

        /** And it is seen from the wallet that the money reached. */
        var isArrival = false

        var isPending = false

        /** What was paid for friends as well. */
        var sharedTotal: BigDecimal? = null
    }

    private val unreadable = ArrayList<UnreadableRow>()
    private var unreadableCount = 0
    private val balances = HashMap<FileWallet, BigDecimal>()

    /** [onStep] is told from time to time how much is done, from 0 to 1, and may throw to stop. */
    fun read(onStep: (Float) -> Unit = {}): FileContent {
        if (table.size - reading.firstRow > ImportLimits.MAX_ROWS) throw ImportException(ImportFailure.TOO_MANY_ROWS)
        unreadable.clear()
        unreadableCount = 0
        balances.clear()
        val rows = readRows(onStep)

        val hasMinus = hasTwoColumns || rows.any { it.amount.signum() < 0 }
        val unknownTypes = if (hasMinus) emptyList() else rows.mapNotNull { it.unknownType }.distinct()
        val known = if (unknownTypes.isEmpty()) rows else rows.filter { row ->
            (row.unknownType == null).also { if (!it) refuse(row.place, RowProblem.UNKNOWN_TYPE) }
        }
        decideDirections(known)
        findBalances(known)
        val entries = join(known)
        return FileContent(
            entries = entries,
            unreadable = unreadable.sortedBy { it.line },
            unreadableCount = unreadableCount,
            balances = balances.toMap(),
            unknownTypes = unknownTypes.take(MAX_UNKNOWN_TYPES)
        )
    }

    private operator fun List<String>.get(field: ImportField): String {
        val column = columns[field.ordinal]
        return if (column in indices) this[column] else ""
    }

    private fun refuse(place: Int, problem: RowProblem) {
        unreadableCount++
        if (unreadable.size < MAX_UNREADABLE) {
            val text = table.cells(place).filter { it.isNotEmpty() }.joinToString(" · ").oneLine().cutTo(MAX_ROW_TEXT)
            unreadable.add(UnreadableRow(table.line(place), problem, text))
        }
    }

    private fun readRows(onStep: (Float) -> Unit): List<Row> {
        val rows = ArrayList<Row>(table.size)
        // My Expenses writes a split transaction as its total, marked "*", and its parts, marked "-"
        var split: Row? = null
        var hasParts = false
        var isBalanceTable = false
        for (place in reading.firstRow until table.size) {
            if (place % 2_000 == 0) onStep(place.toFloat() / table.size)
            val cells = table.cells(place)
            // Files that were put together have the names of the columns once more in the middle
            if (cells == header) continue
            if (app == SourceApp.ONE_MONEY && (isBalanceTable || cells.size == 3)) {
                if (isBalanceTable) readBalance(cells)
                isBalanceTable = true
                continue
            }
            val row = when (val outcome = readRow(place, cells)) {
                is Failed -> {
                    refuse(place, outcome.problem)
                    continue
                }
                is Row -> outcome
            }
            if (row.kind == RowKind.LEFT_OUT) continue
            when (if (app == SourceApp.MY_EXPENSES) cells[ImportField.SPLIT] else "") {
                "*" -> {
                    split?.takeIf { !hasParts }?.let { rows.add(it) }
                    split = row
                    hasParts = false
                }
                "-" -> {
                    hasParts = true
                    if (row.wallet.isEmpty()) row.wallet = split?.wallet.orEmpty()
                    if (row.tags.isEmpty()) row.tags = split?.tags.orEmpty()
                    rows.add(row)
                }
                else -> {
                    split?.takeIf { !hasParts }?.let { rows.add(it) }
                    split = null
                    rows.add(row)
                }
            }
        }
        split?.takeIf { !hasParts }?.let { rows.add(it) }
        return rows
    }

    /** Below its transactions 1Money lists its accounts: the name, the balance and the currency. */
    private fun readBalance(cells: List<String>) {
        val balance = amounts.read(cells.getOrElse(1) { "" }) as? FileAmount.Number ?: return
        val currency = marks.inColumn(cells.getOrElse(2) { "" }) ?: reading.currency
        balances[FileWallet(cells[0].name(), currency)] = round(balance.value, currency)
    }

    private fun readRow(place: Int, cells: List<String>): Outcome {
        val dateText = cells[ImportField.DATE]
        if (dateText.isEmpty()) {
            return Failed(if (cells[ImportField.DUE_DATE].isEmpty()) RowProblem.NO_DATE else RowProblem.PLANNED)
        }
        val moment = dates.read(dateText, cells[ImportField.TIME]) ?: return Failed(RowProblem.BAD_DATE)
        if (cells[ImportField.STATUS].let { it.equals("V", ignoreCase = true) || it.equals("void", ignoreCase = true) }) {
            return Failed(RowProblem.CANCELLED)
        }

        val typeWord = cells[ImportField.TYPE]
        val kind = if (typeWord.isEmpty()) null else reading.typeWords[typeWord] ?: RowKinds.of(typeWord)
        val transferAmount = cells[ImportField.TRANSFER_AMOUNT]
        val written = when {
            hasTwoColumns -> null
            kind == RowKind.TRANSFER && transferAmount.isNotEmpty() -> amounts.read(transferAmount)
            else -> amounts.read(cells[ImportField.AMOUNT])
        }
        val exact = if (written == null) {
            val income = amounts.read(cells[ImportField.MONEY_IN])
            val expense = amounts.read(cells[ImportField.MONEY_OUT])
            (problemOf(income) ?: problemOf(expense))?.let { return Failed(it) }
            if (income is FileAmount.Empty && expense is FileAmount.Empty) return Failed(RowProblem.NO_AMOUNT)
            val spent = valueOf(expense)
            valueOf(income) - if (outHasMinus) spent.negate() else spent
        } else {
            problemOf(written)?.let { return Failed(it) }
            if (written is FileAmount.Empty) return Failed(RowProblem.NO_AMOUNT)
            valueOf(written)
        }

        val currencyText = cells[ImportField.CURRENCY]
        val currency = if (currencyText.isEmpty()) {
            (written as? FileAmount.Number)?.mark?.let(marks::ofMark) ?: reading.currency
        } else {
            marks.inColumn(currencyText) ?: return Failed(RowProblem.UNKNOWN_CURRENCY)
        }
        val amount = round(exact, currency)
        if (amount.signum() == 0) return Failed(RowProblem.ZERO_AMOUNT)

        return Row(place, table.line(place), kind, moment, amount, currency).apply {
            if (kind == null && typeWord.isNotEmpty()) unknownType = typeWord
            role = when (kind) {
                RowKind.TRANSFER, RowKind.TRANSFER_IN, RowKind.TRANSFER_OUT -> Role.TRANSFER
                RowKind.BALANCE -> Role.BALANCE
                else -> Role.ENTRY
            }
            wallet = text(cells, ImportField.WALLET).name()
            category = categoryOf(text(cells, ImportField.CATEGORY), text(cells, ImportField.SUBCATEGORY))
            description = joined(text(cells, ImportField.DESCRIPTION), text(cells, ImportField.MORE_DESCRIPTION))
            tags = tagsIn(text(cells, ImportField.TAGS))
            balance = (amounts.read(cells[ImportField.BALANCE]) as? FileAmount.Number)?.let { round(it.value, currency) }
            if (app != null) {
                understand(this, cells)
            } else if (role == Role.TRANSFER || kind == null) {
                otherWallet = cells[ImportField.OTHER_WALLET].name()
                if (otherWallet.isNotEmpty()) role = Role.TRANSFER
            }
            isPending = app == null && (cells.any { PendingWords.isOne(it) } || PendingWords.begins(description))
            // The app names such an entry itself
            if (role == Role.BALANCE && RowKinds.of(description) == RowKind.BALANCE) description = ""
        }
    }

    private fun problemOf(amount: FileAmount): RowProblem? = when (amount) {
        FileAmount.Unreadable -> RowProblem.BAD_AMOUNT
        FileAmount.TooLarge -> RowProblem.AMOUNT_TOO_LARGE
        else -> null
    }

    private fun valueOf(amount: FileAmount): BigDecimal = (amount as? FileAmount.Number)?.value ?: BigDecimal.ZERO

    /** Some programs write "12.299999999999999". Two decimals stay even where the currency usually has none. */
    private fun round(amount: BigDecimal, currency: String): BigDecimal {
        if (isOwn) return amount
        val places = maxOf(decimals.getOrPut(currency) { CurrencyDecimals.of(currency) }, CurrencyDecimals.DEFAULT)
        return if (amount.scale() in 0..places) amount else amount.setScale(amount.scale().coerceIn(0, places), RoundingMode.HALF_UP)
    }

    private fun text(cells: List<String>, field: ImportField): String = if (isOwn) withoutGuards(cells[field]) else cells[field]

    /**
     * In its own exports this app puts an apostrophe in front of "=" and the like, where a
     * spreadsheet would begin to calculate: at the start of a text and after what can end a cell.
     */
    private fun withoutGuards(text: String): String {
        if ('\'' !in text) return text
        return buildString(text.length) {
            var isCellStart = true
            text.forEachIndexed { index, char ->
                val isGuard = isCellStart && char == '\'' && index + 1 < text.length && text[index + 1] in FORMULA_SIGNS
                if (!isGuard) append(char)
                isCellStart = isGuard || char in CELL_ENDS || (isCellStart && char.isWhitespace())
            }
        }
    }

    private fun categoryOf(main: String, sub: String): FileCategory? = when {
        main.isEmpty() && sub.isEmpty() -> null
        sub.isEmpty() || (!isOwn && main.fold() == sub.fold()) -> FileCategory(main.name())
        main.isEmpty() -> FileCategory(sub.name())
        else -> FileCategory(sub.name(), main.name())
    }

    /** Bluecoins puts a space between labels, and My Expenses quotes a tag with a comma in it. */
    private fun tagsIn(text: String): List<String> = when {
        text.isEmpty() -> emptyList()
        app == SourceApp.BLUECOINS -> text.replace(' ', ',').splitIntoTags()
        app == SourceApp.MY_EXPENSES -> text.split('\'').withIndex()
            .joinToString("") { (index, piece) -> if (index % 2 == 0) piece else piece.replace(',', ' ') }.splitIntoTags()
        else -> text.splitIntoTags()
    }

    private fun joined(first: String, second: String): String = when {
        second.isEmpty() || second.equals(first, ignoreCase = true) -> first
        first.isEmpty() -> second
        else -> "$first – $second"
    }.oneLine().cutTo(Limits.DESCRIPTION_LENGTH)

    /** What the known apps mean by what they write. Where that was seen is noted in [KnownFormats]. */
    private fun understand(row: Row, cells: List<String>) {
        val main = cells[ImportField.CATEGORY]
        when (app) {
            SourceApp.THIS_APP -> {
                row.id = cells[ImportField.ENTRY_ID].ifEmpty { null }
                row.partNote = joined(text(cells, ImportField.PART_NOTE), "")
                row.sharedTotal = (amounts.read(cells[ImportField.PAID_FOR_ALL]) as? FileAmount.Number)?.value?.abs()?.takeIf { it.signum() > 0 }
                val other = text(cells, ImportField.OTHER_WALLET)
                if (row.role == Role.TRANSFER && other.isNotEmpty()) {
                    completeTransfer(row, other, cells)
                    row.isArrival = row.amount.signum() > 0
                }
                when (row.category?.name) {
                    "Uncategorized" -> row.category = null
                    // Money lent, for example. Without the debt it belongs to, it only changed the balance
                    in OWN_ADJUSTMENTS -> row.role = Role.BALANCE
                }
            }

            SourceApp.MONEY_LOVER -> when (RowKinds.of(main)) {
                RowKind.TRANSFER, RowKind.TRANSFER_OUT, RowKind.TRANSFER_IN -> row.role = Role.TRANSFER
                RowKind.BALANCE -> row.role = Role.BALANCE
                else -> if (RowKinds.of(row.description) == RowKind.BALANCE) row.role = Role.BALANCE
            }

            SourceApp.MONEFY -> MONEFY_CATEGORY.matchEntire(main)?.let { match ->
                val (word, wallet) = match.destructured
                row.role = if (word == "Initial balance") Role.BALANCE else Role.TRANSFER
                if (row.role == Role.TRANSFER) row.otherWallet = wallet.name()
            }

            SourceApp.BLUECOINS -> row.description = row.description.removeSuffix("[{}]").removeSuffix(" – ").trim()

            SourceApp.MONEY_MANAGER -> when {
                row.role == Role.TRANSFER -> row.otherWallet = main.name()
                RowKinds.of(main) == RowKind.BALANCE -> row.role = Role.BALANCE
            }

            SourceApp.BUDGETBAKERS -> if (cells[ImportField.IS_TRANSFER].equals("true", ignoreCase = true)) row.role = Role.TRANSFER

            SourceApp.SPENDEE -> Unit

            SourceApp.ONE_MONEY -> {
                // One column holds the second account of a transfer and the category of everything else
                val other = cells[ImportField.OTHER_WALLET]
                if (row.role == Role.TRANSFER) {
                    completeTransfer(row, other, cells)
                } else {
                    // "Transport (Bus)"
                    val sub = other.lastIndexOf(" (").takeIf { it > 0 && other.endsWith(")") }
                    row.category =
                        if (sub == null) categoryOf(other, "") else categoryOf(other.substring(0, sub), other.substring(sub + 2, other.length - 1))
                }
            }

            SourceApp.CASHEW -> if (RowKinds.of(main) == RowKind.BALANCE) {
                val arrow = CASHEW_ARROW.find(cells[ImportField.MORE_DESCRIPTION])
                row.role = if (arrow == null) Role.BALANCE else Role.TRANSFER
                if (arrow != null) {
                    val names = listOf(arrow.groupValues[1].name(), arrow.groupValues[2].name())
                    row.otherWallet = names.firstOrNull { it != row.wallet }?.takeIf { row.wallet in names }.orEmpty()
                    row.description = cells[ImportField.DESCRIPTION].oneLine()
                }
            }

            SourceApp.IVY_WALLET -> when {
                row.role == Role.TRANSFER -> completeTransfer(row, cells[ImportField.OTHER_WALLET], cells)
                RowKinds.of(cells[ImportField.DESCRIPTION]) == RowKind.BALANCE -> row.role = Role.BALANCE
            }

            SourceApp.MY_EXPENSES -> {
                if (main.startsWith("[") && main.endsWith("]")) {
                    row.role = Role.TRANSFER
                    row.otherWallet = main.removeSurrounding("[", "]").name()
                } else if (" > " in main) {
                    row.category = categoryOf(main.substringBefore(" > "), main.substringAfter(" > "))
                }
            }

            null -> Unit
        }
    }

    private fun completeTransfer(row: Row, otherWallet: String, cells: List<String>) {
        row.isWhole = true
        row.otherWallet = otherWallet.name()
        row.receivedCurrency = marks.inColumn(cells[ImportField.OTHER_CURRENCY])
        row.receivedAmount = (amounts.read(cells[ImportField.OTHER_AMOUNT]) as? FileAmount.Number)
            ?.let { round(it.value.abs(), row.receivedCurrency ?: row.currency) }
            // So little can be worth nothing in the other currency. Elsewhere a zero only fills the cell
            ?.takeIf { it.signum() > 0 || isOwn }
    }

    /**
     * Some apps write expenses with a minus and some without. The way most of them are written is
     * the usual one, and an expense with the other sign is money that came back.
     */
    private fun decideDirections(rows: List<Row>) {
        fun countMinus(kind: RowKind) = rows.count { it.kind == kind && it.amount.signum() < 0 }
        val expensesHaveMinus = countMinus(RowKind.EXPENSE) * 2 >= rows.count { it.kind == RowKind.EXPENSE }
        val incomeHasMinus = countMinus(RowKind.INCOME) * 2 > rows.count { it.kind == RowKind.INCOME }
        // Without any minus the money of a transfer goes from the first wallet to the second
        val transfersHaveMinus = app != null || hasTwoColumns || rows.any { it.role == Role.TRANSFER && it.amount.signum() < 0 }
        for (row in rows) {
            val hasMinus = row.amount.signum() < 0
            row.isIn = when {
                row.kind == RowKind.INCOME -> hasMinus == incomeHasMinus
                row.kind == RowKind.EXPENSE -> hasMinus != expensesHaveMinus
                row.kind == RowKind.TRANSFER_IN -> true
                row.kind == RowKind.TRANSFER_OUT -> false
                row.otherWallet.isNotEmpty() && !transfersHaveMinus -> false
                else -> hasMinus == reading.plainIsExpense
            }
        }
    }

    /**
     * Banks write the balance next to each row. It is believed only when the rows lead from one
     * balance to the next, and then the newest one is what is in the wallet.
     */
    private fun findBalances(rows: List<Row>) {
        if (ImportField.BALANCE !in reading.columns) return
        for ((wallet, own) in rows.filter { it.balance != null }.groupBy { FileWallet(it.wallet, it.currency) }) {
            fun leads(from: Row, to: Row): Boolean {
                val change = if (to.isIn) to.amount.abs() else to.amount.abs().negate()
                return (from.balance!! + change).compareTo(to.balance) == 0
            }
            val steps = own.zipWithNext()
            val newestIsLast = steps.count { (first, second) -> leads(first, second) }
            val newestIsFirst = steps.count { (first, second) -> leads(second, first) }
            val enough = steps.size * 9
            when {
                steps.isEmpty() -> Unit
                newestIsLast * 10 >= enough && newestIsLast >= newestIsFirst -> balances[wallet] = own.last().balance!!
                newestIsFirst * 10 >= enough -> balances[wallet] = own.first().balance!!
            }
        }
    }

    /** Puts the rows of each transfer together, and gives every entry its wallets and its time. */
    private fun join(rows: List<Row>): List<FileEntry> {
        val wallets = HashMap<FileWallet, FileWallet>()
        fun walletOf(name: String, currency: String) = FileWallet(name, currency).let { wallets.getOrPut(it) { it } }
        val currencies = HashMap<String, String>()
        rows.forEach { currencies.putIfAbsent(it.wallet.fold(), it.currency) }

        // Rows of one day keep their order, although the file has no time of day
        val newestFirst = rows.size > 1 && rows.first().moment.millis > rows.last().moment.millis
        val times = rows.withIndex().associate { (index, row) ->
            row to if (row.moment.hasTime) row.moment.millis else row.moment.millis + if (newestFirst) rows.size - index else index
        }

        val legs = rows.filter { it.role == Role.TRANSFER && !it.isWhole }.associateBy { row ->
            // Cashew may write the name of a wallet with its currency behind it
            val isKnownName = app != SourceApp.CASHEW || row.otherWallet.fold() in currencies
            TransferLeg(
                row = row.place,
                isOut = !row.isIn,
                wallet = walletOf(row.wallet, row.currency),
                amount = row.amount.abs(),
                millis = row.moment.millis,
                otherWallet = if (isKnownName) row.otherWallet else ""
            )
        }
        val pairs = TransferPairs.find(legs.keys.toList()).entries.associate { (out, into) -> legs.getValue(out) to legs.getValue(into) }
        val arrivals = pairs.values.toSet()

        val entries = ArrayList<FileEntry>(rows.size)
        var before: Row? = null
        for (row in rows) {
            if (row in arrivals) continue
            val first = before
            before = row
            if (first != null && row.isSplitWith(first)) {
                entries[entries.lastIndex] = entries.last().with(row, first)
                continue
            }
            val wallet = walletOf(row.wallet, row.currency)
            val arrival = pairs[row]
            val other = when {
                arrival != null -> walletOf(arrival.wallet, arrival.currency)
                row.role != Role.TRANSFER || row.otherWallet.isEmpty() -> null
                else -> walletOf(row.otherWallet, row.receivedCurrency ?: currencies[row.otherWallet.fold()] ?: row.currency)
            }
            // How much of another currency arrived has to be in the file, else only this side is known
            val received = arrival?.amount?.abs() ?: row.receivedAmount
            val isTransfer = other != null && (received != null || other.currency == wallet.currency)
            if (isTransfer && other == wallet) {
                refuse(row.place, RowProblem.SAME_WALLET)
                continue
            }
            val turnsAround = isTransfer && row.isIn && arrival == null && (row.isArrival || !row.isWhole)
            val sent = received?.takeIf { row.isArrival } ?: row.amount.abs()
            val arrived = if (row.isArrival) row.amount.abs() else received
            entries.add(
                FileEntry(
                    line = if (arrival == null) row.line else minOf(row.line, arrival.line),
                    time = times.getValue(row),
                    kind = when {
                        isTransfer -> EntryKind.TRANSFER
                        // A bank calls it a transfer when money goes to somebody else as well
                        row.role == Role.ENTRY || (row.role == Role.TRANSFER && app == null) ->
                            if (row.isIn) EntryKind.INCOME else EntryKind.EXPENSE
                        else -> if (row.isIn) EntryKind.BALANCE_UP else EntryKind.BALANCE_DOWN
                    },
                    amount = if (isTransfer) sent else row.amount.abs(),
                    wallet = if (turnsAround) other else wallet,
                    toWallet = if (!isTransfer) null else if (turnsAround) wallet else other,
                    receivedAmount = arrived?.takeIf { isTransfer && (other.currency != wallet.currency || it.compareTo(sent) != 0) },
                    category = row.category.takeIf { row.role == Role.ENTRY || (row.role == Role.TRANSFER && app == null && !isTransfer) },
                    description = if (arrival == null) row.description else descriptionOf(row, arrival),
                    tags = if (arrival == null) row.tags else (row.tags + arrival.tags).tidyTags(),
                    id = row.id,
                    isPending = row.isPending,
                    sharedTotal = if (row.isPaidByOthers) (row.sharedTotal ?: row.amount.abs()).max(row.amount.abs()) else row.sharedTotal,
                    isPaidByOthers = row.isPaidByOthers
                )
            )
        }
        return entries
    }

    /**
     * This app writes a row for each category of a transaction, one after the other. If somebody has sorted the table, or
     * put two of them together, they are not next to each other any more: then each row is a transaction by itself.
     */
    private fun Row.isSplitWith(before: Row): Boolean = isOwn && id != null && id == before.id &&
        role == Role.ENTRY && before.role == Role.ENTRY && isIn == before.isIn && wallet == before.wallet && currency == before.currency &&
        moment.millis == before.moment.millis

    /** This app leaves the wallet empty only where somebody else has paid. A table without that column says nothing about it. */
    private val Row.isPaidByOthers: Boolean
        get() = false && isOwn && role == Role.ENTRY && !isIn && wallet.isEmpty() && ImportField.WALLET in reading.columns

    private fun FileEntry.with(row: Row, before: Row): FileEntry = copy(
        amount = amount + row.amount.abs(),
        sharedTotal = sharedTotal?.max(amount + row.amount.abs()),
        parts = parts.ifEmpty { listOf(FilePart(before.category, amount, before.partNote)) } + FilePart(row.category, row.amount.abs(), row.partNote)
    )

    /** Both rows of a transfer have a note. When an app has written them itself they only repeat the names of the wallets. */
    private fun descriptionOf(out: Row, into: Row): String = when {
        out.description == into.description || into.description.isEmpty() -> out.description
        out.description.isEmpty() -> into.description
        app == SourceApp.MONEY_LOVER || app == SourceApp.CASHEW -> ""
        else -> out.description
    }

    private fun String.name(): String = oneLine().cutTo(Limits.NAME_LENGTH)

    /** Line breaks and tabs become a space, together with the spaces around them. */
    private fun String.oneLine(): String {
        if (none { it in BREAKS }) return this
        val line = StringBuilder(length)
        var start = 0
        while (start < length) {
            var end = start
            while (end < length && this[end].isWhitespace()) end++
            if ((start until end).any { this[it] in BREAKS }) line.append(' ') else line.append(this, start, end)
            if (end < length) line.append(this[end])
            start = end + 1
        }
        return line.toString().trim()
    }

    private companion object {
        const val MAX_UNREADABLE = 200
        const val MAX_UNKNOWN_TYPES = 8
        const val MAX_ROW_TEXT = 160

        // Plain loops look for these. A pattern can take very long on a text that was made for it
        const val BREAKS = "\n\r\t"
        const val CELL_ENDS = ";|,\t\r\n"
        const val FORMULA_SIGNS = "=+-@\uFF1D\uFF0B\uFF0D\uFF20"

        val MONEFY_CATEGORY = Regex("(To|From|Initial balance) '(.*)'")
        val CASHEW_ARROW = Regex("^(.+) [→←] (.+)$", RegexOption.MULTILINE)

        /** Categories of this app that stand for a changed balance, by the names they are exported with. */
        val OWN_ADJUSTMENTS = SystemCategories.all().filter { it.type != TransactionType.TRANSFER }.map { it.name }.toSet()
    }
}
