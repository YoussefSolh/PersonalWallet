package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.math.MathContext
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
// What comes back, budgets, categories and currencies

suspend fun Person.newRule(asksFirst: Boolean = oneIn(3)) {
    val books = books()
    if (books.mine("recurring_transactions").size >= MOST_RULES) return
    val rule = anyRule(books, newId())?.copy(asksFirst = asksFirst) ?: return
    note("${rule.type} ${rule.amount} ${rule.frequency} from ${Instant.ofEpochMilli(rule.startDate)}" + if (rule.asksFirst) ", asks first" else "")
    // Some run a number of times, as instalments do
    val times = if (rule.endDate == null && oneIn(3)) random.nextInt(1, 15) else null
    if (times != null) note(", $times times")
    expect(refusalOf(rule, books)) { app.saveRule.create(rule, clock.now, times) } ?: return
    val saved = books().mine("recurring_transactions").single { it["id"] == rule.id }
    if (times != null) assertWithMessage("Dates in all").that(datesFrom(0, saved)).isEqualTo(times)
}

/** Whether a loan asks for its payments with it. Its form changes it, and nobody else does. */
val Books.Row.isOfLoan: Boolean get() = this["categoryId"] == "loan_repaid"

/** How many dates a rule with an end has. */
fun Books.datesInAll(rule: Books.Row): Int = datesFrom(0, rule)

/** What date number [index] costs. Of a purchase in instalments, the last one takes what the others leave of the price. */
fun Books.amountOf(rule: Books.Row, index: Long): BigDecimal {
    val each = rule.number("amount")
    if (rule.isOfLoan) return loanPlan(rule)?.getOrNull((index - rule.time("nextIndex")).toInt()) ?: each
    val price = rule.numberOrNull("instalmentTotal") ?: return each
    val before = datesInAll(rule) - 1
    return if (index == before.toLong()) price - each * BigDecimal(before) else each
}

/** What the payments of a loan will be, one month after the other. Null when they would never end. */
private fun Books.loanPlan(rule: Books.Row): List<BigDecimal>? {
    val loan = living("loans").firstOrNull { it["recurringId"] == rule["id"] } ?: return null
    val paid = mine("loan_payments").filter { it["loanId"] == loan["id"] }
    val decimals = decimalsOf(loan.text("currency"))
    var left = paid.fold(loan.number("owedAtStart")) { owed, it -> owed - it.number("principal") - it.number("extra") }
    var toCome = loan["numberOfPayments"]?.let { maxOf(it.toInt() - paid.count { payment -> payment["dueDay"] != null }, 1) }
    val payments = mutableListOf<BigDecimal>()
    while (left.signum() > 0) {
        if (payments.size == 1_200) return null
        val interest = (left * loan.number("ratePerYear")).divide(BigDecimal(1_200), decimals, RoundingMode.HALF_UP)
        val planned = if (loan["kind"] == "EQUAL_PRINCIPAL") loan.number("payment") else loan.number("payment") - interest
        val isLast = if (toCome == null) (left - planned) * BigDecimal(100) <= loan.number("payment") else toCome <= 1
        val principal = if (isLast) left else minOf(planned, left)
        if (principal.signum() < 0 || principal.signum() == 0 && toCome == null) return null
        left -= principal
        payments += principal + interest
        toCome = toCome?.minus(1)
    }
    return payments
}

private fun Books.decimalsOf(coin: String): Int = coins.getValue(coin).text("decimals").toInt()

/** How many dates a rule has from number [index] to its end, whether it is paused or not. */
private fun datesFrom(index: Long, rule: Books.Row): Int {
    // The number of instalments was agreed on, and is the same in every time zone. There is a month between any two
    val last = dayOf(rule.time("endDate")).plusDays(if (rule["instalmentTotal"] == null) 0 else 14)
    return generateSequence(index) { it + 1 }.takeWhile { dayOf(rule, it) <= last }.count()
}

/** The number stays the number. What has been dealt with was a part of it, and the dates of a pause were not. */
private suspend fun Person.requireTimes(ruleId: String, times: Int?, done: Int) {
    val rule = books().mine("recurring_transactions").single { it["id"] == ruleId }
    // A bill starts with the last date that has come
    if (times == null || rule.isSet("asksFirst")) return
    assertWithMessage("Still to come of $times times").that(datesFrom(rule.time("nextIndex"), rule)).isEqualTo((times - done).coerceAtLeast(0))
}

private fun refusalOf(rule: RecurringTransaction, books: Books): DomainError? {
    if (rule.type != TransactionType.TRANSFER) return null
    val from = books.wallet(rule.fromWalletId)!!.text("currency")
    val to = books.wallet(rule.toWalletId)!!.text("currency")
    return DomainError.NO_RATE_FOR_TRANSFER.takeIf { books.worth(rule.amount, from, to) == null }
}

private fun Person.anyRule(books: Books, id: String): RecurringTransaction? {
    val type = TransactionType.entries.pick()!!
    val places = if (type == TransactionType.TRANSFER) books.everyday() + books.openGoals() else books.everyday()
    val wallet = places.pick() ?: return null
    val other = places.filterNot { it === wallet }.pick()
    if (type == TransactionType.TRANSFER && other == null) return null
    val frequency = RecurrenceFrequency.entries.pick()!!
    val start = clock.now + DAY * if (frequency == RecurrenceFrequency.DAILY) random.nextInt(-10, 5) else random.nextInt(-100, 20)
    return RecurringTransaction(
        id = id, amount = BigDecimal.valueOf(random.nextLong(1, 100_000), books.decimals(wallet.text("currency"))),
        type = type, description = anyText(),
        categoryId = if (type == TransactionType.TRANSFER) SystemCategories.TRANSFER else books.categoriesFor(type).pick()!!,
        fromWalletId = wallet.text("id").takeIf { type != TransactionType.INCOME },
        toWalletId = when (type) {
            TransactionType.INCOME -> wallet.text("id")
            TransactionType.TRANSFER -> other!!.text("id")
            TransactionType.EXPENSE -> null
        },
        frequency = frequency, startDate = start, createdAt = clock.now, updatedAt = clock.now,
        endDate = if (oneIn(4)) start + random.nextInt(0, 200) * DAY else null, asksFirst = oneIn(3),
        debitCardId = books.debitCardsOf(wallet).pick()?.get("id")?.takeIf { oneIn(2) }
    )
}

/** The form changes everything at once, only the amount or how often, or it stops or deletes the rule. */
suspend fun Person.changeRule() {
    val row = pickOrMake({ books().mine("recurring_transactions").filterNot { it.isOfLoan } }) { newRule() } ?: return
    if (row.isOfLoan) return
    if (row["instalmentTotal"] != null) return changePurchase(row)
    val books = books()
    val stored = app.recurring.getById(row.text("id"))!!
    // The form shows either a number or a last day, and saves what it shows
    val times = stored.times.takeIf { stored.runsNumberOfTimes }
    val shown = if (times == null) stored else stored.copy(endDate = null)
    note("${stored.type} ${stored.amount} ${stored.frequency}, ")
    if (times != null) note("${stored.nextIndex} of $times, ")
    when (random.nextInt(5)) {
        0 -> {
            note("delete")
            app.recurring.delete(stored.id)
            mayTakeBack(books) { runCatching { app.recurring.insert(stored) } }
        }
        2 -> {
            if (listOfNotNull(stored.fromWalletId, stored.toWalletId).any { books.wallet(it) == null }) return
            // The form stays open for some days, while the app does its work
            clock.pass(random.nextInt(0, 4) * DAY)
            everyDay()
            val seen = app.recurring.getById(stored.id)!!
            val changed = shown.copy(frequency = RecurrenceFrequency.entries.pick()!!, startDate = stored.nextDate)
            note(", now ${changed.frequency}")
            val keeps = changed.frequency == stored.frequency
            expect(refusalOf(changed, books())) {
                app.saveRule.update(changed, keepSchedule = keeps, now = clock.now, times = times, isDateKept = true)
            } ?: return
            requireTimes(stored.id, times, done = seen.nextIndex)
            val next = app.recurring.getById(stored.id)!!.nextDate
            if (seen.nextIndex > 0) assertWithMessage("The next date, after the last one").that(next).isGreaterThan(seen.dateOf(seen.nextIndex - 1))
            assertWithMessage("The next date").that(next).isAtLeast(stored.nextDate)
        }
        1 -> {
            val changed = anyRule(books, stored.id) ?: return
            // Not fewer than there were already
            val newTimes = if (changed.endDate == null && oneIn(3)) stored.nextIndex + random.nextInt(1, 15) else null
            note("now ${changed.type} ${changed.amount} ${changed.frequency}, $newTimes times")
            expect(refusalOf(changed, books)) { app.saveRule.update(changed, keepSchedule = false, now = clock.now, times = newTimes) } ?: return
            requireTimes(stored.id, newTimes, done = stored.nextIndex)
        }
        else -> {
            if (listOfNotNull(stored.fromWalletId, stored.toWalletId).any { books.wallet(it) == null }) return
            val changed = shown.copy(isPaused = oneIn(2), amount = stored.amount + BigDecimal.ONE, startDate = stored.nextDate)
            note(if (changed.isPaused) "pause" else "go on")
            expect(refusalOf(changed, books)) { app.saveRule.update(changed, keepSchedule = true, now = clock.now, times = times) } ?: return
            val now = app.recurring.getById(stored.id)!!
            requireTimes(stored.id, times, done = stored.nextIndex)
            // The dates of a pause are made up for at the end, so then it is counted from another day
            if (times == null) assertThat(now.startDate).isEqualTo(stored.startDate)
            assertThat(now.nextDate).isAtLeast(stored.nextDate)
        }
    }
}

/** For a purchase in instalments the form changes neither what it costs nor when. */
private suspend fun Person.changePurchase(row: Books.Row) {
    val books = books()
    val stored = app.recurring.getById(row.text("id"))!!
    note("in instalments, ${stored.nextIndex} of ${stored.times}, ")
    if (oneIn(4)) {
        note("delete")
        app.recurring.delete(stored.id)
        mayTakeBack(books) { runCatching { app.recurring.insert(stored) } }
        return
    }
    // Another card or wallet of the same currency, or another category
    val wallet = books.wallet(stored.fromWalletId)
    val other = books.everyday().filter { it["currency"] == wallet?.get("currency") }.pick()?.text("id")?.takeIf { oneIn(3) }
    val changed = stored.copy(
        isPaused = oneIn(2), description = anyText(), startDate = stored.nextDate, endDate = null, asksFirst = oneIn(4),
        fromWalletId = other ?: stored.fromWalletId, categoryId = books.categoriesFor(TransactionType.EXPENSE).pick()!!
    )
    note(if (changed.isPaused) "pause" else "go on")
    expect { app.saveRule.update(changed, keepSchedule = true, now = clock.now, times = stored.times, isDateKept = true) } ?: return
    val after = books()
    val rule = after.mine("recurring_transactions").single { it["id"] == stored.id }
    assertWithMessage("Still to pay").that(after.toCome(rule)).isEquivalentAccordingToCompareTo(books.toCome(row))
}

/** The day of date number [index] of a rule. */
fun dayOf(rule: Books.Row, index: Long): LocalDate {
    val start = dayOf(rule.time("startDate"))
    return when (rule["frequency"]) {
        "DAILY" -> start.plusDays(index)
        "WEEKLY" -> start.plusWeeks(index)
        "EVERY_TWO_WEEKS" -> start.plusWeeks(2 * index)
        "MONTHLY" -> start.plusMonths(index)
        else -> start.plusYears(index)
    }
}

/** How many dates of a rule have come and are not dealt with. */
private fun Person.datesDue(rule: Books.Row): Int = datesUntil(rule, dayOf(clock.now))

/** How many dates of a rule are open up to the end of this day. */
fun datesUntil(rule: Books.Row, day: LocalDate): Int {
    if (rule.isSet("isPaused")) return 0
    if (rule["instalmentTotal"] != null) {
        return (rule.time("nextIndex") until datesFrom(0, rule)).count { dayOf(rule, it) <= day }
    }
    val lastDay = rule["endDate"]?.let { minOf(day, dayOf(it.toLong())) } ?: day
    return generateSequence(rule.time("nextIndex")) { it + 1 }.takeWhile { dayOf(rule, it) <= lastDay }.count()
}

/** What one entry of the rule changes, or null when the app can't add it and stops the rule. */
private fun Books.effectOf(rule: Books.Row, amount: BigDecimal = rule.number("amount")): Map<String, BigDecimal>? {
    val from = rule["fromWalletId"]?.let { wallet(it) ?: return null }
    val to = rule["toWalletId"]?.let { wallet(it) ?: return null }
    val arrives = if (from != null && to != null) worth(amount, from.text("currency"), to.text("currency")) ?: return null else amount
    return buildMap {
        if (from != null) put(from.text("id"), amount.negate())
        if (to != null) put(to.text("id"), arrives)
    }
}

suspend fun Person.answerBill() {
    suspend fun waiting() = books().let { books ->
        books.mine("recurring_transactions").filter { rule ->
            datesDue(rule) > 0 && (rule.isSet("asksFirst") || isAfterLongTime() || books.lacksMoney(rule, books.goalBalances()))
        }
    }
    val bill = pickOrMake(::waiting) { newRule(asksFirst = true) } ?: return
    val books = books()
    val id = bill.text("id")
    val index = bill.text("nextIndex").toInt()
    note("${bill["type"]} ${bill["amount"]}, number $index, ")
    if (oneIn(3)) {
        note("skip")
        assertThat(expect { app.answerBill.skip(id, index, clock.now) }).isTrue()
        if (mayTakeBack(books) { app.answerBill.undoSkip(id, index, clock.now) }) return
    } else {
        val amount = if (oneIn(3)) bill.number("amount") + BigDecimal.TEN else null
        note("add ${amount ?: "it"}")
        // The form of a loan has worked out what is due next, and that is what is paid
        val changes = books.effectOf(bill, amount ?: if (bill.isOfLoan) bill.number("amount") else books.amountOf(bill, index.toLong()))
        val refusal = when {
            changes != null && bill.isOfLoan && books.isMoreThanOwed(bill, amount ?: bill.number("amount")) -> DomainError.PAYMENT_TOO_LARGE
            changes != null -> null
            listOfNotNull(bill["fromWalletId"], bill["toWalletId"]).any { books.wallet(it) == null } -> DomainError.WALLET_NOT_FOUND
            else -> DomainError.NO_RATE_FOR_TRANSFER
        }
        // The form knows it: another amount is the new price of a subscription
        val before = app.recurring.getById(id)!!
        var added: Transaction? = null
        assertThat(expect(refusal, changes.orEmpty()) { app.answerBill.add(id, index, clock.now, amount) { added = it } } ?: return).isTrue()
        if (mayTakeBack(books) { app.undoAddedBill(id, index, added!!, clock.now, before) }) return
    }
    // The notification may be answered as well. That must not count twice
    assertThat(expect { app.answerBill.add(id, index, clock.now) }).isFalse()
}

/** All but the interest of a payment is paid back, and nobody pays back more than they owe. */
private fun Books.isMoreThanOwed(bill: Books.Row, amount: BigDecimal): Boolean {
    val loan = living("loans").first { it["recurringId"] == bill["id"] }
    val owed = mine("loan_payments").filter { it["loanId"] == loan["id"] }.fold(loan.number("owedAtStart")) { left, it -> left - it.number("principal") - it.number("extra") }
    val interest = (owed.max(BigDecimal.ZERO) * loan.number("ratePerYear")).divide(BigDecimal(1_200), decimalsOf(loan.text("currency")), RoundingMode.HALF_UP)
    return amount - minOf(interest, amount) > owed
}

private fun Books.goalBalances(): MutableMap<String, BigDecimal> =
    wallets.filter { it.isGoal }.associateTo(mutableMapOf()) { it.text("id") to it.number("balance") }

private fun Books.lacksMoney(rule: Books.Row, goals: Map<String, BigDecimal>): Boolean =
    wallet(rule["fromWalletId"]) != null && goals[rule["fromWalletId"]]?.let { rule.number("amount") > it } == true

/** Whether the daily work was done so long ago that the clock may be wrong. */
private fun Person.isAfterLongTime(): Boolean = lastDailyWork?.let { clock.now - it > 92 * DAY } == true

/** What the daily work will add, one date after the other: the balances, and how many there are. */
private suspend fun Person.expectDue(books: Books, stopped: MutableSet<String?> = mutableSetOf()): Pair<Map<String, BigDecimal>, Int> {
    val changes = mutableMapOf<String, BigDecimal>()
    val goals = books.goalBalances()
    var count = 0
    val rows = books.mine("recurring_transactions").associateBy { it["id"] }
    // One transfer may bring a goal the money that the next one takes out, so the order counts
    for (rule in app.recurring.getAll().first().map { rows.getValue(it.id) }.filterNot { it.isSet("asksFirst") }) {
        val dates = datesDue(rule)
        if (dates == 0) continue
        val effect = books.effectOf(rule)
        if (effect == null) {
            // One that waits is not converted, so nobody has found out yet
            if (!books.lacksMoney(rule, goals)) stopped += rule["id"]
            continue
        }
        repeat(dates) { number ->
            if (books.lacksMoney(rule, goals)) return@repeat
            count++
            val next = if (rule["instalmentTotal"] == null) effect else books.effectOf(rule, books.amountOf(rule, rule.time("nextIndex") + number))!!
            next.forEach { (id, change) ->
                changes[id] = (changes[id] ?: BigDecimal.ZERO) + change
                goals.computeIfPresent(id) { _, balance -> balance + change }
            }
        }
    }
    return changes to count
}

/** What the app does by itself once a day and when it is opened. */
suspend fun Person.everyDay() {
    if (isAfterLongTime() && books().mine("recurring_transactions").any { !it.isSet("asksFirst") && datesDue(it) > 0 }) {
        if (answerAfterLongTime()) return
    }
    // Each of them is a step of its own. The rest comes the next time
    if (oneIn(4)) {
        if (battery.endingAt(random.nextInt(1, 12)) { app.addDue(clock.now) } == null) note("ended half way through, ")
        lastDailyWork = clock.now
    }
    val books = books()
    val stopped = mutableSetOf<String?>()
    val (changes, expected) = expectDue(books, stopped)
    note("$expected are due")
    app.addDue(clock.now).getOrThrow()
    lastDailyWork = clock.now
    val after = books()
    requireChanges(books, after, changes)
    assertWithMessage("Entries the app has added by itself").that(after.entries.size - books.entries.size).isEqualTo(expected)
    assertWithMessage("Rules that can't go on").that(after.mine("recurring_transactions").filter { it.isSet("isPaused") }.map { it["id"] })
        .containsAtLeastElementsIn(stopped)
    tidyUp(after)
}

/** Everything that recurs waits for an answer. Returns whether it goes on waiting. */
private suspend fun Person.answerAfterLongTime(): Boolean {
    val books = books()
    assertWithMessage("Added after a long time").that(app.addDue(clock.now).getOrThrow()).isEqualTo(0)
    books.requireSame(books(), "Waiting after a long time")
    when (random.nextInt(3)) {
        0 -> {
            note("after a long time, not answered")
            return true
        }
        1 -> {
            val (changes, expected) = expectDue(books)
            note("after a long time, add all $expected, ")
            assertThat(app.answerBacklog.addAll(clock.now).getOrThrow()).isEqualTo(expected)
            requireChanges(books, books(), changes)
        }
        else -> {
            note("after a long time, skip all, ")
            val skipped = app.answerBacklog.skipAll(clock.now).getOrThrow()
            requireChanges(books, books(), emptyMap())
            assertThat(books().mine("recurring_transactions").filterNot { it.isSet("asksFirst") }.sumOf { datesDue(it) }).isEqualTo(0)
            if (oneIn(2)) {
                note("and undo it")
                app.answerBacklog.undoSkipAll(skipped, clock.now).getOrThrow()
                books.requireSame(books(), "Undoing that all were skipped")
                return true
            }
        }
    }
    lastDailyWork = clock.now
    return false
}

private suspend fun Person.tidyUp(after: Books) {
    app.backups.deleteExpiredReplacedData(clock.now)
    // What an older one is put back on has to be there as long as that one can be
    while (restores.isNotEmpty() && clock.now - restores.first().time >= 7 * DAY) restores.removeAt(0)
    app.photos.clearAway(clock.now)
    assertThat(app.maintenance.tidyUp(clock.now)).isTrue()
    assertWithMessage("Entries after tidying up").that(books().entries.map { it.meaning }).containsExactlyElementsIn(after.entries.map { it.meaning })
    undoable = null
}

suspend fun Person.setBudget() {
    val books = books()
    val category = if (oneIn(4)) Budget.ALL_SPENDING else books.categoriesFor(TransactionType.EXPENSE).pick()!!
    val coin = books.default!!.text("code")
    val budget = Budget(
        id = newId(), categoryId = category, amount = anyAmount(books.decimals(coin)), currency = coin, period = BudgetPeriod.entries.pick()!!,
        startDate = anyMoment(), carriesOver = oneIn(2)
    )
    note("${budget.amount} $coin for $category, ${budget.period}")
    expect { app.saveBudget(budget, clock.now) }
    assertWithMessage("Budgets for one category").that(books().mine("budgets").filter { it["categoryId"] == category }).hasSize(1)
}

suspend fun Person.deleteBudget() {
    val row = pickOrMake({ books().mine("budgets") }) { setBudget() } ?: return
    val books = books()
    val budget = app.budgets.getBudgets().first().single { it.id == row["id"] }
    note("${budget.categoryId}")
    expect { app.deleteBudget(budget) }
    mayTakeBack(books) { app.deleteBudget.undo(budget) }
}

suspend fun Person.newCategory() {
    val books = books()
    val type = if (oneIn(3)) TransactionType.INCOME else TransactionType.EXPENSE
    val name = next("Category")
    val parent = mainCategories(books, type).pick().takeIf { oneIn(2) }
    note("$name below $parent")
    app.createCategory(
        Category(newId(), name, "🍎", "#4CAF50", type, isCustom = true, createdAt = clock.now, updatedAt = clock.now, parentId = parent)
    )
}

private fun Person.mainCategories(books: Books, type: TransactionType): List<String> {
    val main = books.categories.filter { it["parentId"] == null }.map { it["id"] }.toSet()
    return books.categoriesFor(type).filter { it in main }
}

private suspend fun Person.anyOwnCategory(): Books.Row? =
    pickOrMake({ books().mine("categories").filterNot { it.isSet("isDeleted") } }) { newCategory() }

suspend fun Person.changeCategory() {
    val row = anyOwnCategory() ?: return
    val books = books()
    val stored = app.categories.getCategoryById(row.text("id"))!!
    val hasOwn = books.categories.any { it["parentId"] == stored.id && !it.isSet("isDeleted") }
    val parent = if (hasOwn || oneIn(2)) null else mainCategories(books, stored.type).filterNot { it == stored.id }.pick()
    note("${stored.name} below $parent")
    app.updateCategory(stored.copy(name = next("Category"), parentId = parent, updatedAt = clock.now))
}

suspend fun Person.deleteCategory() {
    val row = anyOwnCategory() ?: return
    val books = books()
    note("${row["name"]}")
    val deleted = expect { app.deleteCategory(row.text("id")) }!!
    mayTakeBack(books) { app.deleteCategory.undo(deleted) }
}

private fun Person.anyRate(): BigDecimal = BigDecimal(
    listOf("0.92", "89500", "0.307", "151.237", "3.6725", "1", "0.0000112", "1467250.5", "25000000", "0.000000071").pick()!!
)

suspend fun Person.newCurrency() {
    val code = CODES.filterNot { it in books().coins }.pick() ?: return
    val rate = if (oneIn(4)) BigDecimal.ZERO else anyRate()
    val currency = Currency(
        code, code, "$", rate, decimals = random.nextInt(0, 5), isManualRate = oneIn(2) && rate.signum() > 0,
        createdAt = clock.now, updatedAt = clock.now
    ).let { if (rate.signum() > 0 && oneIn(3)) it.copy(secondRate = anyRate(), usesSecondRate = oneIn(2)) else it }
    note("$code at $rate and ${currency.secondRate}, used ${currency.usesSecondRate}, with ${currency.decimals} decimals")
    expect { app.addCurrency(currency) }
}

/** Another rate, or another number of decimals. What is stored stays what it is. */
suspend fun Person.changeCurrency() {
    val coin = books().coins.values.toList().pick()!!
    val stored = app.currencies.getCurrencyByCode(coin.text("code"))!!
    val changed = when {
        stored.isDefault || oneIn(3) -> stored.copy(decimals = random.nextInt(0, 5))
        // A second rate, the other one of the two, or none any more
        stored.hasRate && oneIn(2) -> when {
            !stored.hasSecondRate || oneIn(3) -> stored.copy(secondRate = anyRate(), usesSecondRate = oneIn(2))
            oneIn(3) -> stored.copy(secondRate = null, usesSecondRate = false)
            else -> stored.copy(usesSecondRate = !stored.usesSecondRate)
        }
        else -> stored.copy(exchangeRateToDefault = anyRate(), isManualRate = true, lastRateUpdate = null)
    }
    note("${stored.code}: ${changed.exchangeRateToDefault}, second ${changed.secondRate}, used ${changed.usesSecondRate}, ${changed.decimals} decimals")
    expect { runCatching { app.currencies.updateCurrency(changed.copy(updatedAt = clock.now)) } }
}

suspend fun Person.deleteCurrency() {
    val books = books()
    val coin = books.coins.values.toList().pick()!!
    val code = coin.text("code")
    // Also what a restore has replaced is still in use: it can come back
    val isUsed = books.all("wallets").any { it["currency"] == code && !it.isSet("isDeleted") } ||
        books.all("budgets").any { it["currency"] == code } ||
        listOf("person_debts", "savings_circles", "loans", "belongings").flatMap(books::all).any { it["currency"] == code && !it.isSet("isDeleted") }
    note(code)
    val refusal = if (isUsed) DomainError.CURRENCY_IN_USE else DomainError.CURRENCY_CANNOT_BE_DELETED.takeIf { coin.isSet("is_default") }
    val deleted = expect(refusal) { app.deleteCurrency(code) } ?: return
    mayTakeBack(books) { app.deleteCurrency.undo(deleted) }
}

/** All rates are counted from another currency. Between any two of them they stay what they were. */
suspend fun Person.anotherDefault() {
    val books = books()
    val coin = books.coins.values.toList().pick()!!
    val code = coin.text("code")
    note("$code instead of ${books.default!!["code"]}")
    val rate = coin.number("exchange_rate_to_default")
    val refusal = if (rate.signum() <= 0 && !coin.isSet("is_default")) DomainError.CURRENCY_HAS_NO_RATE else null
    expect(refusal) { app.setDefaultCurrency(code) } ?: return
    val after = books()
    assertThat(after.default!!["code"]).isEqualTo(code)
    // The rates that count, and the first ones among themselves
    for (ask in listOf<(Books, String) -> BigDecimal?>(Books::rate, Books::firstRate)) {
        for (one in books.coins.keys) {
            for (other in books.coins.keys) {
                val was = ask(books, one)?.divide(ask(books, other) ?: continue, PRECISE) ?: continue
                val difference = (ask(after, one)!!.divide(ask(after, other)!!, PRECISE) - was).abs()
                assertWithMessage("From $one to $other").that(difference).isAtMost(was.movePointLeft(14))
            }
        }
    }
}

/** The service answers with rates near the ones there are, or far off. */
suspend fun Person.onlineRates() {
    val books = books()
    val base = books.default!!.text("code")
    app.onlineRates = buildMap {
        put(base, BigDecimal.ONE)
        for ((code, coin) in books.coins) {
            val rate = coin.number("exchange_rate_to_default")
            if (code == base || oneIn(4)) continue
            put(code, if (rate.signum() == 0) anyRate() else rate * BigDecimal(listOf("1.02", "0.97", "10").pick()!!))
        }
    }
    val outcome = expect { app.updateRates(clock.now) }!!
    note("${outcome.updated} updated, ${outcome.skipped.size} skipped")
    val after = books()
    for ((code, coin) in books.coins) {
        val isStaying = coin.isSet("is_default") || coin.isSet("is_manual_rate") || code !in app.onlineRates || outcome.skipped.any { it.code == code }
        assertThat(after.coins.getValue(code)["second_rate"]).isEqualTo(coin["second_rate"])
        if (isStaying) assertThat(after.coins.getValue(code)["exchange_rate_to_default"]).isEqualTo(coin["exchange_rate_to_default"])
    }
}

const val MOST_RULES = 5
private val CODES = listOf("LBP", "KWD", "JPY", "GBP", "IDR", "XBT")

/** For numbers that only have to be close: those the app rounds in another place. */
val PRECISE = MathContext(40)
