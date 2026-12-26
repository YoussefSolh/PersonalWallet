package com.youssefsolh.personalwallet.domain.importing

/**
 * Turns the two other kinds of files that banks offer, OFX (also called QFX) and QIF, into a table, so that everything after
 * that is the same as for any table.
 *
 * Such a file comes from outside, so this only looks for the few marks it knows, one after the other. Nothing is nested,
 * nothing in the file can define or fetch anything, and what is not known is passed over. A file that brings definitions
 * of its own is refused.
 */
internal object StatementFiles {

    /** The table in [text], or null when it is neither of the two. */
    fun toTable(text: String): String? {
        val start = text.take(BEGINNING).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        return when {
            isOfx(start) -> ofx(text)
            QIF_MARKS.any { start.startsWith(it, ignoreCase = true) } -> qif(text)
            else -> null
        }
    }

    private fun isOfx(start: String): Boolean = start.startsWith("OFXHEADER", ignoreCase = true) ||
        start.startsWith("<OFX>", ignoreCase = true) ||
        start.startsWith("<?", ignoreCase = true) && (start.contains("<?OFX", ignoreCase = true) || start.contains("<OFX>", ignoreCase = true))

    private class Row(
        val date: String,
        val amount: String,
        val description: String,
        val more: String = "",
        val category: String = "",
        val currency: String = "",
        val account: String = "",
        val balance: String = ""
    ) {
        fun of(account: String) = Row(date, amount, description, more, category, currency, account, balance)
    }

    // OFX

    /** Two accounts can end in the same four signs, and a bank can give one number to a checking and a savings account. */
    private class Account(val number: String = "", val bank: String = "", var type: String = "")

    /**
     * Four signs are enough to tell most accounts apart, and nobody needs the whole number here. Where they are not,
     * there are as many as it takes, so that the name of an account does not depend on the order in the file.
     */
    private fun namesOf(accounts: Collection<Account>): Map<Account, String> {
        fun idOf(account: Account) = account.bank + account.number
        val names = HashMap<Account, String>()
        for (alike in accounts.groupBy { it.number.takeLast(SHOWN_SIGNS) }.values) {
            val ids = alike.map(::idOf).distinct()
            val length = if (ids.size == 1) SHOWN_SIGNS else (SHOWN_SIGNS..ids.maxOf { it.length }).first { length -> ids.distinctBy { it.takeLast(length) }.size == ids.size }
            val types = alike.groupBy(::idOf).mapValues { (_, same) -> same.map { it.type }.distinct().size }
            for (account in alike) {
                val end = if (ids.size == 1) account.number.takeLast(length) else idOf(account).takeLast(length)
                names[account] = if (types.getValue(idOf(account)) > 1) "$end ${account.type.lowercase()}".trim() else end
            }
        }
        return names
    }

    private fun ofx(text: String): String {
        if (DEFINITIONS.any { text.contains(it, ignoreCase = true) }) throw ImportException(ImportFailure.NOT_A_TABLE)
        val rows = ArrayList<Row>()
        // The account of each row
        val accounts = ArrayList<Account>()
        var bank = ""
        var account = Account()
        var currency = ""
        var firstOfStatement = 0
        var values: HashMap<String, String>? = null
        var isLedger = false
        var ledger: String? = null
        var position = text.indexOf('<')

        fun finishStatement() {
            ledger?.let { writeBalances(rows, firstOfStatement, it) }
            firstOfStatement = rows.size
            ledger = null
        }

        while (position in 0 until text.length) {
            // Looking further than a name can reach would take forever in a file of nothing but "<"
            val end = (position + 1..minOf(position + LONGEST_NAME, text.length - 1)).firstOrNull { text[it] == '>' }
            if (end == null) {
                position = text.indexOf('<', position + 1)
                continue
            }
            val name = text.substring(position + 1, end).trim().uppercase()
            val next = text.indexOf('<', end + 1).let { if (it < 0) text.length else it }
            when (name) {
                "STMTTRN" -> values = HashMap()
                "/STMTTRN" -> {
                    values?.let {
                        rows += ofxRow(it, currency)
                        accounts += account
                    }
                    if (rows.size > ImportLimits.MAX_ROWS) throw ImportException(ImportFailure.TOO_MANY_ROWS)
                    values = null
                }
                "STMTRS", "CCSTMTRS" -> {
                    finishStatement()
                    account = Account()
                    bank = ""
                }
                "/STMTRS", "/CCSTMTRS" -> finishStatement()
                "CURDEF" -> currency = value(text, end + 1, next).uppercase().takeIf { it.length == 3 }.orEmpty()
                "BANKID" -> if (values == null) bank = value(text, end + 1, next)
                "ACCTID" -> if (values == null) account = Account(value(text, end + 1, next), bank)
                "ACCTTYPE" -> if (values == null) account.type = value(text, end + 1, next)
                "LEDGERBAL" -> isLedger = true
                "AVAILBAL", "/LEDGERBAL" -> isLedger = false
                "BALAMT" -> if (isLedger) ledger = value(text, end + 1, next)
                in OFX_FIELDS -> values?.putIfAbsent(name, value(text, end + 1, next))
            }
            position = if (next < text.length) next else -1
        }
        finishStatement()
        val names = namesOf(accounts.toSet())
        val named = rows.mapIndexed { index, row -> row.of(names.getValue(accounts[index])) }
        return write(named, isAccountNeeded = names.values.toSet().size > 1)
    }

    private fun ofxRow(values: Map<String, String>, currency: String): Row {
        val name = values["NAME"].orEmpty()
        val memo = values["MEMO"].orEmpty()
        return Row(
            // The day the bank has written. The time and its zone behind it could only make another day of it
            date = values["DTPOSTED"].orEmpty().take(8).let { if (it.length == 8 && it.all(::isDigit)) "${it.take(4)}-${it.substring(4, 6)}-${it.takeLast(2)}" else it },
            amount = plainAmount(values["TRNAMT"].orEmpty()),
            description = name.ifEmpty { memo },
            more = memo.takeIf { name.isNotEmpty() && it != name }.orEmpty(),
            currency = currency
        )
    }

    /**
     * The balance at the end, and from there back to the first line, because that is how a table has it. Lines of one day may
     * stand in any order, so only the last number is one of the bank's own.
     */
    private fun writeBalances(rows: MutableList<Row>, from: Int, ledger: String) {
        var balance = plainAmount(ledger).toBigDecimalOrNull() ?: return
        if (rows.size == from) return
        val isNewestFirst = rows[from].date > rows.last().date
        val order = if (isNewestFirst) from until rows.size else (from until rows.size).reversed()
        for (index in order) {
            val row = rows[index]
            rows[index] = Row(row.date, row.amount, row.description, row.more, row.category, row.currency, row.account, balance.toPlainString())
            balance -= row.amount.toBigDecimalOrNull() ?: return
        }
    }

    /** OFX has no thousands, and a point or a comma for the decimals. What is no plain number stays as it is, and is told to the user. */
    private fun plainAmount(text: String): String = text.replace(',', '.').takeIf { PLAIN.matches(it) }?.removePrefix("+") ?: text

    private fun value(text: String, start: Int, end: Int): String =
        withoutEntities(text.substring(start, minOf(end, start + ImportLimits.MAX_CELL_LENGTH)).trim())

    /** The five signs that can't stand for themselves, and letters by their number. Once, so that nothing grows. */
    private fun withoutEntities(text: String): String {
        if ('&' !in text) return text
        return ENTITY.replace(text) { match ->
            val name = match.groupValues[1]
            val code = when {
                name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)
                name.startsWith("#") -> name.drop(1).toIntOrNull()
                else -> NAMED[name.lowercase()]
            }
            if (code != null && code in 0x20..0x10FFFF && code !in 0xD800..0xDFFF) String(Character.toChars(code)) else match.value
        }
    }

    // QIF

    /** Each line begins with a letter that says what it is, and "^" ends a transaction. */
    private fun qif(text: String): String {
        val rows = ArrayList<Row>()
        val accounts = HashSet<String>()
        var isTransactions = false
        var isAccount = false
        var account = ""
        val fields = HashMap<Char, String>()
        fun finish() {
            when {
                isAccount -> account = fields['N'].orEmpty()
                isTransactions && fields.isNotEmpty() -> {
                    accounts += account
                    rows += Row(
                        date = qifDate(fields['D'].orEmpty()),
                        amount = fields['T'] ?: fields['U'].orEmpty(),
                        description = fields['P'] ?: fields['M'].orEmpty(),
                        more = fields['M'].orEmpty().takeIf { 'P' in fields && it != fields['P'] }.orEmpty(),
                        // In brackets it is the other account of a transfer
                        category = fields['L'].orEmpty().takeIf { !it.startsWith("[") }.orEmpty().substringBefore('/').substringBefore(':'),
                        account = account
                    )
                    if (rows.size > ImportLimits.MAX_ROWS) throw ImportException(ImportFailure.TOO_MANY_ROWS)
                }
            }
            fields.clear()
        }
        var start = 0
        while (start < text.length) {
            var end = start
            while (end < text.length && text[end] != '\n' && text[end] != '\r') end++
            val line = text.substring(start, minOf(end, start + ImportLimits.MAX_CELL_LENGTH)).trim().trimStart('\uFEFF')
            start = end + 1
            when {
                line.isEmpty() -> Unit
                line[0] == '!' -> {
                    fields.clear()
                    val mark = line.lowercase()
                    isAccount = mark.startsWith("!account")
                    if (mark.startsWith("!type:")) isTransactions = mark.removePrefix("!type:").trim() in QIF_ACCOUNTS else if (isAccount) isTransactions = false
                }
                line[0] == '^' -> finish()
                line[0] in QIF_FIELDS -> fields.putIfAbsent(line[0], line.drop(1).trim())
            }
        }
        // Some programs leave out the last "^"
        if (fields.containsKey('D')) finish()
        return write(rows, isAccountNeeded = accounts.size > 1)
    }

    /** "3/ 4'26" stands for the third or the fourth month of 2026. */
    private fun qifDate(text: String): String {
        val date = text.filterNot { it == ' ' }
        val mark = date.indexOf('\'')
        if (mark < 0) return date
        val year = date.substring(mark + 1)
        return date.substring(0, mark) + "/" + if (year.length <= 2) "20" + year.padStart(2, '0') else year
    }

    // The table

    private fun write(rows: List<Row>, isAccountNeeded: Boolean): String {
        if (rows.isEmpty()) throw ImportException(ImportFailure.EMPTY)
        val columns = buildList<Pair<String, (Row) -> String>> {
            add(DATE to { it.date })
            add(AMOUNT to { it.amount })
            add(PAYEE to { it.description })
            if (rows.any { it.more.isNotEmpty() }) add(MEMO to { it.more })
            if (rows.any { it.category.isNotEmpty() }) add(CATEGORY to { it.category })
            if (rows.any { it.currency.isNotEmpty() }) add(CURRENCY to { it.currency })
            if (rows.any { it.balance.isNotEmpty() }) add(BALANCE to { it.balance })
            if (isAccountNeeded) add(ACCOUNT to { it.account })
        }
        return buildString {
            columns.joinTo(this, ",") { it.first }
            append('\n')
            for (row in rows) {
                columns.joinTo(this, ",") { (_, text) -> "\"" + text(row).replace("\"", "\"\"") + "\"" }
                append('\n')
            }
        }
    }

    /** What is in the columns of such a table, or null when [names] are those of another one. */
    fun columns(names: List<String>): Map<ImportField, Int>? {
        if (names.take(3) != listOf(DATE, AMOUNT, PAYEE) || names.any { it !in FIELDS }) return null
        return names.withIndex().associate { (index, name) -> FIELDS.getValue(name) to index }
    }

    private fun isDigit(char: Char) = char in '0'..'9'

    private const val DATE = "Date"
    private const val AMOUNT = "Amount"
    private const val PAYEE = "Payee"
    private const val MEMO = "Memo"
    private const val CATEGORY = "Category"
    private const val CURRENCY = "Currency"
    private const val BALANCE = "Balance"
    private const val ACCOUNT = "Account"
    private val FIELDS = mapOf(
        DATE to ImportField.DATE, AMOUNT to ImportField.AMOUNT, PAYEE to ImportField.DESCRIPTION, MEMO to ImportField.MORE_DESCRIPTION,
        CATEGORY to ImportField.CATEGORY, CURRENCY to ImportField.CURRENCY, BALANCE to ImportField.BALANCE, ACCOUNT to ImportField.WALLET
    )
    private const val BEGINNING = 2_000
    private const val SHOWN_SIGNS = 4

    /** A mark with a longer name is none that is known here. */
    private const val LONGEST_NAME = 40
    private val DEFINITIONS = listOf("<!DOCTYPE", "<!ENTITY", "<![CDATA[")
    private val OFX_FIELDS = setOf("DTPOSTED", "TRNAMT", "NAME", "MEMO")
    private val PLAIN = Regex("[+-]?\\d{0,30}(\\.\\d{0,30})?")
    private val ENTITY = Regex("&(#[xX]?[0-9A-Fa-f]{1,6}|[A-Za-z]{2,4});")
    private val NAMED = mapOf("amp" to '&'.code, "lt" to '<'.code, "gt" to '>'.code, "quot" to '"'.code, "apos" to '\''.code, "nbsp" to ' '.code)
    private val QIF_MARKS = listOf("!Type:", "!Account", "!Option:", "!Clear:")
    private val QIF_ACCOUNTS = setOf("bank", "cash", "ccard", "oth a", "oth l")
    private const val QIF_FIELDS = "DTUPMLN"
}
