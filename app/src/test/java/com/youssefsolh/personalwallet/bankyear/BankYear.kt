package com.youssefsolh.personalwallet.bankyear

import com.youssefsolh.personalwallet.data.repository.EntryHistoryImpl
import com.youssefsolh.personalwallet.domain.importing.DateOrder
import com.youssefsolh.personalwallet.domain.importing.EntryKind
import com.youssefsolh.personalwallet.domain.importing.FileContent
import com.youssefsolh.personalwallet.domain.importing.FileReading
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportSamples
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.loans.LoanDetails
import com.youssefsolh.personalwallet.domain.loans.LoanTerms
import com.youssefsolh.personalwallet.domain.matching.AnsweredPayment
import com.youssefsolh.personalwallet.domain.matching.BankGroups
import com.youssefsolh.personalwallet.domain.matching.BankLine
import com.youssefsolh.personalwallet.domain.matching.Doubt
import com.youssefsolh.personalwallet.domain.matching.GroupAnswer
import com.youssefsolh.personalwallet.domain.matching.LineAnswer
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.domain.matching.MatchStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.MissingLine
import com.youssefsolh.personalwallet.domain.matching.OpenPayments
import com.youssefsolh.personalwallet.domain.matching.OwnUnit
import com.youssefsolh.personalwallet.domain.matching.RememberedReading
import com.youssefsolh.personalwallet.domain.matching.SaveStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.Statement
import com.youssefsolh.personalwallet.domain.matching.StatementAnswers
import com.youssefsolh.personalwallet.domain.matching.UnclearGroup
import com.youssefsolh.personalwallet.domain.matching.UndoStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.accounts
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.matching.MatchResult
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.random.Random

/** Some months of a household. The bank's books are kept here, and the app only gets to see its files. */
class BankYear(private val app: AppWithoutScreens, private val seed: Int, private val style: Style) {

    /** What this household does, so that one habit after the other can be left out. */
    class Style(
        val months: Int = 5,
        /** Whether whoever answers knows exactly which of equal amounts is which, or goes by the days. */
        val knowsWhich: Boolean = true,
        val overlap: Boolean = true,
        val balance: Boolean? = null,
        val tips: Boolean = true,
        val cash: Boolean = true,
        /** The day on which the app is used for the first time. The balance of the bank on that morning is entered. */
        val joins: Int = 1,
        val backdates: Boolean = true,
        /** Remembers what an earlier statement was found with, whatever the page says about it. */
        val careful: Boolean = false
    )

    class Report {
        val found = LinkedHashMap<String, MutableList<String>>()
        var statements = 0
        var lines = 0
        var undone = 0
        var questions = 0
        fun add(kind: String, text: String) { found.getOrPut(kind) { ArrayList() } += text }
    }

    private val random = Random(seed)
    private fun chance(percent: Int) = random.nextInt(100) < percent
    private val firstDate = LocalDate.of(2026, 1, 1).plusMonths((seed % 5).toLong())
    private fun date(day: Int): LocalDate = firstDate.plusDays((day - 1).toLong())
    private fun number(day: Int): Long = date(day).toEpochDay()
    private fun dayOf(number: Long): Int = (number - firstDate.toEpochDay()).toInt() + 1
    private fun moment(day: Int, hour: Int = 12): Long = LocalDays.start(number(day)) + hour * 3_600_000L
    private val lastDay = (firstDate.plusMonths(style.months.toLong()).toEpochDay() - firstDate.toEpochDay()).toInt()

    // The bank

    private class Line(val event: Event, val day: Int, val change: BigDecimal, val text: String, val order: Int)
    private class Event(val n: Int, val kind: String, val day: Int, val words: String) {
        val lines = LinkedHashMap<String, Line>()
        /** For planned ones: the rule and the number of the date. */
        var rule: String? = null
        var index = 0
        override fun toString() = "$kind#$n d$day " + lines.entries.joinToString { "${it.key} ${it.value.change} on ${it.value.day}" }
    }

    private val events = ArrayList<Event>()
    private var orders = 0
    private val atFirst = mapOf(BANK to BigDecimal("3000.00"), SAVINGS to BigDecimal("500.00"), CARD to BigDecimal("0.00"))
    private val opening by lazy { atFirst.mapValues { (account, balance) -> balance + events.mapNotNull { it.lines[account] }.filter { it.day < style.joins }.fold(BigDecimal.ZERO) { sum, it -> sum + it.change } } }

    private fun event(kind: String, day: Int, words: String): Event = Event(events.size + 1, kind, day, words).also { events += it }
    private fun Event.at(account: String, day: Int, change: String, text: String): Event = apply { lines[account] = Line(this, day, BigDecimal(change), text, orders++) }
    private fun businessDay(day: Int): Int {
        var d = maxOf(2, day)
        while (date(d).dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }) d++
        return d
    }
    private fun cents(from: Int, until: Int): String = random.nextInt(from, until).let { "${it / 100}.${(it % 100).toString().padStart(2, '0')}" }
    private fun dayInMonth(month: Int, day: Int): Int = dayOf(firstDate.plusMonths(month.toLong()).withDayOfMonth(day).toEpochDay())

    // The app

    private val words = ImportSamples.builtInNames
    private val openPayments = OpenPayments(app.recurring, app.wallets, app.circles, app.loans, app.loanUseCase, app.answerBill, app.undoAddedBill, app.circleUseCase, app.observeCard)
    private val matchStatement = MatchStatementUseCase(
        app.wallets, app.categories, app.currencies, app.transactions, app.imports, EntryHistoryImpl(app.database.entryHistoryDao(), app.owner),
        app.listTransactions, { words }, BankGroups(app.debts, app.loans), openPayments
    )
    private val saveStatement = SaveStatementUseCase(app.transactions, app.wallets, app.addTransaction, app.updateTransaction, openPayments, app.runner)
    private val undoStatement = UndoStatementUseCase(app.transactions, app.wallets, app.deleteTransaction, app.undoSaved, openPayments, app.runner)

    /** What a transaction stands for, by its id: the event, and the transactions that are one line with it. */
    private class Tag(val event: Event, val unit: Int, val by: String)
    private val tags = HashMap<String, Tag>()
    private var units = 0
    private fun tag(ids: Collection<String>, event: Event, by: String) { units++; ids.forEach { tags[it] = Tag(event, units, by) } }

    /** By the account: transactions that a statement was found with. */
    private val consumed = HashMap<String, HashSet<String>>()
    private val history = ArrayList<String>()
    /** By the account and the first id. */
    private val standsFor = HashMap<Pair<String, String>, Event>()
    private val twice = HashSet<BigDecimal>()
    private val doubtOf = HashMap<Event, String?>()
    private val lastLine = HashMap<String, Int>()
    private val everShown = HashMap<String, String>()
    val report = Report()
    private var now = 0L
    private var today = 1

    private suspend fun stored(): List<Transaction> = app.transactions.getAllTransactions().first()
    private suspend fun hasEntry(event: Event): Boolean = stored().any { tags[it.id]?.event == event }

    private val powerText = if (chance(25)) "E ON 4711 DD" else "CITY POWER CO"
    private val cashDays = random.nextInt(4, 9)
    private val coffeeShare = random.nextInt(15, 70)
    private val slowness = random.nextInt(1, 4)

    private fun imagine() {
        var groceries: Event? = null
        for (day in 2..lastDay) {
            fun lag() = businessDay(day + random.nextInt(0, slowness + 1))
            if (chance(coffeeShare)) event("coffee", day, listOf("Coffee", "coffee", "").random(random)).at(BANK, lag(), "-3.50", "CORNER CAFE 12")
            if (chance(35)) {
                val shop = listOf("ALDI", "LIDL", "SHELL", "IKEA", "PHARMACY PLUS").random(random)
                groceries = event("shop", day, if (chance(50)) shop.lowercase() else "Groceries").at(BANK, lag(), "-" + cents(400, 9000), "$shop ${random.nextInt(100, 999)}")
            }
            if (chance(5)) event("dinner", day, "Dinner").at(BANK, lag(), "-" + cents(1800, 9000), "TRATTORIA ROMA")
            if (chance(4)) event("shared", day, "Dinner with friends").at(BANK, lag(), "-" + cents(4000, 9000), "STEAKHOUSE")
            if (chance(2)) groceries?.let { event("refund", day, "Refund").at(BANK, lag(), it.lines.getValue(BANK).change.negate().toPlainString(), "REFUND") }
            if (style.cash && day % cashDays == 3) event("cash", day, "").at(BANK, lag(), "-50.00", "ATM 0443 CASH")
            if (chance(12)) event("card", day, "Online").at(CARD, businessDay(day + random.nextInt(1, 3)), "-" + cents(500, 9900), "WEB STORE ${random.nextInt(100, 999)}")
            if (chance(8)) event("card", day, "Snack").at(CARD, businessDay(day + random.nextInt(0, 3)), "-7.90", "SNACK BAR")
        }
        for (month in 0 until style.months) {
            fun planned(rule: String, day: Int, post: Int, change: String, text: String) =
                event(rule, day, rule).at(BANK, businessDay(post), change, text).also { it.rule = rule; it.index = month }
            val salary = dayInMonth(month, 27)
            planned("Salary", salary, (salary downTo salary - 2).first { !isWeekend(it) }, "2500.00", "ACME PAYROLL")
            val rent = dayInMonth(month, 2)
            planned("Rent", rent, rent + random.nextInt(0, 2), "-700.00", "HOUSING LTD RENT")
            val power = dayInMonth(month, POWER_DAY)
            planned("Power", power, power + random.nextInt(-3, 4), "-" + cents(5500, 12000), powerText)
            val phone = dayInMonth(month, PHONE_DAY)
            planned("Phone", phone, phone + random.nextInt(-2, 3), if (chance(50)) "-30.00" else "-" + cents(3001, 3900), "MOBILE PHONE BILL")
            planned("Netflix", dayInMonth(month, 5), dayInMonth(month, 5) + random.nextInt(0, 3), "-9.99", "NETFLIX.COM")
            planned("Spotify", dayInMonth(month, 7), dayInMonth(month, 7) + random.nextInt(0, 3), "-9.99", "SPOTIFY AB")
            planned("Loan", dayInMonth(month, 12), dayInMonth(month, 12) + random.nextInt(0, 2), "-150.03", "CAR LOAN 0815")
            val moved = dayInMonth(month, 28)
            event("saving", moved, "").at(BANK, businessDay(moved), "-200.00", "TRANSFER TO SAVINGS").at(SAVINGS, businessDay(moved) + random.nextInt(0, 2), "200.00", "FROM CHECKING")
            event("interest", moved, "Interest").at(SAVINGS, businessDay(moved), cents(100, 300), "INTEREST PAID")
            if (month > 0) {
                val spent = events.filter { it.kind == "card" && it.lines.getValue(CARD).day in dayInMonth(month - 1, 1) until dayInMonth(month, 1) }
                    .fold(BigDecimal.ZERO) { sum, it -> sum - it.lines.getValue(CARD).change }
                if (spent.signum() > 0) {
                    val due = dayInMonth(month, 18)
                    event("cardbill", due, "").at(BANK, businessDay(due), "-" + spent.toPlainString(), "GOLD CARD PAYMENT").at(CARD, businessDay(due) + random.nextInt(0, 2), spent.toPlainString(), "PAYMENT RECEIVED")
                }
            }
        }
    }

    private fun isWeekend(day: Int) = date(day).dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }

    private suspend fun begin() {
        app.addCurrency(Currency("USD", "US Dollar", "$")).getOrThrow()
        val start = moment(style.joins, 8)
        fun wallet(id: String, name: String, balance: BigDecimal) = Wallet(id = id, name = name, balance = balance, openingBalance = balance, currency = "USD", createdAt = start)
        app.wallets.insertWallet(wallet(BANK, "Checking", opening.getValue(BANK)))
        app.wallets.insertWallet(wallet(SAVINGS, "Savings", opening.getValue(SAVINGS)))
        app.wallets.insertWallet(wallet(CASH, "Cash", BigDecimal("100.00")))
        app.wallets.insertWallet(wallet(CARD, "Gold card", opening.getValue(CARD)).copy(kind = WalletKind.CARD, statementDay = 28, dueDay = 18))
        fun rule(id: String, amount: String, day: Int, category: String, asksFirst: Boolean = false, isIn: Boolean = false) = RecurringTransaction(
            id = id, amount = BigDecimal(amount), type = if (isIn) TransactionType.INCOME else TransactionType.EXPENSE, description = id, categoryId = category,
            fromWalletId = if (isIn) null else BANK, toWalletId = if (isIn) BANK else null, frequency = RecurrenceFrequency.MONTHLY, startDate = moment(dayInMonth(0, day), 9), asksFirst = asksFirst,
            nextIndex = if (dayInMonth(0, day) < style.joins) 1 else 0
        )
        listOf(
            rule("Salary", "2500.00", 27, "income_salary", isIn = true), rule("Rent", "700.00", 2, "expense_rent"), rule("Power", "80.00", POWER_DAY, "expense_bills", asksFirst = seed % 2 == 0),
            rule("Phone", "30.00", PHONE_DAY, "expense_bills"), rule("Netflix", "9.99", 5, "expense_entertainment"), rule("Spotify", "9.99", 7, "expense_entertainment")
        ).forEach { app.recurring.insert(it) }
        app.loanUseCase.create(
            LoanDetails(name = "Loan", currency = "USD", owed = BigDecimal("6000.00"), terms = LoanTerms(LoanKind.EQUAL_PAYMENTS, BigDecimal("5"), BigDecimal("150.03")), nextDueDay = number(dayInMonth(if (style.joins > 12) 1 else 0, 12)), walletId = BANK),
            moment(style.joins)
        ).getOrThrow()
    }

    private suspend fun ruleOf(event: Event): RecurringTransaction? = app.recurring.getAll().first().firstOrNull { it.description == event.rule || event.rule == "Loan" && it.categoryId == SystemCategories.LOAN_REPAID }

    /** The month of its next date. */
    private fun indexOf(rule: RecurringTransaction) = monthOf(rule.nextDate)

    suspend fun live(): Report {
        imagine()
        begin()
        // When something is written down, if at all
        val writing = events.filter { it.rule == null && it.kind != "interest" }.filter { chance(80) }.filter { it.day >= style.joins || style.backdates && it.day >= style.joins - 4 && it.lines.values.all { line -> line.day >= style.joins } }
            .groupBy { maxOf(style.joins, it.day) + if (chance(80)) 0 else random.nextInt(1, 4) }
        val plan = statements()
        val answersPower = events.filter { it.rule == "Power" || it.rule == "Loan" }.associateWith { random.nextInt(100) }
        for (day in style.joins..lastDay + 16) {
            today = day
            now = moment(day, 9)
            writing[day].orEmpty().forEach { write(it) }
            app.addDue(now) { added ->
                val event = events.firstOrNull { it.rule == added.description && it.index == monthOf(added.timestamp) }
                if (event != null && tags.values.any { it.event == event }) report.add("PLANNED AND BOOKED AGAIN, ${event.kind}, doubt when added ${doubtOf[event]}", "seed $seed $event on $today")
                if (event != null) tag(listOf(added.id), event, "plan") else beyond += added.id
            }.getOrThrow()
            beyond.toList().forEach { id -> app.transactions.getTransactionById(id)?.let { app.deleteTransaction(it).getOrThrow() }; beyond -= id }
            for ((event, dice) in answersPower) {
                val line = event.lines.getValue(BANK)
                if (maxOf(line.day, event.day) != day) continue
                val rule = ruleOf(event) ?: continue
                if (indexOf(rule) != event.index) continue
                if (hasEntry(event)) {
                    app.answerBill.skip(rule.id, rule.nextIndex, now).getOrThrow()
                } else if (dice < 45) {
                    answer(event, rule, line.change.abs(), moment(line.day))
                }
            }
            plan.filter { it.readOn == day }.forEach { file ->
                compare(file)
                if (file.isTwice) compare(file)
            }
            // Whoever is asked about a bill that is long there says that it was dealt with
            for (event in answersPower.keys) {
                val rule = ruleOf(event) ?: continue
                if (indexOf(rule) == event.index && event.day < day && hasEntry(event)) app.answerBill.skip(rule.id, rule.nextIndex, now).getOrThrow()
            }
        }
        val wrong = app.checkBalances().getOrThrow()
        if (wrong.isNotEmpty()) report.add("BALANCE IS NOT ITS HISTORY", "seed $seed")
        return report
    }

    private val beyond = HashSet<String>()
    private fun monthOf(time: Long): Int = LocalDate.ofEpochDay(LocalDays.number(time)).let { (it.year - firstDate.year) * 12 + it.monthValue - firstDate.monthValue }

    private suspend fun answer(event: Event, rule: RecurringTransaction, amount: BigDecimal, date: Long) {
        val before = stored().mapTo(HashSet()) { it.id }
        app.answerBill.add(rule.id, rule.nextIndex, now, amount.takeIf { it.compareTo(rule.nextAmount) != 0 }, date).getOrThrow()
        tag(stored().map { it.id }.filter { it !in before }, event, "bill")
    }

    /** What somebody writes down, on the right day or not, and the right amount or not. */
    private suspend fun write(event: Event) {
        if (hasEntry(event)) return
        val (account, line) = event.lines.entries.first()
        val day = (event.day + when (random.nextInt(100)) { in 0..7 -> random.nextInt(1, 4); in 8..9 -> random.nextInt(4, 9); in 10..12 -> -1; else -> 0 }).coerceIn(2, today)
        val isIn = line.change.signum() > 0
        val exact = line.change.abs()
        val isOff = style.tips && (event.kind == "dinner" && chance(35) || event.kind == "shop" && chance(6))
        val amount = if (!isOff) exact else if (event.kind == "dinner") (exact * BigDecimal("0.9")).setScale(2, java.math.RoundingMode.HALF_UP) else BigDecimal(exact.toInt().coerceAtLeast(1))
        val id = "w${event.n}-${orders++}"
        val entry = Transaction(
            id = id, amount = amount, type = if (isIn) TransactionType.INCOME else TransactionType.EXPENSE, description = event.words,
            categoryId = when { isIn -> "income_other"; event.kind == "shop" -> "expense_groceries"; else -> "expense_food" },
            fromWalletId = if (isIn) null else account, toWalletId = if (isIn) account else null, timestamp = moment(day, 13)
        )
        fun transfer(to: String) = entry.copy(type = TransactionType.TRANSFER, categoryId = SystemCategories.TRANSFER, toWalletId = to)
        when (event.kind) {
            "cash" -> app.addTransaction(transfer(CASH)).getOrThrow()
            "saving" -> app.addTransaction(transfer(SAVINGS)).getOrThrow()
            "cardbill" -> app.addTransaction(transfer(CARD)).getOrThrow()
            "shared" -> {
                val saved = app.sharedExpense.save(
                    null, entry.copy(amount = exact - BigDecimal("20.00"), sharedTotal = exact), Sharing.PaidByMe(listOf(FriendPart("Ali", BigDecimal("12.00")), FriendPart("Mona", BigDecimal("8.00"))))
                ).getOrThrow()
                tag(listOf(id) + saved.debts.mapNotNull { it.debt.transactionId }, event, "hand")
                return
            }
            else -> app.addTransaction(entry).getOrThrow()
        }
        tag(listOf(id), event, "hand")
    }

    // Files

    private class Export(val account: String, val from: Int, val until: Int, val readOn: Int, val isTwice: Boolean, val layout: Int)

    private fun statements(): List<Export> {
        val all = ArrayList<Export>()
        val layouts = mapOf(BANK to seed % LAYOUTS, SAVINGS to random.nextInt(LAYOUTS), CARD to random.nextInt(LAYOUTS + 2))
        val overlaps = style.overlap && chance(50)
        val byMonth = chance(60)
        var next = 1
        var day = 0
        while (next <= lastDay) {
            val months = if (chance(15)) 3 else 1
            val until: Int
            if (byMonth) {
                day += months
                until = minOf(lastDay, dayInMonth(minOf(day, style.months), 1) - 1)
            } else {
                day += if (months == 3) 80 else random.nextInt(20, 38)
                until = minOf(lastDay, day)
            }
            val readOn = until + if (chance(40)) 0 else random.nextInt(1, 6)
            val from = if (overlaps && next > 1) maxOf(1, next - random.nextInt(1, 12)) else next
            for (account in listOf(BANK, SAVINGS, CARD)) all += Export(account, from, until, readOn, isTwice = chance(15), layouts.getValue(account))
            next = until + 1
            if (lastDay - until < 7) break
        }
        return all
    }

    private fun linesOf(account: String, from: Int, until: Int): List<Line> =
        events.mapNotNull { it.lines[account] }.filter { it.day in from..until }.sortedWith(compareBy({ it.day }, { it.order }))

    private class BankFile(val text: String, val lines: List<Line>, val order: DateOrder, val decimal: Char, val plainIsExpense: Boolean, val name: String)

    private fun write(export: Export): BankFile {
        val lines = linesOf(export.account, export.from, export.until)
        var balance = atFirst.getValue(export.account) + linesOf(export.account, 1, export.from - 1).fold(BigDecimal.ZERO) { sum, it -> sum + it.change }
        val balances = lines.map { balance += it.change; balance }
        val rows = lines.zip(balances)
        val two = { n: Int -> n.toString().padStart(2, '0') }
        fun us(day: Int) = date(day).let { "${two(it.monthValue)}/${two(it.dayOfMonth)}/${it.year}" }
        fun short(day: Int) = date(day).let { "${it.monthValue}/${it.dayOfMonth}/${it.year}" }
        fun uk(day: Int) = date(day).let { "${two(it.dayOfMonth)}/${two(it.monthValue)}/${it.year}" }
        fun german(day: Int) = date(day).let { "${two(it.dayOfMonth)}.${two(it.monthValue)}.${it.year}" }
        fun thousands(amount: BigDecimal) = String.format(Locale.US, "%,.2f", amount)
        fun ofx(withBalance: Boolean) = buildString {
            append("OFXHEADER:100\nDATA:OFXSGML\nVERSION:102\n\n<OFX>\n<BANKMSGSRSV1><STMTTRNRS><STMTRS><CURDEF>USD\n<BANKACCTFROM><BANKID>1<ACCTID>000111${export.account.length}<ACCTTYPE>CHECKING</BANKACCTFROM>\n<BANKTRANLIST>\n")
            for (line in lines) append("<STMTTRN><TRNTYPE>OTHER<DTPOSTED>${date(line.day).toString().replace("-", "")}120000<TRNAMT>${line.change.toPlainString()}<FITID>${line.order}<NAME>${line.text}</STMTTRN>\n")
            append("</BANKTRANLIST>\n")
            if (withBalance) append("<LEDGERBAL><BALAMT>${balance.toPlainString()}<DTASOF>${date(export.until).toString().replace("-", "")}</LEDGERBAL>\n")
            append("</STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>\n")
        }
        fun qif(day: (Int) -> String) = "!Type:${if (export.account == CARD) "CCard" else "Bank"}\n" + lines.joinToString("") { "D${day(it.day)}\nT${thousands(it.change)}\nP${it.text}\n^\n" }
        return when (export.layout) {
            0 -> BankFile(
                "Date,Description,Amount,Running Bal.\n" + rows.reversed().joinToString("") { (it, left) -> "${us(it.day)},\"${it.text}\",\"${thousands(it.change)}\",\"${thousands(left)}\"\n" },
                lines.reversed(), DateOrder.MONTH_FIRST, '.', false, "US signed with balance"
            )
            1 -> BankFile(
                "Transaction Date,Transaction Type,Sort Code,Account Number,Transaction Description,Debit Amount,Credit Amount,Balance\n" + rows.reversed().joinToString("") { (it, left) ->
                    val out = it.change.signum() < 0
                    "${uk(it.day)},${if (out) "DEB" else "FPI"},'00-00-00,0001,${it.text},${if (out) it.change.abs().toPlainString() else ""},${if (out) "" else it.change.toPlainString()},${left.toPlainString()}\n"
                }, lines.reversed(), DateOrder.DAY_FIRST, '.', false, "UK two columns with balance"
            )
            2 -> BankFile(
                "Buchungstag;Wertstellung;Buchungstext;Auftraggeber / Empfänger;Verwendungszweck;Betrag;Währung\n" + lines.joinToString("") {
                    "${german(it.day)};${german(it.day)};${if (it.change.signum() < 0) "Lastschrift" else "Gutschrift"};${it.text};;${String.format(Locale.GERMANY, "%,.2f", it.change)};USD\n"
                }, lines, DateOrder.DAY_FIRST, ',', false, "German"
            )
            3 -> BankFile(
                "Date,Description,Debit,Credit\n" + lines.joinToString("") {
                    "${short(it.day)},${it.text},${if (it.change.signum() < 0) it.change.abs().toPlainString() else ""},${if (it.change.signum() < 0) "" else it.change.toPlainString()}\n"
                }, lines, DateOrder.MONTH_FIRST, '.', false, "US two columns"
            )
            4 -> BankFile(
                "Date,Amount,Payee\n".replace("Payee", "Details") + lines.joinToString("") { "${uk(it.day)},${it.change.toPlainString()},${it.text}\n" }, lines, DateOrder.DAY_FIRST, '.', false, "signed, day first"
            )
            5 -> BankFile(ofx(true), lines, DateOrder.YEAR_FIRST, '.', false, "OFX with balance")
            6 -> BankFile(qif { date(it).let { d -> "${two(d.monthValue)}/${two(d.dayOfMonth)}'${two(d.year % 100)}" } }, lines, DateOrder.MONTH_FIRST, '.', false, "QIF month first")
            7 -> BankFile(qif(::uk), lines, DateOrder.DAY_FIRST, '.', false, "QIF day first")
            8 -> BankFile(ofx(false), lines, DateOrder.YEAR_FIRST, '.', false, "OFX without balance")
            // Only for the card: purchases without a sign
            9 -> BankFile(
                "Transaction Date,Description,Amount\n" + lines.joinToString("") { "${us(it.day)},${it.text},${it.change.negate().toPlainString()}\n" }, lines, DateOrder.MONTH_FIRST, '.', true, "card turned"
            )
            else -> BankFile(
                "Date,Description,Category,Type,Amount\n" + lines.joinToString("") { "${us(it.day)},${it.text},,${if (it.change.signum() < 0) "Sale" else "Payment"},${it.change.toPlainString()}\n" }, lines, DateOrder.MONTH_FIRST, '.', false, "card with types"
            )
        }
    }

    // Matching, in the way of MatchViewModel

    private val memory = HashMap<String, RememberedReading>()

    private inner class Page(val export: Export, val file: BankFile) {
        val opened = app.run { OpenedFile.open(file.text.toByteArray(), null, listOf(Currency("USD", "US Dollar", "$", isDefault = true)), now, TimeZone.getDefault(), Locale.UK) }
        lateinit var reading: FileReading
        lateinit var content: FileContent
        lateinit var account: FileWallet
        var isPast = false
        var hasLooked = false

        fun asTheUserKnows() {
            reading = reading.copy(dateOrder = file.order, isDateOrderSure = true, decimalSign = file.decimal, unclearAmount = null, plainIsExpense = if (reading.dependsOnMinus) file.plainIsExpense else reading.plainIsExpense)
            isPast = true
            hasLooked = true
        }

        suspend fun read(): Statement? {
            val found = opened.findReading()
            val asBefore = memory[export.account]?.applyTo(found, opened.columnNames(found))
            reading = asBefore ?: found
            isPast = asBefore != null
            hasLooked = isPast
            if (!isPast && !found.isSure) asTheUserKnows()
            repeat(6) {
                content = opened.read(reading)
                if (content.unknownTypes.isNotEmpty()) {
                    // Nothing in this file has a minus, so all of them were purchases, or all were paid in
                    val kind = if (file.plainIsExpense || file.lines.all { it.change.signum() < 0 }) RowKind.EXPENSE else RowKind.INCOME
                    reading = reading.copy(typeWords = reading.typeWords + content.unknownTypes.associateWith { word -> kind })
                    hasLooked = true
                    isPast = true
                    return@repeat
                }
                val possible = content.accounts().keys.filter { it.currency == "USD" }
                account = possible.singleOrNull() ?: run { report.add("ACCOUNTS", "seed $seed ${file.name}: $possible"); return null }
                val statement = matchStatement(export.account, content, account) ?: return null
                if (statement.seemsReversed && !hasLooked && reading.dependsOnMinus) {
                    reading = reading.copy(plainIsExpense = !reading.plainIsExpense)
                    hasLooked = true
                    return@repeat
                }
                if (statement.match.found.isEmpty() && statement.rows.isNotEmpty() && !isPast) { asTheUserKnows(); return@repeat }
                val kinds = content.entries.map { it.kind }
                if (!isPast && !hasLooked && reading.dependsOnMinus && !reading.plainIsExpense && account !in content.balances && statement.match.found.size < 3 && kinds.count { it == EntryKind.INCOME } * 2 > kinds.size) {
                    asTheUserKnows()
                    return@repeat
                }
                return statement
            }
            report.add("NEVER READ", "seed $seed ${file.name}")
            return null
        }
    }

    private fun Statement.lines(): List<BankLine> = match.found.map { it.line } + match.missing.map { it.line } + match.unclear.flatMap { it.lines } + match.beforeStart

    private suspend fun compare(export: Export) {
        matchStatement.now = { now }
        val file = write(export)
        if (file.lines.isEmpty()) return
        val page = Page(export, file)
        var statement = page.read() ?: return
        report.statements++
        report.lines += file.lines.size
        report.questions += statement.match.unclear.size
        val isRead = page.content.entries.size == file.lines.size && statement.lines().all { line -> file.lines[line.index].let { number(it.day) == line.day && it.change.compareTo(line.change) == 0 } }
        if (!isRead) {
            report.add("READ WRONGLY", "seed $seed ${file.name} ${export.account} days ${export.from}-${export.until}: ${page.reading.dateOrder} ${page.reading.decimalSign} ${page.reading.plainIsExpense}")
            return
        }
        if (chance(35)) {
            tryAndTakeBack(statement)
            statement = page.read() ?: return
        }
        history += "== ${export.account} ${export.from}-${export.until} read on $today, ${file.name}, checked until ${statement.wallet.checkedUntil?.let(::dayOf)}"
        val shown = HashSet<String>()
        for (round in 1..60) {
            val answers = answersTo(statement, file, export)
            val result = MatchResult(statement, answers)
            result.settled.onlyHere.forEach { shown += it.unit.ids }
            val wrong = result.settled.onlyHere.firstOrNull { isWrong(it.unit, export, result.settled.additions.map { added -> file.lines[added.line.index].event }, result.settled.found.map { file.lines[it.line.index].event }) }
            if (wrong != null && round < 60) {
                history += "  takes out ${say(wrong.unit)}"
                delete(wrong.unit.ids)
                statement = page.read() ?: return
                continue
            }
            finish(page, statement, result, shown)
            return
        }
    }

    /** Only here, although the bank has had it in this file or before: it was written down wrongly, or twice. */
    private fun isWrong(unit: OwnUnit, export: Export, added: List<Event>, found: List<Event>): Boolean {
        if (style.careful && unit.ids.any { it in consumed[export.account].orEmpty() }) return false
        val event = tags[unit.ids.first()]?.event ?: return false
        val line = event.lines[export.account] ?: return true
        if (line.day > export.until) return false
        if (line.change.compareTo(unit.change) == 0 && event !in added) return event in found || lineIsCovered(event, export, unit)
        return true
    }

    private val covered = HashSet<Pair<String, Event>>()

    /** Its own line has something else that stands for it already. */
    private fun lineIsCovered(event: Event, export: Export, unit: OwnUnit): Boolean = (export.account to event) in covered && unit.ids.none { it in consumed[export.account].orEmpty() }

    private suspend fun delete(ids: List<String>) {
        val event = tags.getValue(ids.first()).event
        for (id in ids) {
            val stored = app.transactions.getTransactionById(id) ?: continue
            if (stored.sharedTotal != null) app.sharedExpense.delete(stored).getOrThrow() else app.deleteTransaction(stored).getOrThrow()
        }
        history += "    (${event.kind}#${event.n})"
    }

    private fun answersTo(statement: Statement, file: BankFile, export: Export): StatementAnswers {
        fun event(line: BankLine) = file.lines[line.index].event
        fun event(unit: OwnUnit) = tags[unit.ids.first()]?.event
        val groups = HashMap<String, GroupAnswer>()
        for (group in statement.match.unclear) {
            val own = group.lines.mapNotNull { line -> group.units.firstOrNull { event(it) == event(line) }?.let { line to it } }.distinctBy { it.second }.toMutableList()
            if (style.careful && group.reason != UnclearGroup.Reason.SAME_AMOUNT) own.removeAll { (line, unit) -> standsFor[export.account to unit.ids.first()].let { it != null && it != event(line) } }
            if (!style.knowsWhich && group.reason == UnclearGroup.Reason.SAME_AMOUNT) {
                // Of equal ones the nearest in time, as many as there are
                own.clear()
                val left = group.units.toMutableList()
                val free = group.lines.toMutableList()
                while (left.isNotEmpty() && free.isNotEmpty()) {
                    val (line, unit) = free.flatMap { line -> left.map { line to it } }.minBy { (line, unit) -> abs(line.day - unit.day) * 2 + if (line.day < unit.day) 1 else 0 }
                    own += line to unit
                    left -= unit
                    free -= line
                }
            }
            if (style.knowsWhich && group.reason == UnclearGroup.Reason.SAME_AMOUNT) {
                // One whose line has gone to another of the same price stands for a line that has nothing
                val spare = group.units.filter { unit -> own.none { it.second == unit } && event(unit)?.lines?.get(export.account).let { it != null && it.day <= export.until } }
                own += group.lines.filter { line -> own.none { it.first == line } }.zip(spare)
            }
            groups[group.key] = GroupAnswer(own.mapTo(HashSet()) { it.first.index }, own.mapTo(HashSet()) { it.second.ids.first() })
        }
        var answers = StatementAnswers(groups = groups)
        val settled = MatchResult(statement, answers).settled
        val lines = HashMap<Int, LineAnswer>()
        for (missing in settled.missing) lines[missing.line.index] = answerTo(missing, event(missing.line), statement, export) ?: continue
        answers = answers.copy(lines = lines)
        return answers
    }

    private val transferTo = mapOf("cash" to CASH, "saving" to SAVINGS, "cardbill" to CARD)

    /** Null for leaving it as the app has it. */
    private fun answerTo(missing: MissingLine, event: Event, statement: Statement, export: Export): LineAnswer? {
        val isBank = export.account == BANK
        val transfer = transferTo[event.kind]?.let { LineTarget.Transfer(if (isBank) it else BANK) }
        val ordinary = transfer ?: LineTarget.Category(if (missing.line.change.signum() > 0) "income_other" else "expense_other")
        fun eventOf(target: LineTarget): Event? = (target as? LineTarget.RuleDate)?.let { date -> events.firstOrNull { (if (date.ruleId in RULES) it.index == date.index else it.index == date.index + if (style.joins > 12) 1 else 0) && (it.rule == date.ruleId || it.rule == "Loan" && date.ruleId !in RULES) } }
        return when (val doubt = missing.doubt) {
            null -> if (transfer == null) null else LineAnswer(isAdded = true, target = transfer)
            is Doubt.Planned -> {
                val fitting = (listOf(doubt.payment) + doubt.others).firstOrNull { eventOf(it.target) == event }
                LineAnswer(isAdded = true, target = fitting?.target ?: ordinary)
            }
            is Doubt.CardBill -> LineAnswer(isAdded = true, target = if (event.kind == "cardbill") doubt.answer else ordinary)
            is Doubt.OtherHalf -> LineAnswer(isAdded = true, target = if (tags[doubt.entryId]?.event == event) doubt.answer else ordinary)
            is Doubt.SameHere -> LineAnswer(isAdded = tags[doubt.entryId]?.event != event, target = ordinary)
            Doubt.FirstDay -> LineAnswer(isAdded = event.lines.getValue(export.account).day >= style.joins, target = ordinary)
            Doubt.CheckedBefore -> LineAnswer(isAdded = (export.account to event) !in covered && event.lines.getValue(export.account).day >= style.joins, target = ordinary)
            else -> LineAnswer(isAdded = true, target = ordinary)
        }
    }

    private fun say(line: Line) = "${line.event.kind}#${line.event.n} ${line.change} on ${line.day}"
    private fun say(unit: OwnUnit) = tags[unit.ids.first()].let { "${it?.event?.kind}#${it?.event?.n}(${it?.by}) ${unit.change} dated ${dayOf(unit.day)}" }

    private suspend fun finish(page: Page, statement: Statement, result: MatchResult, shown: Set<String>) {
        val export = page.export
        val lines = page.file.lines
        val settled = result.settled
        val before = stored().mapTo(HashSet()) { it.id }
        val saved = saveStatement(statement, settled, result.isChecked).getOrElse {
            report.add("COULD NOT SAVE", "seed $seed ${export.account} on $today: $it")
            return
        }
        for (pair in settled.found.map { it.line to it.unit } + settled.corrections.map { it.line to it.unit }) {
            val line = lines[pair.first.index]
            val earlier = standsFor.put(export.account to pair.second.ids.first(), line.event)
            if (earlier != null && earlier != line.event) {
                val asked = statement.match.unclear.firstOrNull { pair.first in it.lines }?.reason
                twice += line.change.setScale(2)
                report.add("ONE FOR TWO LINES, ${tags[pair.second.ids.first()]?.event?.kind}, ${asked ?: "not asked"}", "seed $seed ${export.account} ${export.from}-${export.until} on $today, ${page.file.name}, checked until ${statement.wallet.checkedUntil?.let(::dayOf)}: ${say(pair.second)} was found with ${earlier.lines[export.account]?.let(::say)}, now with ${say(line)}; first line on ${lines.minOf { it.day }}")
            }
            consumed.getOrPut(export.account) { HashSet() } += pair.second.ids
            covered += export.account to line.event
            if (tags[pair.second.ids.first()]?.event != line.event) history += "  ${say(line)} found with ${say(pair.second)}"
        }
        for (group in statement.match.unclear) {
            val answer = result.answers.groups.getValue(group.key)
            history += "  ${group.reason}: " + group.lines.joinToString { say(lines[it.index]) + if (it.index in answer.lines) " x" else "" } + " | " +
                group.units.joinToString { say(it) + if (it.ids.first() in answer.units) " x" else "" }
        }
        settled.missing.forEach { doubtOf[lines[it.line.index].event] = it.doubt?.let { doubt -> doubt::class.simpleName } }
        settled.missing.forEach { history += "  missing ${say(lines[it.line.index])} ${it.doubt?.let { doubt -> doubt::class.simpleName }} ${if (settled.isAdded(it)) "added " + settled.targetOf(it.line)::class.simpleName else "left out"}" }
        settled.onlyHere.forEach { here -> here.unit.ids.forEach { everShown[it] = if (here.isAtEdge) "shown before at the edge" else "shown before" } }
        settled.onlyHere.forEach { history += "  only here ${say(it.unit)} edge ${it.isAtEdge}" }
        // What was added stands for its line from now on
        val fresh = stored().filter { it.id !in before }
        val answered = saved.answered.filterIsInstance<AnsweredPayment.RuleDate>()
        val used = HashSet<String>()
        for (addition in settled.additions) {
            val line = lines[addition.line.index]
            covered += export.account to line.event
            val ids = when (val target = addition.target) {
                is LineTarget.OtherHalf -> { consumed.getOrPut(export.account) { HashSet() } += target.entryId; standsFor[export.account to target.entryId] = line.event; continue }
                is LineTarget.RuleDate -> {
                    val main = answered.first { it.ruleId == target.ruleId && it.added.id !in used && it.added.timestamp == statement.entries.getValue(addition.line.index).time }.added.id
                    val payment = app.loans.findByTransaction(main)?.payments?.firstOrNull { main == it.transactionId || main == it.interestTransactionId }
                    if (payment == null) listOf(main) else listOfNotNull(payment.transactionId, payment.interestTransactionId)
                }
                else -> listOf(fresh.first { it.id !in used && it.id in saved.addedIds && it.amount.compareTo(line.change.abs()) == 0 && it.timestamp == statement.entries.getValue(addition.line.index).time }.id)
            }
            used += ids
            tag(ids, line.event, "file")
            ids.forEach { standsFor[export.account to it] = line.event }
            consumed.getOrPut(export.account) { HashSet() } += ids
        }
        RememberedReading.of(page.reading, page.opened.columnNames(page.reading), page.account.name.ifEmpty { null })?.let { memory[export.account] = it }
        val balance = result.balance
        val told = when {
            balance.bank == null -> "NO BALANCE"
            balance.isEqual -> "BALANCE EQUAL"
            balance.isExplained -> "BALANCE EXPLAINED ${balance.difference}"
            else -> "BALANCE DIFFERS ${balance.difference}"
        }
        history += "  saved, checked ${result.isChecked}, $told"
        check(export, told, shown)
    }

    /** Every amount as often as at the bank, and beyond that only what the bank will have later. */
    private suspend fun check(export: Export, told: String, shown: Set<String>) {
        val account = export.account
        class Unit(val ids: List<String>, val tag: Tag, val change: BigDecimal, val day: Int)
        val rows = stored().filter { it.fromWalletId == account || it.toWalletId == account }
        rows.filter { it.id !in tags }.forEach { report.add("UNKNOWN ENTRY", "seed $seed ${it.description} ${it.amount}") }
        val here = rows.filter { it.id in tags }.groupBy { tags.getValue(it.id).unit }.values.map { own ->
            Unit(own.map { it.id }, tags.getValue(own.first().id), own.fold(BigDecimal.ZERO) { sum, it -> if (it.fromWalletId == account) sum - it.amount else sum + (it.destinationAmount ?: it.amount) }.setScale(2), dayOf(LocalDays.number(own.first().timestamp)))
        }
        fun isWaiting(unit: Unit) = unit.ids.none { it in consumed[account].orEmpty() } && (unit.tag.event.lines[account]?.day ?: 0) > export.until
        val (waiting, settled) = here.partition(::isWaiting)
        val bank = linesOf(account, style.joins, export.until)
        val wanted = bank.groupBy { it.change.setScale(2) }
        val have = settled.groupBy { it.change }
        val first = linesOf(account, export.from, export.until).minOf { it.day }
        val last = lastLine[account] ?: 0
        for (amount in wanted.keys + have.keys) {
            val more = have[amount].orEmpty().size - wanted[amount].orEmpty().size
            if (more == 0) continue
            val involved = (wanted[amount].orEmpty().map { it.event } + have[amount].orEmpty().map { it.tag.event }).filter { it.day > export.from - 25 }.distinct()
            val about = history.filter { text -> involved.any { "#${it.n} " in text || "#${it.n}(" in text } || text.startsWith("==") }.takeLast(28)
            if (more > 0) {
                val extra = have[amount].orEmpty().filter { unit -> unit.ids.none { it in consumed[account].orEmpty() } }.ifEmpty { have[amount].orEmpty() }.takeLast(more)
                val wasShown = extra.all { unit -> unit.ids.any { it in shown } }
                report.add(
                    "TOO MUCH, ${extra.first().tag.event.kind} by ${extra.first().tag.by}, ${told.substringBeforeLast(' ')}, ${if (wasShown) "shown" else extra.first().ids.firstNotNullOfOrNull { everShown[it] } ?: "NEVER SHOWN"}, ${extra.first().day.let { if (it < first) if (it > last) "between two files" else "before the file" else "within the file" }}",
                    "seed $seed $account until ${export.until} on $today: $amount x$more ${extra.map { "${it.tag.event} dated ${it.day}" }}\n" + about.joinToString("\n")
                )
                for (unit in extra) delete(unit.ids)
            } else {
                report.add("TOO LITTLE${if (amount in twice) " AFTER ONE FOR TWO" else ""}, ${involved.lastOrNull()?.kind}, ${told.substringBeforeLast(' ')}", "seed $seed $account until ${export.until} on $today: $amount x$more\n" + involved.joinToString("\n") { "   $it" } + "\n" + about.joinToString("\n"))
                repeat(-more) {
                    val event = wanted.getValue(amount).last().event
                    val id = "r${orders++}"
                    val isIn = amount.signum() > 0
                    app.addTransaction(
                        Transaction(
                            id = id, amount = amount.abs(), type = if (isIn) TransactionType.INCOME else TransactionType.EXPENSE, description = "repair", categoryId = if (isIn) "income_other" else "expense_other",
                            fromWalletId = if (isIn) null else account, toWalletId = if (isIn) account else null, timestamp = moment(event.lines.getValue(account).day), isChecked = true
                        )
                    ).getOrThrow()
                    tag(listOf(id), event, "repair")
                    consumed.getOrPut(account) { HashSet() } += id
                }
            }
        }
        twice.clear()
        lastLine[account] = maxOf(last, linesOf(account, export.from, export.until).maxOf { it.day })
        // The same from the other side: the balance itself
        val expected = opening.getValue(account) + bank.fold(BigDecimal.ZERO) { sum, it -> sum + it.change } + waiting.fold(BigDecimal.ZERO) { sum, it -> sum + it.change }
        val balance = app.wallets.getWalletById(account)!!.balance
        if (balance.compareTo(expected) != 0 && rows.all { it.id in tags }) report.add("BALANCE", "seed $seed $account on $today: here $balance, bank $expected")
    }

    // Answers without any thought, and "Undo"

    private fun everything(): Map<String, List<String>> = TABLES.associateWith { table ->
        app.rows("SELECT * FROM $table").filter { it["isDeleted"] != "1" }.map { row -> (row - "updatedAt").toString() }.sorted()
    }

    private suspend fun tryAndTakeBack(statement: Statement) {
        val groups = statement.match.unclear.filter { chance(85) }.associate { group ->
            val count = random.nextInt(0, minOf(group.lines.size, group.units.size) + 1)
            group.key to GroupAnswer(group.lines.shuffled(random).take(count).mapTo(HashSet()) { it.index }, group.units.shuffled(random).take(count).mapTo(HashSet()) { it.ids.first() })
        }
        val chosen = HashSet<LineTarget>()
        val lines = (statement.match.missing.map { it.line } + statement.match.unclear.flatMap { it.lines }).mapNotNull { line ->
            val doubt = statement.match.doubts[line.index]
            when (random.nextInt(5)) {
                0 -> line.index to LineAnswer(isAdded = false)
                1 -> line.index to LineAnswer(isAdded = true)
                2 -> doubt?.answer?.takeIf { chosen.add(it) }?.let { line.index to LineAnswer(isAdded = true, target = it) }
                3 -> line.index to LineAnswer(isAdded = true, target = LineTarget.Transfer(statement.transferWallets.random(random).id))
                else -> null
            }
        }.toMap()
        val before = everything()
        val result = MatchResult(statement, StatementAnswers(lines = lines, groups = groups))
        val saved = saveStatement(statement, result.settled, result.isChecked).getOrElse {
            report.add("WILD ANSWERS NOT SAVED: ${it::class.simpleName} ${it.message}", "seed $seed on $today")
            if (everything() != before) report.add("NOT SAVED AND YET CHANGED", "seed $seed on $today")
            return
        }
        undoStatement(saved).onFailure { report.add("NO UNDO: ${it.message}", "seed $seed on $today") }
        report.undone++
        val after = everything()
        for (table in TABLES) if (after[table] != before[table]) {
            report.add("UNDO LEFT SOMETHING in $table", "seed $seed on $today:\n  gone " + (before.getValue(table) - after.getValue(table).toSet()).take(3) + "\n  new " + (after.getValue(table) - before.getValue(table).toSet()).take(3))
        }
    }

    companion object {
        const val BANK = "bank"
        const val SAVINGS = "savings"
        const val CASH = "cash"
        const val CARD = "card"
        const val LAYOUTS = 9
        const val POWER_DAY = 10
        const val PHONE_DAY = 15
        val RULES = setOf("Salary", "Rent", "Power", "Phone", "Netflix", "Spotify")
        val TABLES = listOf("transactions", "wallets", "recurring_transactions", "person_debts", "loans", "loan_payments")
    }
}
