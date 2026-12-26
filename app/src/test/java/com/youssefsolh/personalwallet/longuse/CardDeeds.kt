package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.WalletUse
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.first

// Credit cards, and what is bought with them in instalments

/** A wallet becomes a card, a card gets other days, or it is a wallet again. Nobody's money changes. */
suspend fun Person.changeCard(isCard: Boolean = !oneIn(4)) {
    if (books().everyday().isEmpty()) newWallet()
    val books = books()
    val wallet = books.everyday().let { all -> if (isCard) all else all.filter { it["kind"] == "CARD" }.ifEmpty { all } }.pick()!!
    fun anyDay() = if (oneIn(5)) null else random.nextInt(1, 32)
    // Only before anything is booked does the form ask what was on the bill already
    val owed = wallet.number("openingBalance").negate()
    val onBill = if (owed.signum() > 0 && books.entriesOf(wallet.text("id")).isEmpty()) {
        listOf(null, BigDecimal.ZERO, owed, partOf(owed, books.decimals(wallet.text("currency"))).min(owed)).pick()
    } else {
        null
    }
    val terms = CardTerms(anyAmount(books.decimals(wallet.text("currency"))).takeIf { oneIn(2) }, anyDay(), anyDay(), onBill)
    note("${wallet["name"]} is " + if (isCard) "a card, $terms" else "a wallet")
    val use = if (isCard) WalletUse.Card(terms) else WalletUse.Everyday
    expect { app.editWallet(wallet.text("id"), wallet.text("name"), null, wallet.text("currency"), use = use) }
    val now = books().wallet(wallet["id"])!!
    assertThat(now["kind"]).isEqualTo(if (isCard) "CARD" else "NORMAL")
    for (column in listOf("balance", "openingBalance", "createdAt", "isInTotal")) assertThat(now[column]).isEqualTo(wallet[column])
}

private suspend fun Person.anyCard(): Books.Row? =
    pickOrMake({ books().everyday().filter { it["kind"] == "CARD" } }) { changeCard(isCard = true) }

suspend fun Person.buyInInstalments() {
    val card = anyCard() ?: return
    val books = books()
    if (books.mine("recurring_transactions").size >= MOST_RULES + MOST_PURCHASES) return
    val decimals = books.decimals(card.text("currency"))
    val months = random.nextInt(2, 25)
    val price = BigDecimal.valueOf(random.nextLong(months.toLong(), 1_000_000), decimals)
    // Often in the first hour of the last day of a month: in the next time zone that is another day, and it has no equal in February
    val day = if (oneIn(3)) {
        YearMonth.from(dayOf(clock.now)).minusMonths(random.nextLong(1, 4)).atEndOfMonth().atTime(0, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    } else {
        clock.now - random.nextInt(0, 100) * DAY
    }
    note("$price ${card["currency"]} with ${card["name"]} in $months months, ${dayOf(day)}")
    val purchase = Transaction(
        id = newId(), amount = price, type = TransactionType.EXPENSE, description = anyText(), categoryId = books.categoriesFor(TransactionType.EXPENSE).pick()!!,
        fromWalletId = card.text("id"), toWalletId = null, timestamp = day, createdAt = clock.now, updatedAt = clock.now, tags = anyTags()
    )
    // With whole numbers: so many of the smallest coin in each part, and the rest in the last one
    val each = BigDecimal.valueOf(price.unscaledValue().toLong() / months, decimals)
    val come = (0L until months).count { it == 0L || dayOf(day).plusMonths(it) <= dayOf(clock.now) }
    val booked = if (come == months) price else each * BigDecimal(come)
    val changes = mapOf(card.text("id") to booked.negate())
    val saved = expect(books.refusesAmount(price, card.text("currency"), changes), changes) {
        app.instalments.buy(purchase, months, decimals, clock.now)
    } ?: return
    val after = books()
    assertThat(after.entries.size - books.entries.size).isEqualTo(come)
    val rule = after.mine("recurring_transactions").single { it["id"] == saved.rule.id }
    assertWithMessage("Still to come of $price").that(after.toCome(rule)).isEquivalentAccordingToCompareTo(price - booked)
    mayTakeBack(books) { app.instalments.undoBuy(saved) }
}

/** What the dates of a rule that are not over will cost, each by itself. */
fun Books.toCome(rule: Books.Row): BigDecimal =
    (rule.time("nextIndex") until datesInAll(rule)).fold(BigDecimal.ZERO) { sum, index -> sum + amountOf(rule, index) }

suspend fun Person.payOffPurchase() {
    fun Books.open() = mine("recurring_transactions").filter { it["instalmentTotal"] != null && toCome(it).signum() > 0 }
    val rule = pickOrMake({ books().open() }) { buyInInstalments() } ?: return
    val books = books()
    val rest = books.toCome(rule)
    note("$rest of ${rule["instalmentTotal"]} at once")
    val changes = mapOf(rule.text("fromWalletId") to rest.negate())
    val refusal = when (val wallet = books.wallet(rule["fromWalletId"])) {
        null -> DomainError.WALLET_NOT_FOUND
        else -> books.refusesAmount(rest, wallet.text("currency"), changes)
    }
    val paid = expect(refusal, changes) { app.instalments.payOff(rule.text("id"), clock.now) } ?: return
    val after = books()
    assertThat(after.toCome(after.mine("recurring_transactions").single { it["id"] == rule["id"] }).signum()).isEqualTo(0)
    if (mayTakeBack(books) { app.instalments.undoPayOff(paid, clock.now) }) return
    // A second tap pays nothing more
    assertThat(expect { app.instalments.payOff(rule.text("id"), clock.now) }).isNull()
}

/** The bill is paid from any other wallet, also from one in another currency: then just the bill arrives. */
suspend fun Person.payCard() {
    val card = anyCard() ?: return
    if (books().everyday().size < 2) newWallet()
    val books = books()
    val id = card.text("id")
    val wallet = books.everyday().filterNot { it["id"] == id }.pick() ?: return
    val standing = app.observeCard(id) { clock.now }.first()!!.standing
    val wanted = standing.toPay
    if (wanted.signum() == 0) return note("nothing to pay")
    val coin = wallet.text("currency")
    val sent = books.worth(wanted, card.text("currency"), coin)?.takeIf { it.signum() > 0 } ?: return note("no rate")
    note("$wanted ${card["currency"]} for ${card["name"]} from ${wallet["name"]}")
    val payment = Transaction(
        id = newId(), amount = sent, type = TransactionType.TRANSFER, description = "", categoryId = SystemCategories.TRANSFER,
        fromWalletId = wallet.text("id"), toWalletId = id, timestamp = clock.now, createdAt = clock.now, updatedAt = clock.now,
        destinationAmount = wanted
    )
    val changes = mapOf(wallet.text("id") to sent.negate(), id to wanted)
    expect(if (isTooLarge(wanted)) DomainError.AMOUNT_TOO_LARGE else books.refusesAmount(sent, coin, changes), changes) {
        app.addTransaction(payment)
    } ?: return
    val after = app.observeCard(id) { clock.now }.first()!!.standing
    assertWithMessage("Still due").that(after.due.signum()).isEqualTo(0)
    assertThat(after.owed).isEquivalentAccordingToCompareTo(standing.owed - wanted)
    offerUndo(payment.id, books, previous = null)
}

// The bills, worked out a second time with java.time

private fun dayIn(month: YearMonth, day: Int): LocalDate = month.atDay(minOf(day, month.lengthOfMonth()))

private fun closingOf(day: LocalDate, statementDay: Int): LocalDate {
    val month = YearMonth.from(day)
    return dayIn(month, statementDay).takeIf { it >= day } ?: dayIn(month.plusMonths(1), statementDay)
}

/** What is open on each bill of a card, by the day it is made. The money that came in pays one purchase after the other. */
fun openBills(statementDay: Int, changes: List<Pair<LocalDate, BigDecimal>>): Map<LocalDate, BigDecimal> {
    var money = changes.map { it.second }.filter { it.signum() > 0 }.fold(BigDecimal.ZERO, BigDecimal::add)
    val open = sortedMapOf<LocalDate, BigDecimal>()
    for ((day, amount) in changes.filter { it.second.signum() < 0 }.sortedBy { it.first }) {
        val paid = amount.negate().min(money)
        money -= paid
        val rest = amount.negate() - paid
        if (rest.signum() > 0) open.merge(closingOf(day, statementDay), rest, BigDecimal::add)
    }
    return open
}

fun dueDayOf(closing: LocalDate, statementDay: Int, dueDay: Int): LocalDate =
    dayIn(YearMonth.from(closing).plusMonths(if (dueDay > statementDay) 0 else 1), dueDay)

/** Everything that has changed the balance of a card, with what it began with. The clock may have been set back since. */
fun Books.cardHistory(card: Books.Row, today: LocalDate): List<Pair<LocalDate, BigDecimal>> =
    entriesOf(card.text("id")).map { dayOf(it.time("timestamp")) to effect(it, card.text("id")) } +
        startOf(card, minOf(dayOf(card.time("createdAt")), today))

/** What was on the last bill already is a purchase of the day that was made, and the rest one of the first day. */
private fun startOf(card: Books.Row, day: LocalDate): List<Pair<LocalDate, BigDecimal>> {
    val opening = card.number("openingBalance")
    val said = card.numberOrNull("openingOnBill")
    val statementDay = card["statementDay"]?.toInt()
    if (said == null || statementDay == null || opening.signum() >= 0) return listOf(day to opening)
    val onBill = said.min(opening.negate())
    val made = generateSequence(day) { it.minusDays(1) }.first { it == dayIn(YearMonth.from(it), statementDay) }
    // On the day of a bill, what is not on it is on the next one
    return listOf(made to onBill.negate(), maxOf(day, made.plusDays(1)) to opening + onBill)
}

private const val MOST_PURCHASES = 3
