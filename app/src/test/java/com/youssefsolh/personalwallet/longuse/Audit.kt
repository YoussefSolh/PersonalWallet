package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.transactionCount
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
import kotlin.random.Random
import kotlinx.coroutines.flow.first

/**
 * Compares the numbers the app shows with the [Books]: the total, reports, lists with their sums,
 * and budgets. The calendar here is java.time, which the app does not use.
 */
class Audit(private val app: AppWithoutScreens, private val clock: PhoneClock) {

    private val zone: ZoneId get() = ZoneId.systemDefault()

    suspend fun check(random: Random) {
        val books = Books.of(app)
        books.requireSound()
        assertWithMessage("What the app's own check finds").that(app.checkBalances().getOrThrow()).isEmpty()
        checkTotal(books)
        checkReport(books, random)
        checkLists(books, random)
        checkBudgets(books)
        checkLeft(books)
        checkCards(books)
        checkAccounts(books)
        checkForecast(books)
        checkTicks(books, random)
        checkDeleted(books)
    }

    private fun Books.defaultCode(): String = default!!.text("code")

    private fun assertSame(what: String, actual: BigDecimal, expected: BigDecimal) =
        assertWithMessage(what).that(actual).isEquivalentAccordingToCompareTo(expected)

    private suspend fun checkTotal(books: Books) {
        val currencies = app.currencies.getAllCurrencies().first()
        val total = TotalBalance.of(app.wallets.getAllWallets().first(), currencies, currencies.first { it.isDefault })
        val (counted, notCounted) = books.wallets.partition { it.isSet("isInTotal") }
        val worth = counted.associateWith { books.worth(it.number("balance"), it.text("currency"), books.defaultCode()) }
        assertSame("Total", total.amount, worth.values.filterNotNull().sum())
        assertSame("Put aside", total.putAside, worth.filterKeys { it.isGoal }.values.filterNotNull().sum())
        assertThat(total.leftOut.map { it.id }).containsExactlyElementsIn(worth.filterValues { it == null }.keys.map { it["id"] })
        assertThat(total.notCounted.map { it.id }).containsExactlyElementsIn(notCounted.map { it["id"] })
    }

    private fun Collection<BigDecimal>.sum(): BigDecimal = fold(BigDecimal.ZERO, BigDecimal::add)

    private fun LocalDate.start(): Long = atStartOfDay(zone).toInstant().toEpochMilli()
    private fun dayOf(moment: Long): LocalDate = Instant.ofEpochMilli(moment).atZone(zone).toLocalDate()

    /** Any stretch of days. Everything a report shows has to add up to the same entries. */
    private suspend fun checkReport(books: Books, random: Random) {
        val first = dayOf(clock.now).minusDays(random.nextLong(0, 150))
        val from = first.start()
        val to = first.plusDays(random.nextLong(1, 200)).start() - 1
        val report = app.report(from, to).getOrThrow()

        val income = books.reported("INCOME", from, to)
        val spending = books.reported("EXPENSE", from, to)
        val (earned, withoutRate) = books.sum(income)
        val (spent, alsoWithoutRate) = books.sum(spending)
        assertSame("Income of a report", report.totalIncome, earned)
        assertSame("Spending of a report", report.totalExpense, spent)
        assertThat(report.withoutRate).containsExactlyElementsIn(withoutRate + alsoWithoutRate)
        assertThat(report.transactionCount).isEqualTo((income + spending).count { books.sum(listOf(it)).second.isEmpty() })

        assertSame("Categories of a report", report.categories.map { it.totalAmount }.sum(), spent)
        assertSame("Income by category", report.incomeCategories.map { it.totalAmount }.sum(), earned)
        for ((entries, category) in report.categories.map { spending to it } + report.incomeCategories.map { income to it }) {
            val categoryIds = books.withSubcategories(category.categoryId)
            assertSame("Amount of ${category.categoryId}", category.totalAmount, books.sumIn(categoryIds, entries))
            val own = entries.filter { books.isIn(it, categoryIds) && books.sum(listOf(it)).second.isEmpty() }
            assertWithMessage("Entries for ${category.categoryId}").that(category.transactionCount).isEqualTo(own.size)
            val parts = category.parts.map { it.totalAmount }
            if (parts.isNotEmpty()) assertSame("Parts of ${category.categoryId}", parts.sum(), category.totalAmount)
        }
        assertSame("Income of all steps", report.buckets.map { it.income }.sum(), earned)
        assertSame("Spending of all steps", report.buckets.map { it.expense }.sum(), spent)
        assertThat(report.buckets.first().start).isEqualTo(from)
        assertThat(report.buckets.last().end).isEqualTo(to)
        report.buckets.zipWithNext { one, next -> assertThat(next.start).isEqualTo(one.end + 1) }
    }

    private suspend fun checkLists(books: Books, random: Random) {
        val all = app.listTransactions(TransactionFilter()).first()
        assertThat(all.rows.flatMap { row -> listOf(row.id) + row.sharing?.lentRows.orEmpty().map { it.id } }).containsExactlyElementsIn(books.entries.map { it["id"] })
        assertThat(all.rows.map { it.item.transaction.timestamp }).isInOrder(reverseOrder<Long>())
        // One that the user has paid for others as well is one row, with all that has left the wallet
        for (bill in books.entries.filter { it["sharedTotal"] != null && it["fromWalletId"] != null }) {
            val row = all.rows.single { it.id == bill["id"] }
            val lent = books.mine("person_debts").filter { it["expenseId"] == bill["id"] }.map { it["transactionId"] }
            assertThat(row.sharing!!.lentRows.map { it.id }).containsExactlyElementsIn(lent)
            assertSame("Paid for ${bill["description"]}", row.amount, bill.number("sharedTotal"))
            assertSame("One's own part of ${bill["description"]}", row.item.amountInWallet, bill.number("amount"))
        }
        for (day in all.days) {
            val date = dayOf(day.start)
            assertThat(day.start).isEqualTo(date.start())
            val entries = books.entries.filter { dayOf(it.time("timestamp")) == date }
            assertWithMessage("Entries of $date").that(day.rows.asSequence().transactionCount()).isEqualTo(entries.size)
            val counted = entries.filter { it["type"] != "TRANSFER" }
            val (sumIn, unknown) = books.sum(counted.filter { it["type"] == "INCOME" })
            val (sumOut, alsoUnknown) = books.sum(counted.filter { it["type"] == "EXPENSE" })
            val total = (sumIn - sumOut).takeIf { counted.isNotEmpty() && unknown.isEmpty() && alsoUnknown.isEmpty() }
            assertWithMessage("Total of $date").that(day.total?.stripTrailingZeros()).isEqualTo(total?.stripTrailingZeros())
        }
        val limit = random.nextInt(1, 30)
        assertThat(app.listTransactions(TransactionFilter(), limit).first().rows.asSequence().transactionCount()).isEqualTo(minOf(limit, books.entries.size))

        val sums = app.sumTransactions(TransactionFilter()).first()
        assertSame("Everything that came in", sums.moneyIn, books.sum(books.entries.filter { it["type"] == "INCOME" }).first)
        assertSame("Everything that went out", sums.moneyOut, books.sum(books.entries.filter { it["type"] == "EXPENSE" }).first)

        val wanted = books.categories.map { it.text("id") }.shuffled(random).take(random.nextInt(1, 30)).toSet()
        val inCategories = TransactionFilter(type = TransactionType.EXPENSE, categoryIds = wanted)
        val found = app.listTransactions(inCategories).first()
        val spent = books.entries.filter { it["type"] == "EXPENSE" && books.isIn(it, wanted) }
        assertThat(found.rows.map { it.id }).containsExactlyElementsIn(spent.map { it["id"] })
        assertSame("Spent in some categories", app.sumTransactions(inCategories).first().moneyOut, books.sumIn(wanted, spent))
        if (books.sum(spent).second.isEmpty()) {
            assertSame("Days of some categories", found.days.map { it.total!! }.sum(), books.sumIn(wanted, spent).negate())
        }

        val wallet = if (books.wallets.isEmpty()) return else books.wallets[random.nextInt(books.wallets.size)]
        val filter = TransactionFilter(walletId = wallet["id"])
        val change = wallet.number("balance") - wallet.number("openingBalance")
        assertSame("Days of ${wallet["name"]}", app.listTransactions(filter).first().days.map { it.total!! }.sum(), change)
        val ofWallet = app.sumTransactions(filter).first()
        assertSame("Sums of ${wallet["name"]}", ofWallet.moneyIn - ofWallet.moneyOut, change)
        val type = TransactionType.entries[random.nextInt(3)]
        assertThat(app.listTransactions(TransactionFilter(type = type)).first().rows.asSequence().transactionCount())
            .isEqualTo(books.entries.count { it["type"] == type.name })
    }

    /** What was found at the bank, and what it would be with all that can be there. */
    private suspend fun checkTicks(books: Books, random: Random) {
        val wallets = books.wallets.filterNot { it.isGoal }.ifEmpty { return }
        val wallet = wallets[random.nextInt(wallets.size)]
        val id = wallet.text("id")
        val (found, others) = books.entriesOf(id).partition { it.isSet("isChecked") }
        val open = others.filter { dayOf(it.time("timestamp")) <= dayOf(clock.now) }
        val ticked = app.compare.observe(id, clock.now).first()!!
        val amount = wallet.number("openingBalance") + found.map { books.effect(it, id) }.sum()
        assertSame("Found at the bank for ${wallet["name"]}", ticked.amount, amount)
        assertSame("With all that is open for ${wallet["name"]}", ticked.withAll, amount + open.map { books.effect(it, id) }.sum())
        assertThat(ticked.tickedCount to ticked.openCount).isEqualTo(found.size to open.size)
    }

    /** Whatever was deleted in the last thirty days is on that page, and for how long it still is. */
    private suspend fun checkDeleted(books: Books) {
        val shown = app.recentlyDeleted.observe(clock.now).first()
        val kept = books.mine("transactions").filter { it.isSet("isDeleted") && it.time("updatedAt") >= clock.now - 30 * DAY }
        assertThat(shown.entries.flatMap { listOfNotNull(it.id, it.fee?.id) + books.deletedWithBill(it.id) } + shown.lostIds).containsExactlyElementsIn(kept.map { it["id"] })
        for (entry in shown.entries) {
            val row = kept.single { it["id"] == entry.id }
            // The clock may have been set back since
            val left = (30 * DAY - (clock.now - row.time("updatedAt")).coerceAtLeast(0)).toDouble() / DAY
            assertWithMessage("Days left for ${row.meaning}").that(entry.daysLeft).isEqualTo(ceil(left).toInt().coerceAtLeast(1))
        }
    }

    private suspend fun checkBudgets(books: Books) {
        val shown = app.budgetStatus(clock.now).getOrThrow()
        val today = dayOf(clock.now)
        val budgets = books.mine("budgets")
        // What nobody can convert is left out, and the app says so
        val (known, unknown) = budgets.partition { books.worth(it.number("amount"), it.text("currency"), books.defaultCode()) != null }
        assertThat(shown.budgets.map { it.budget.id }).containsExactlyElementsIn(known.map { it["id"] })
        assertThat(shown.withoutRate).containsAtLeastElementsIn(unknown.map { it["currency"] })
        for (budget in known) {
            val status = shown.budgets.single { it.budget.id == budget["id"] }
            val (first, last) = periodOf(budget, today)
            assertThat(dayOf(status.start)).isEqualTo(first)
            assertThat(dayOf(status.end)).isEqualTo(last)
            assertThat(status.daysLeft.toLong()).isEqualTo(ChronoUnit.DAYS.between(today, last) + 1)

            fun spent(from: LocalDate, to: LocalDate): BigDecimal {
                val counted = if (budget["categoryId"] == "all_spending") null else books.withSubcategories(budget.text("categoryId"))
                val entries = books.reported("EXPENSE", from.start(), to.plusDays(1).start() - 1)
                return if (counted == null) books.sum(entries).first else books.sumIn(counted, entries)
            }
            assertSame("Spent of a budget", status.spent, spent(first, last))
            val amount = books.worth(budget.number("amount"), budget.text("currency"), books.defaultCode())!!
            var limit = amount
            if (budget.isSet("carriesOver")) {
                // One period after the other, as somebody with envelopes would do it
                var (start, end) = periodOf(budget, dayOf(minOf(budget.time("updatedAt"), clock.now)))
                while (end < today) {
                    limit += amount - spent(start, end)
                    periodOf(budget, end.plusDays(1)).let { start = it.first; end = it.second }
                }
            }
            assertSame("Limit of a budget", status.limit, limit)
        }
    }

    /** What is left until pay day. Only what the budgets hold back is taken as the app says it. */
    private suspend fun checkLeft(books: Books) {
        val left = app.observeLeft { clock.now }.first().left ?: return
        val today = dayOf(clock.now)
        payDayAfter(today)?.let { assertWithMessage("Pay day").that(LocalDate.ofEpochDay(left.payDay.day)).isEqualTo(it) }
        val lastDay = LocalDate.ofEpochDay(left.payDay.day - 1)
        fun counts(id: String?) = books.wallet(id)?.let { it["kind"] == "NORMAL" && it.isSet("isInTotal") && it.isSet("isEveryday") } == true
        fun leaves(row: Books.Row) = row["type"] != "INCOME" && counts(row["fromWalletId"]) && !(row["type"] == "TRANSFER" && counts(row["toWalletId"]))

        val later = books.entries.filter { dayOf(it.time("timestamp")) > today }
        val money = books.wallets.filter { counts(it["id"]) }.map { wallet ->
            val id = wallet.text("id")
            wallet.number("balance") - later.map { books.effect(it, id) }.sum() to wallet.text("currency")
        }
        val entries = later.filter { dayOf(it.time("timestamp")) <= lastDay && leaves(it) }.map { it.number("amount") to books.coinOf(it) }
        val rules = books.mine("recurring_transactions")
            .filter { rule -> leaves(rule) && listOfNotNull(rule["fromWalletId"], rule["toWalletId"]).all { books.wallet(it) != null } }
            .flatMap { rule -> List(datesUntil(rule, lastDay)) { books.amountOf(rule, rule.time("nextIndex") + it) to books.coinOf(rule) } }
        val debts = books.mine("person_debts")
            .filter { debt -> debt["direction"] == "BORROWED" && debt["dueDate"]?.let { dayOf(it.toLong()) <= lastDay } == true }
            .map { debt ->
                val paid = books.mine("debt_payments").filter { it["debtId"] == debt["id"] }.map { it.number("amount") }
                debt.number("amount") - paid.sum() to debt.text("currency")
            }
        fun worth(amounts: List<Pair<BigDecimal, String>>) = amounts.mapNotNull { (amount, coin) -> books.worth(amount, coin, books.defaultCode()) }.sum()
        assertSame("Money that is there", left.money, worth(money))
        assertSame("What is planned until $lastDay", left.plannedSum, worth(entries) + worth(rules) + worth(debts) + worth(cardsUntil(books, today, lastDay)))
        assertSame("Left until pay day", left.amount, left.money - left.plannedSum - left.reserved)
        assertThat(left.reserved.signum()).isAtLeast(0)
    }

    /** What to expect of savings accounts, which accounts are low, and what was paid with each debit card. Cards have no balance. */
    private suspend fun checkAccounts(books: Books) {
        val today = dayOf(clock.now)
        val earning = books.wallets.filter { it["kind"] == "NORMAL" && it["accountType"] == "SAVINGS_ACCOUNT" && it["interestRate"] != null }
        val shown = app.observeInterest.all { clock.now }.first().associate { it.account.id to it.outlook }
        assertThat(shown.keys).containsExactlyElementsIn(earning.map { it["id"] })
        for (account in earning) {
            val outlook = shown.getValue(account.text("id"))
            val next = account.nextPayDay(after = today)
            val last = account.lastPayDay(before = next)
            assertThat(LocalDate.ofEpochDay(outlook.next.day)).isEqualTo(next)
            assertSame("Interest of ${account["name"]} on $next", outlook.next.amount, books.interestOf(account, last, next))
            val due = books.interestOf(account, account.lastPayDay(before = last), last)
            val isEntered = books.entries.any {
                it["type"] == "INCOME" && it["toWalletId"] == account["id"] && it["categoryId"] == "income_interest" &&
                    dayOf(it.time("timestamp")) in last.minusDays(7)..next.minusDays(8)
            } || account["interestSettledUntil"]?.let { it.toLong() >= last.toEpochDay() } == true
            assertWithMessage("Interest of ${account["name"]} to enter").that(outlook.toEnter?.amount?.stripTrailingZeros())
                .isEqualTo(due.takeIf { it.signum() > 0 && !isEntered }?.stripTrailingZeros())
        }

        val low = books.wallets.filter { wallet -> wallet["kind"] == "NORMAL" && wallet.numberOrNull("lowBalance")?.let { wallet.number("balance") < it } == true }
        assertThat(app.observeLowBalances().first().map { it.id }).containsExactlyElementsIn(low.map { it["id"] })

        for (wallet in books.wallets) {
            for (line in app.observeAccountCards(wallet.text("id")) { clock.now }.first()) {
                val paid = books.reported("EXPENSE", line.month.start, line.month.end).filter { it["debitCardId"] == line.card.id }
                assertThat(paid.map { it["fromWalletId"] }.toSet() - wallet["id"]).isEmpty()
                assertSame("Paid with ${line.card.name}", line.spent, paid.map { it.number("amount") }.sum())
            }
        }
    }

    /** What is owed on each card and what its bills ask for, and that both are the same money. */
    private suspend fun checkCards(books: Books) {
        for (card in books.wallets.filter { it["kind"] == "CARD" }) {
            val overview = app.observeCard(card.text("id")) { clock.now }.first()!!
            val standing = overview.standing
            assertSame("Balance of ${card["name"]}", standing.credit - standing.owed, card.number("balance"))
            assertThat(standing.owed.signum() * standing.credit.signum()).isEqualTo(0)
            val purchases = books.mine("recurring_transactions").filter { it["instalmentTotal"] != null && it["fromWalletId"] == card["id"] }
            val toCome = purchases.map { books.toCome(it) }.sum()
            assertSame("Instalments to come on ${card["name"]}", overview.instalmentsToCome, toCome)
            card.numberOrNull("creditLimit")?.let { limit ->
                assertSame("Available on ${card["name"]}", overview.available!!, limit + card.number("balance") - toCome)
            }
            val statementDay = card["statementDay"]?.toInt()
            if (statementDay == null) {
                assertThat(standing.bills).isEmpty()
                continue
            }
            val open = standing.bills.filterNot { it.isPaid }.associate { LocalDate.ofEpochDay(it.closingDay) to it.open.stripTrailingZeros() }
            val expected = openBills(statementDay, books.cardHistory(card, dayOf(clock.now))).mapValues { it.value.stripTrailingZeros() }
            assertWithMessage("Open bills of ${card["name"]}").that(open).isEqualTo(expected)
        }
    }

    /** What has to be paid for the cards until [lastDay], with what is planned to be bought and paid until then. */
    private fun cardsUntil(books: Books, today: LocalDate, lastDay: LocalDate): List<Pair<BigDecimal, String>> =
        books.wallets.filter { it["kind"] == "CARD" && it.isSet("isInTotal") }.flatMap { card ->
            val id = card.text("id")
            val coin = card.text("currency")
            val planned = books.mine("recurring_transactions")
                .filter { rule -> listOfNotNull(rule["fromWalletId"], rule["toWalletId"]).all { books.wallet(it) != null } }
                .filter { it["fromWalletId"] == id || it["toWalletId"] == id }
                .flatMap { rule ->
                    List(datesUntil(rule, lastDay)) { number ->
                        val index = rule.time("nextIndex") + number
                        val amount = books.amountOf(rule, index)
                        val effect = when {
                            rule["fromWalletId"] == id -> amount.negate()
                            rule["type"] == "INCOME" -> amount
                            else -> books.worth(amount, books.coinOf(rule), coin) ?: BigDecimal.ZERO
                        }
                        dayOf(rule, index) to effect
                    }
                }
            // Money that comes after that day comes too late
            val changes = (books.cardHistory(card, today) + planned).filter { (day, amount) -> amount.signum() < 0 || day <= lastDay }
            val statementDay = card["statementDay"]?.toInt()
            val dueDay = card["dueDay"]?.toInt()
            if (statementDay == null || dueDay == null) {
                val owed = changes.filter { it.first <= lastDay }.map { it.second }.sum().negate()
                listOf(owed.max(BigDecimal.ZERO) to coin)
            } else {
                openBills(statementDay, changes).filterKeys { dueDayOf(it, statementDay, dueDay) <= lastDay }.values.map { it to coin }
            }
        }

    /** Where the next twelve months lead, less what is only estimated. */
    private suspend fun checkForecast(books: Books) {
        val forecast = app.observeForecast { clock.now }.first()
        val today = dayOf(clock.now)
        val lastDay = dayOf(forecast.months.last().end)
        assertThat(forecast.months).hasSize(13)
        assertThat(lastDay).isAtLeast(today.plusYears(1))
        fun counts(id: String?) = books.wallet(id)?.isSet("isInTotal") == true
        fun worth(amount: BigDecimal, coin: String) = books.worth(amount, coin, books.defaultCode()) ?: BigDecimal.ZERO

        val later = books.entries.filter { dayOf(it.time("timestamp")) > today }
        val counted = books.wallets.filter { counts(it["id"]) }
        val now = counted.map { wallet ->
            worth(wallet.number("balance") - later.map { books.effect(it, wallet.text("id")) }.sum(), wallet.text("currency"))
        }.sum()
        assertSame("Money that is there today", forecast.balance, now)

        val entries = later.filter { dayOf(it.time("timestamp")) <= lastDay }
            .flatMap { entry -> counted.map { worth(books.effect(entry, it.text("id")), it.text("currency")) } }.sum()
        val rules = books.mine("recurring_transactions")
            .filter { rule -> listOfNotNull(rule["fromWalletId"], rule["toWalletId"]).all { books.wallet(it) != null } }
            .map { rule ->
                val leaves = rule["type"] != "INCOME" && counts(rule["fromWalletId"])
                val arrives = rule["type"] != "EXPENSE" && counts(rule["toWalletId"])
                val all = List(datesUntil(rule, lastDay)) { worth(books.amountOf(rule, rule.time("nextIndex") + it), books.coinOf(rule)) }.sum()
                if (leaves == arrives) BigDecimal.ZERO else if (arrives) all else all.negate()
            }.sum()
        val debts = books.mine("person_debts").filter { debt -> debt["dueDate"]?.let { dayOf(it.toLong()) <= lastDay } == true }.map { debt ->
            val paid = books.mine("debt_payments").filter { it["debtId"] == debt["id"] }.map { it.number("amount") }
            val open = worth(debt.number("amount") - paid.sum(), debt.text("currency"))
            when {
                debt["direction"] == "BORROWED" -> open.negate()
                dayOf(debt.time("dueDate")) < today -> BigDecimal.ZERO
                else -> open
            }
        }.sum()
        val estimated = forecast.months.map { it.estimated }.sum()
        assertThat(estimated.signum()).isAtLeast(0)
        assertSame("What there is on $lastDay", forecast.months.last().balance, now + entries + rules + debts - estimated)
    }

    /** Null when it follows an income. */
    private suspend fun payDayAfter(today: LocalDate): LocalDate? = when (val payDay = app.payDaySettings.payDay.first()) {
        is PayDay.EveryWeeks -> generateSequence(today.plusDays(1)) { it.plusDays(1) }
            .first { (it.toEpochDay() - payDay.countedFrom) % (7 * payDay.weeks) == 0L }
        is PayDay.DayOfMonth -> nextWithDay(payDay.day, today)
        PayDay.MonthStart -> nextWithDay(app.periodSettings.monthStartDay.first(), today)
        else -> null
    }

    private fun nextWithDay(day: Int, today: LocalDate): LocalDate =
        generateSequence(today.plusDays(1)) { it.plusDays(1) }.first { it.dayOfMonth == minOf(day, it.lengthOfMonth()) }

    /** The first and the last day of the period of a budget that this day is in. */
    private suspend fun periodOf(budget: Books.Row, day: LocalDate): Pair<LocalDate, LocalDate> = when (budget["period"]) {
        "WEEK" -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusDays(6) }
        "TWO_WEEKS" -> {
            val counted = ChronoUnit.DAYS.between(dayOf(budget.time("startDate")), day)
            day.minusDays(Math.floorMod(counted, 14L)).let { it to it.plusDays(13) }
        }
        else -> {
            val startDay = app.periodSettings.monthStartDay.first()
            fun startIn(month: YearMonth) = month.atDay(minOf(startDay, month.lengthOfMonth()))
            val month = YearMonth.from(day)
            val first = startIn(month).takeIf { it <= day } ?: startIn(month.minusMonths(1))
            first to startIn(YearMonth.from(first).plusMonths(1)).minusDays(1)
        }
    }
}
