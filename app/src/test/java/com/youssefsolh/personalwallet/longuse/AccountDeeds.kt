package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.InterestTerms
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AnswerInterestUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnsweredInterest
import com.youssefsolh.personalwallet.domain.usecase.WalletUse
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first

// Kinds of accounts, debit cards, and the interest of savings accounts

fun Person.anyTerms(decimals: Int): AccountTerms {
    val type = if (oneIn(5)) null else AccountType.entries.pick()
    val interest = InterestTerms(
        BigDecimal.valueOf(random.nextLong(1, 1_200), 2), InterestPeriod.entries.pick()!!, random.nextInt(1, 32), random.nextInt(1, 13)
    ).takeIf { type == AccountType.SAVINGS_ACCOUNT && !oneIn(5) }
    return AccountTerms(type, interest, isEveryday = !oneIn(3), lowBalance = anyAmount(decimals).takeIf { oneIn(3) })
}

/** The user says what a wallet is. Nobody's money changes, and nothing is booked. */
suspend fun Person.changeAccount() {
    val books = books()
    val wallet = books.everyday().pick() ?: return
    val terms = anyTerms(books.decimals(wallet.text("currency")))
    note("${wallet["name"]} is $terms")
    expect { app.editWallet(wallet.text("id"), wallet.text("name"), null, wallet.text("currency"), use = WalletUse.Account(terms)) }
    val now = books().wallet(wallet["id"])!!
    assertThat(now["accountType"]).isEqualTo(terms.type?.name)
    val yesterday = LocalDays.number(clock.now) - 1
    val earned = wallet["kind"] == "NORMAL" && wallet["accountType"] == "SAVINGS_ACCOUNT" && wallet["interestRate"] != null
    if (terms.interest != null && !earned) assertThat(now.time("interestSettledUntil")).isAtLeast(yesterday)
    for (column in listOf("balance", "openingBalance", "createdAt", "isInTotal")) assertThat(now[column]).isEqualTo(wallet[column])
}

private fun Books.accounts() = wallets.filter { it["kind"] == "NORMAL" && it["accountType"] !in setOf("CASH", "PREPAID_CARD") }

/** The cards somebody can pay with from this wallet. */
fun Books.debitCardsOf(wallet: Books.Row): List<Books.Row> =
    if (wallet["kind"] != "NORMAL") emptyList()
    else mine("debit_cards").filter { it["walletId"] == wallet["id"] && it.isSet("isActive") && !it.isSet("isDeleted") }

suspend fun Person.newDebitCard() {
    val account = pickOrMake({ books().accounts() }) { newWallet() } ?: return
    val name = next("Debit card")
    note("$name of ${account["name"]}")
    val card = expect { app.debitCards.add(account.text("id"), name, (2026 + random.nextInt(4)) * 100 + random.nextInt(1, 13)) }!!
    assertThat(books().mine("debit_cards").single { it["id"] == card.id }["walletId"]).isEqualTo(account["id"])
}

/** It gets another name, is not used any more, or goes. What was paid with it stays, and still names it. */
suspend fun Person.changeDebitCard() {
    suspend fun cards() = books().mine("debit_cards").filterNot { it.isSet("isDeleted") }
    val card = pickOrMake(::cards) { newDebitCard() } ?: return
    val id = card.text("id")
    val before = books()
    note("${card["name"]}")
    if (oneIn(2)) {
        expect { app.debitCards.edit(id, next("Debit card"), null, isActive = !oneIn(3)) }
    } else {
        note(" goes")
        expect { app.debitCards.delete(id) }
        mayTakeBack(before) { app.debitCards.putBack(id) }
    }
    val paid = { books: Books -> books.entries.filter { it["debitCardId"] == id }.map { it["id"] } }
    assertThat(paid(books())).isEqualTo(paid(before))
}

/** The app says what the bank should have paid, and the user enters it, sometimes with what it really was. */
suspend fun Person.enterInterest() {
    suspend fun waiting() = app.observeInterest.all { clock.now }.first().filter { it.outlook.toEnter != null }
    val interest = waiting().pick() ?: return note("nothing to enter")
    val due = interest.outlook.toEnter!!
    val books = books()
    val coin = interest.account.currency
    val amount = if (oneIn(3)) anyAmount(books.decimals(coin)) else due.amount
    val answered = AnsweredInterest.of(interest.account, due.day)
    if (oneIn(4)) {
        note("${interest.account.name}: is there already")
        val answer = AnswerInterestUseCase(app.wallets, app.runner)
        expect { answer(interest.account, due.day) }
        if (!mayTakeBack(books) { answer.undo(answered) }) assertThat(waiting().map { it.account.id }).doesNotContain(interest.account.id)
        return
    }
    note("$amount $coin of ${interest.account.name}, ${LocalDate.ofEpochDay(due.day)}")
    val entry = Transaction(
        id = newId(), amount = amount, type = TransactionType.INCOME, description = "", categoryId = if (oneIn(3)) books.categoriesFor(TransactionType.INCOME).pick()!! else DefaultCategories.INTEREST,
        fromWalletId = null, toWalletId = interest.account.id, timestamp = LocalDays.start(due.day), createdAt = clock.now, updatedAt = clock.now
    )
    val changes = mapOf(interest.account.id to amount)
    expect(books.refusesAmount(amount, coin, changes), changes) { app.addTransaction(entry, answers = answered) } ?: return
    assertWithMessage("Entered, and still waiting").that(waiting().map { it.account.id }).doesNotContain(interest.account.id)
    offerUndo(entry.id, books, previous = null, answered = answered)
}

// The interest, worked out a second time with java.time

private fun Books.Row.isPayDay(day: LocalDate): Boolean {
    val months = InterestPeriod.valueOf(text("interestEvery")).months
    return Math.floorMod(day.monthValue - text("interestMonth").toInt(), months) == 0 &&
        day.dayOfMonth == minOf(text("interestDay").toInt(), YearMonth.from(day).lengthOfMonth())
}

fun Books.Row.nextPayDay(after: LocalDate): LocalDate = generateSequence(after.plusDays(1)) { it.plusDays(1) }.first { isPayDay(it) }
fun Books.Row.lastPayDay(before: LocalDate): LocalDate = generateSequence(before.minusDays(1)) { it.minusDays(1) }.first { isPayDay(it) }

/** For the days from [first] up to the one before [end]. */
fun Books.interestOf(account: Books.Row, first: LocalDate, end: LocalDate): BigDecimal {
    val id = account.text("id")
    val changes = entriesOf(id).map { dayOf(it.time("timestamp")) to effect(it, id) }
    val sum = generateSequence(maxOf(first, dayOf(account.time("createdAt")))) { it.plusDays(1) }.takeWhile { it < end }
        .map { day -> changes.filter { it.first <= day }.fold(account.number("openingBalance")) { sum, change -> sum + change.second } }
        .filter { it.signum() > 0 }.fold(BigDecimal.ZERO, BigDecimal::add)
    val decimals = coins[account["currency"]]?.text("decimals")?.toInt() ?: 2
    return (sum * account.number("interestRate")).divide(BigDecimal(36_500), decimals, RoundingMode.HALF_UP)
}
