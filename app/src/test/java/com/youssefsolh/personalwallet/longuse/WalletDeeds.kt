package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.usecase.GoalDetails
import java.math.BigDecimal
// Wallets and savings goals

private fun Person.anyBalance(decimals: Int): BigDecimal = when (random.nextInt(4)) {
    0 -> BigDecimal.ZERO.setScale(decimals)
    1 -> anyAmount(decimals).negate()
    else -> anyAmount(decimals)
}

suspend fun Person.newWallet() {
    val books = books()
    val coin = books.coins.keys.toList().pick()!!
    val balance = anyBalance(books.decimals(coin))
    val name = next("Wallet")
    note("$name with $balance $coin")
    app.createWallet(name, balance, coin, isInTotal = !oneIn(4), account = anyTerms(books.decimals(coin)).takeIf { oneIn(2) })
    assertThat(books().wallets.single { it["name"] == name }.number("balance")).isEqualTo(balance)
}

suspend fun Person.changeWallet() {
    val books = books()
    val wallet = books.everyday().pick() ?: return
    val id = wallet.text("id")
    val hasEntries = books.entries.any { it["fromWalletId"] == id || it["toWalletId"] == id }
    val coin = if (oneIn(4)) books.coins.keys.toList().pick()!! else wallet.text("currency")
    val balance = if (oneIn(2)) anyBalance(books.decimals(coin)) else null
    note("${wallet["name"]}: ${wallet["balance"]} ${wallet["currency"]} -> $balance $coin")
    val difference = if (balance == null) BigDecimal.ZERO else balance - wallet.number("balance")
    val refusal = when {
        coin != wallet["currency"] && hasEntries -> DomainError.WALLET_CURRENCY_LOCKED
        // Without entries it is what the wallet starts with, else an entry of its own
        !hasEntries || !isTooLarge(books.worth(difference, coin, books.default!!.text("code"))) -> null
        else -> DomainError.AMOUNT_TOO_LARGE
    }
    expect(refusal, mapOf(id to difference)) { app.editWallet(id, next("Wallet"), balance, coin, isInTotal = !oneIn(4)) }
}

suspend fun Person.deleteWallet() {
    if (books().everyday().size < 2) newWallet()
    val books = books()
    val wallet = books.everyday().pick()!!
    val id = wallet.text("id")
    note("${wallet["name"]}")
    expect { app.deleteWallet(id) }
    assertThat(books().mine("debit_cards").filter { it["walletId"] == id && !it.isSet("isDeleted") }).isEmpty()
    // Its own entries go with it. Transfers changed another wallet, too, and stay
    val staying = books.entries.filter { it["type"] == "TRANSFER" || it["fromWalletId"] != id && it["toWalletId"] != id }
    assertThat(books().entries.map { it["id"] }).containsExactlyElementsIn(staying.map { it["id"] })
}

suspend fun Person.newGoal() {
    val books = books()
    val coin = books.coins.keys.toList().pick()!!
    val decimals = books.decimals(coin)
    val saved = if (oneIn(3)) anyAmount(decimals) else null
    val name = next("Goal")
    note("$name with $saved $coin")
    val id = expect { app.goals.create(GoalDetails(GoalLabel("🎯", name), coin, anyAmount(decimals), anyDateToCome(), saved)) }!!
    assertThat(books().balance(id)).isEquivalentAccordingToCompareTo(saved ?: BigDecimal.ZERO)
}

private fun Person.anyDateToCome(): Long? = if (oneIn(3)) null else clock.now + random.nextInt(5, 700) * DAY

private suspend fun Person.anyOpenGoal(): Books.Row? = pickOrMake({ books().openGoals() }) { newGoal() }

suspend fun Person.changeGoal() {
    val goal = anyOpenGoal() ?: return
    val books = books()
    val decimals = books.decimals(goal.text("currency"))
    val saved = if (oneIn(2)) anyAmount(decimals) else null
    note("${goal["name"]}, $saved at the start")
    val details = GoalDetails(GoalLabel("🏖️", next("Goal")), goal.text("currency"), anyAmount(decimals), anyDateToCome(), saved)
    expect(changes = mapOf(goal.text("id") to (saved?.minus(goal.number("openingBalance")) ?: BigDecimal.ZERO))) {
        app.goals.edit(goal.text("id"), details)
    }
}

suspend fun Person.putAside() = betweenGoalAndWallet { books, goal, wallet ->
    val coin = wallet.text("currency")
    val amount = anyAmount(books.decimals(coin))
    val arrives = books.worth(amount, coin, goal.text("currency"))
    note("$amount $coin from ${wallet["name"]} for ${goal["name"]}")
    val changes = mapOf(wallet.text("id") to amount.negate(), goal.text("id") to (arrives ?: BigDecimal.ZERO))
    val refusal = if (arrives == null) DomainError.NO_RATE_FOR_TRANSFER else books.refusesAmount(amount, coin, changes)
    val transfer = expect(refusal, changes) { app.goals.putAside(goal.text("id"), wallet.text("id"), amount) }
    transfer?.let { offerUndo(it.id, books, previous = null) }
}

suspend fun Person.takeOut() = betweenGoalAndWallet { books, goal, wallet ->
    val coin = goal.text("currency")
    val inIt = goal.number("balance")
    val amount = partOf(inIt, books.decimals(coin))
    val arrives = books.worth(amount, coin, wallet.text("currency"))
    note("$amount $coin of $inIt in ${goal["name"]} for ${wallet["name"]}")
    val changes = mapOf(goal.text("id") to amount.negate(), wallet.text("id") to (arrives ?: BigDecimal.ZERO))
    val refusal = when {
        amount > inIt -> DomainError.MORE_THAN_IN_GOAL
        arrives == null -> DomainError.NO_RATE_FOR_TRANSFER
        else -> books.refusesAmount(amount, coin, changes)
    }
    val transfer = expect(refusal, changes) { app.goals.takeOut(goal.text("id"), wallet.text("id"), amount) }
    // A finished goal that had got its money back is open again for good once it is emptied, also when that is taken back
    transfer?.takeUnless { goal["kind"] == "FINISHED_GOAL" && amount.compareTo(inIt) == 0 }?.let { offerUndo(it.id, books, previous = null) }
}

private suspend fun Person.betweenGoalAndWallet(move: suspend (Books, goal: Books.Row, wallet: Books.Row) -> Unit) {
    val goal = anyOpenGoal() ?: return
    val books = books()
    move(books, goal, books.everyday().pick() ?: return)
}

/** Finishing and deleting a goal both move what is in it, or what is missing in it. */
suspend fun Person.closeGoal(isDeletion: Boolean = oneIn(2)) = betweenGoalAndWallet { books, goal, wallet ->
    val inIt = goal.number("balance")
    val coin = goal.text("currency")
    val moves = books.worth(inIt, coin, wallet.text("currency"))
    note("${goal["name"]} with $inIt $coin into ${wallet["name"]}" + if (isDeletion) ", and delete it" else "")
    val changes = mapOf(goal.text("id") to inIt.negate(), wallet.text("id") to (moves ?: BigDecimal.ZERO))
    val refusal = when {
        inIt.signum() == 0 -> null
        moves == null -> DomainError.NO_RATE_FOR_TRANSFER
        else -> books.refusesAmount(inIt, coin, changes)
    }
    expect(refusal, changes) {
        if (isDeletion) app.goals.delete(goal.text("id"), wallet.text("id")) else app.goals.finish(goal.text("id"), wallet.text("id"))
    } ?: return@betweenGoalAndWallet
    assertWithMessage("Regular transfers for a goal that is closed").that(
        books().mine("recurring_transactions").filter { goal["id"] in listOf(it["fromWalletId"], it["toWalletId"]) && !it.isSet("isPaused") }
    ).isEmpty()
}

suspend fun Person.openGoal() {
    val goal = pickOrMake({ books().goals().filter { it["kind"] == "FINISHED_GOAL" } }) { closeGoal(isDeletion = false) } ?: return
    note("${goal["name"]}")
    expect { app.goals.reopen(goal.text("id")) }
}
