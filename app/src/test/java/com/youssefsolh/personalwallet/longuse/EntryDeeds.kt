package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.entity.tagsFromText
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AnsweredInterest
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.util.PaymentPlanner
import com.youssefsolh.personalwallet.domain.util.personKey
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.flow.first
// Entries and debts: what somebody writes down, changes, deletes and takes back

suspend fun Person.write(type: TransactionType) {
    val books = books()
    val wallet = books.everyday().pick() ?: return
    val coin = wallet.text("currency")
    val amount = anyAmount(books.decimals(coin))
    val id = wallet.text("id")
    val isIncome = type == TransactionType.INCOME
    val entry = Transaction(
        id = newId(), amount = amount, type = type, description = anyText(), categoryId = books.categoriesFor(type).pick()!!,
        fromWalletId = id.takeUnless { isIncome }, toWalletId = id.takeIf { isIncome }, timestamp = anyMoment(),
        createdAt = clock.now, updatedAt = clock.now, tags = anyTags(), debitCardId = anyDebitCard(books, wallet)
    ).let { if (oneIn(3)) split(it, books) else it }
    note("$amount $coin, ${wallet["name"]}")
    val changes = mapOf(id to if (isIncome) amount else amount.negate())
    expect(books.refusesAmount(amount, coin, changes), changes) { app.addTransaction(entry) } ?: return
    requireRecordOf(entry.id, books, coin)
    offerUndo(entry.id, books, previous = null)
}

/** Often a debit card of the wallet, if it has one. */
private fun Person.anyDebitCard(books: Books, wallet: Books.Row): String? = books.debitCardsOf(wallet).pick()?.get("id")?.takeUnless { oneIn(4) }

/** The same once more today, with its parts and tags. */
suspend fun Person.repeatEntry() {
    // What somebody else has paid was in no wallet, and the form asks for one
    fun Books.repeatable() = entries.filter {
        it["type"] != "TRANSFER" && !isFee(it) && it.text("categoryId") !in SystemCategories.ids && (it["fromWalletId"] ?: it["toWalletId"]) != null
    }
    val row = pickOrMake({ books().repeatable() }) { write(TransactionType.EXPENSE) } ?: return
    val books = books()
    val earlier = app.transactions.getTransactionById(row.text("id"))!!
    val coin = books.coinOf(row)
    note("${row["type"]} ${row["amount"]} $coin in ${maxOf(earlier.parts.size, 1)} parts")
    val again = Transaction(
        id = newId(), amount = earlier.amount, type = earlier.type, description = earlier.description, categoryId = earlier.categoryId,
        fromWalletId = earlier.fromWalletId, toWalletId = earlier.toWalletId, timestamp = clock.now, createdAt = clock.now, updatedAt = clock.now,
        parts = earlier.parts, tags = earlier.tags
    )
    val changes = books.wallets.associate { it.text("id") to again.effectOn(it.text("id")) }
    expect(books.refusesAmount(again.amount, coin, changes), changes) { app.addTransaction(again) } ?: return
    val after = books()
    assertThat(after.shares(after.entry(again.id))).isEqualTo(books.shares(row))
    offerUndo(again.id, books, previous = null)
}

/** One receipt for several categories. Too small an amount stays in one piece. */
private fun Person.split(entry: Transaction, books: Books): Transaction {
    val categories = books.categoriesFor(entry.type)
    val parts = mutableListOf<TransactionPart>()
    var rest = entry.amount
    repeat(random.nextInt(1, 4)) {
        val part = rest.multiply(BigDecimal(random.nextInt(1, 100))).movePointLeft(2).setScale(maxOf(entry.amount.scale(), 0), RoundingMode.DOWN)
        if (part.signum() > 0 && part < rest) {
            parts += TransactionPart(categories.pick()!!, part, anyText())
            rest -= part
        }
    }
    if (parts.isEmpty()) return entry.copy(parts = emptyList())
    parts += TransactionPart(categories.pick()!!, rest, anyText())
    note("in ${parts.size} parts, ")
    return entry.copy(parts = parts, categoryId = parts.first().categoryId)
}

/** Each entry keeps what it was worth on its day. */
private suspend fun Person.requireRecordOf(entryId: String, before: Books, coin: String) {
    val stored = books().entry(entryId)
    val default = before.default!!.text("code")
    val worth = before.worth(stored.number("amount"), coin, default)
    assertThat(stored["original_currency"]).isEqualTo(coin)
    assertThat(stored["default_currency"]).isEqualTo(default)
    assertWithMessage("Worth on its day").that(stored.number("amount_in_default_currency")).isEquivalentAccordingToCompareTo(worth ?: BigDecimal.ZERO)
    val rate = if (worth == null) BigDecimal.ZERO else before.rate(coin)!!
    assertWithMessage("Rate of its day").that(stored.number("exchange_rate")).isEquivalentAccordingToCompareTo(rate)
}

private fun Transaction.effectOn(walletId: String): BigDecimal {
    val leaves = if (type != TransactionType.INCOME && fromWalletId == walletId) amount else BigDecimal.ZERO
    val arrives = if (type != TransactionType.EXPENSE && toWalletId == walletId) destinationAmount ?: amount else BigDecimal.ZERO
    return arrives - leaves
}

suspend fun Person.offerUndo(entryId: String, before: Books, previous: Transaction?, previousFee: Transaction? = null, answered: AnsweredInterest? = null) {
    val saved = SavedEntry(app.transactions.getTransactionById(entryId)!!, previous, previousFee, answered)
    fun refusal(books: Books): DomainError? {
        val row = books.entries.firstOrNull { it["id"] == entryId }
        val changes = when {
            row == null -> emptyMap()
            previous == null -> books.withoutEntry(listOf(entryId))
            else -> books.wallets.associate { it.text("id") to previous.effectOn(it.text("id")) - books.effect(row, it.text("id")) }
        }
        return when {
            previous == null && row?.isSet("debtSettled") == true -> DomainError.DEBT_SETTLED_CANNOT_DELETE
            previous == null -> DomainError.MORE_THAN_IN_GOAL.takeIf { books.overdrawsGoal(changes) }
            row?.time("updatedAt") != saved.transaction.updatedAt -> DomainError.UNDO_NOT_POSSIBLE
            previous.hasPlaceIn(books) || previous.isIn(saved.transaction) ->
                DomainError.MORE_THAN_IN_GOAL.takeIf { books.overdrawsGoal(changes) }
            else -> DomainError.UNDO_NOT_POSSIBLE
        }
    }
    undoable = Undoable("what was saved", before, clock.now, ::refusal) { app.undoSaved(saved) }
}

/** Whether it can be put back: its wallet is there, and still in the same currency. */
private fun Transaction.hasPlaceIn(books: Books): Boolean {
    val (from, to) = books.wallet(fromWalletId) to books.wallet(toWalletId)
    val counting = if (type == TransactionType.INCOME) to else from
    return (from != null || to != null) && (counting == null || counting["currency"] == originalCurrency)
}

private fun Transaction.isIn(other: Transaction) = fromWalletId == other.fromWalletId && toWalletId == other.toWalletId

suspend fun Person.move(isDebt: Boolean = oneIn(3)) {
    if (books().wallets.size < 2) newWallet()
    val books = books()
    val places = books.everyday() + books.openGoals()
    val from = places.pick() ?: return
    val to = places.filterNot { it === from }.pick() ?: return
    val coin = from.text("currency")
    val toCoin = to.text("currency")
    val amount = anyAmount(books.decimals(coin))
    // What arrived may be typed, too: a bank has rates of its own
    val typed = if (coin != toCoin && oneIn(2)) anyAmount(books.decimals(toCoin)) else null
    val arrives = typed ?: books.worth(amount, coin, toCoin)
    // A savings goal pays no fee
    val fee = if (!from.isGoal && oneIn(3)) anyAmount(books.decimals(coin)) else null
    note("$amount $coin from ${from["name"]} to ${to["name"]}, ${typed?.toString() ?: "at the rate"} $toCoin")
    if (fee != null) note(", and a fee of $fee")
    val entry = Transaction(
        id = newId(), amount = amount, type = TransactionType.TRANSFER, description = anyText(), categoryId = SystemCategories.TRANSFER,
        fromWalletId = from.text("id"), toWalletId = to.text("id"),
        // Money for a goal is nobody's debt
        isDebt = isDebt && !from.isGoal && !to.isGoal, timestamp = anyMoment(),
        createdAt = clock.now, updatedAt = clock.now, destinationAmount = typed, debitCardId = anyDebitCard(books, from)
    )
    val changes = mapOf(from.text("id") to amount.negate() - (fee ?: BigDecimal.ZERO), to.text("id") to (arrives ?: BigDecimal.ZERO))
    val refusal = when {
        arrives == null -> DomainError.NO_RATE_FOR_TRANSFER
        else -> books.refusesAmount(amount, coin, changes) ?: fee?.let { books.refusesAmount(it, coin, changes) }
    }
    expect(refusal, changes) { app.addTransaction(entry, fee) } ?: return
    requireRecordOf(entry.id, books, coin)
    requireFeeOf(entry.id, fee)
    // What the bank takes for it is taken with the same card
    books().let { after -> after.feeOf(after.entry(entry.id))?.let { assertThat(it["debitCardId"]).isEqualTo(entry.debitCardId) } }
    offerUndo(entry.id, books, previous = null)
}

/** [amount] is what the transfer has cost, null when nothing. */
private suspend fun Person.requireFeeOf(entryId: String, amount: BigDecimal?) {
    val after = books()
    val fee = after.feeOf(after.entry(entryId))
    assertWithMessage("Fee").that(fee?.number("amount")?.stripTrailingZeros()).isEqualTo(amount?.stripTrailingZeros())
}

suspend fun Person.changeEntry() {
    // What a transfer has cost is changed with the transfer
    suspend fun choices() = books().let { books ->
        books.entries.filterNot { it.text("categoryId") in SystemCategories.bookedElsewhereIds || books.isFee(it) || books.isInterest(it) || it["sharedTotal"] != null }
    }
    val row = pickOrMake(::choices) { write(TransactionType.EXPENSE) } ?: return
    val books = books()
    val stored = app.transactions.getTransactionById(row.text("id"))!!
    val feeRow = books.feeOf(row)
    val storedFee = feeRow?.let { app.transactions.getTransactionById(it.text("id"))!! }
    val coin = books.coinOf(row)
    val isIncome = stored.type == TransactionType.INCOME
    val isTransfer = stored.type == TransactionType.TRANSFER
    val everyday = books.everyday().map { it.text("id") }
    val changed = when (random.nextInt(6)) {
        0, 1 -> stored.copy(amount = anyAmount(books.coins[coin]?.let { books.decimals(coin) } ?: 2))
        2 -> stored.copy(timestamp = anyMoment(), description = anyText(), tags = anyTags())
        3 -> if (isTransfer) stored else stored.copy(categoryId = books.categoriesFor(stored.type).pick()!!)
        4 -> when {
            isTransfer -> stored.copy(fromWalletId = everyday.filterNot { it == stored.toWalletId }.pick() ?: return)
            isIncome -> stored.copy(toWalletId = everyday.pick())
            else -> stored.copy(fromWalletId = everyday.pick())
        }
        // Money that was earned after all, or the other way round
        else -> if (isTransfer) {
            stored.copy(
                type = TransactionType.EXPENSE, fromWalletId = everyday.pick() ?: return, toWalletId = null, isDebt = false,
                destinationAmount = null, categoryId = books.categoriesFor(TransactionType.EXPENSE).pick()!!
            )
        } else {
            stored.copy(
                type = if (isIncome) TransactionType.EXPENSE else TransactionType.INCOME,
                fromWalletId = stored.toWalletId, toWalletId = stored.fromWalletId,
                categoryId = books.categoriesFor(if (isIncome) TransactionType.EXPENSE else TransactionType.INCOME).pick()!!
            )
        }
    }
    val keepsParts = changed.type == stored.type && changed.amount == stored.amount && changed.categoryId == stored.categoryId
    val entered = when {
        changed.type != TransactionType.TRANSFER && oneIn(4) -> split(changed, books)
        keepsParts -> changed
        else -> changed.copy(parts = emptyList())
    }
    note("${row["type"]} ${stored.amount} $coin -> ${entered.type} ${entered.amount}")
    note(" from ${books.name(entered.fromWalletId)} to ${books.name(entered.toWalletId)}")

    val sameWallets = entered.type == stored.type && entered.fromWalletId == stored.fromWalletId && entered.toWalletId == stored.toWalletId
    val sameAmount = entered.amount.compareTo(stored.amount) == 0
    val isSettlement = books.entries.any { it["relatedTransactionId"] == stored.id && it.isSet("isDebt") }
    val newCoin = books.wallet(if (entered.type == TransactionType.INCOME) entered.toWalletId else entered.fromWalletId)?.text("currency") ?: coin
    val arrivesIn = books.wallet(entered.toWalletId)?.text("currency") ?: newCoin
    val staysTransfer = entered.type == TransactionType.TRANSFER
    // The form also says what has really arrived, and what it has cost. Mostly nobody touches that
    val typed = if (staysTransfer && newCoin != arrivesIn && oneIn(3)) anyAmount(books.decimals(arrivesIn)) else null
    val payer = books.wallet(entered.fromWalletId)?.takeIf { staysTransfer && !it.isGoal }
    val cost = when {
        payer == null -> BigDecimal.ZERO
        oneIn(3) -> if (oneIn(2)) BigDecimal.ZERO else anyAmount(books.decimals(newCoin))
        // With a wallet in another currency it is the same number, as far as that has such small coins
        storedFee != null && !sameWallets -> storedFee.amount.setScale(books.decimals(newCoin), RoundingMode.UP)
        else -> storedFee?.amount ?: BigDecimal.ZERO
    }
    if (typed != null) note(", and $typed $arrivesIn arrived")
    if (storedFee != null || cost.signum() > 0) note(", fee ${storedFee?.amount} -> $cost")
    val sameLegs = sameWallets && sameAmount && (typed == null || typed.compareTo(stored.destinationAmount) == 0)
    // A few pounds can have been worth no cent. Then they tell nothing about the rate
    val keepsRate = sameWallets && (sameLegs || stored.amount.signum() > 0)
    val arrives = when {
        !staysTransfer -> entered.amount
        typed != null -> typed
        sameWallets && sameAmount -> stored.destinationAmount ?: stored.amount
        keepsRate -> stored.destinationAmount?.let { arrived ->
            atTheRateOf(stored, arrived, entered.amount, books, books.wallet(stored.toWalletId)?.text("currency"))
        } ?: entered.amount
        else -> books.worth(entered.amount, newCoin, arrivesIn)
    }
    val changes = books.wallets.associate { wallet ->
        val id = wallet.text("id")
        var change = books.effect(row, id).negate() - (feeRow?.let { books.effect(it, id) } ?: BigDecimal.ZERO)
        if (payer === wallet) change -= cost
        if (entered.type != TransactionType.INCOME && entered.fromWalletId == id) change -= entered.amount
        if (entered.type != TransactionType.EXPENSE && entered.toWalletId == id) change += arrives ?: BigDecimal.ZERO
        id to change
    }
    // It stays in the currency that was the default one on its day
    val worth = when {
        !keepsRate -> books.worth(entered.amount, newCoin, books.default!!.text("code"))
        sameAmount -> stored.amountInDefaultCurrency
        else -> atTheRateOf(stored, stored.amountInDefaultCurrency, entered.amount, books, stored.defaultCurrency)
    }
    // The fee also keeps the rate of its day, as long as the same wallet pays it
    val worthOfCost = when {
        storedFee == null || !sameWallets -> books.worth(cost, newCoin, books.default!!.text("code"))
        cost.compareTo(storedFee.amount) == 0 -> storedFee.amountInDefaultCurrency
        else -> atTheRateOf(storedFee, storedFee.amountInDefaultCurrency, cost, books, storedFee.defaultCurrency)
    }
    val refusal = when {
        !sameLegs && stored.isDebt && stored.debtSettled -> DomainError.DEBT_SETTLED_CANNOT_EDIT
        !sameLegs && isSettlement -> DomainError.SETTLEMENT_CANNOT_EDIT
        arrives == null -> DomainError.NO_RATE_FOR_TRANSFER
        sameLegs && cost.signum() == 0 -> null
        isTooLarge(arrives) -> DomainError.AMOUNT_TOO_LARGE
        else -> books.refusesAmount(entered.amount, newCoin, changes, worth) ?: books.refusesAmount(cost, newCoin, changes, worthOfCost)
    }
    // Zero takes a fee away, and is only said about a transfer that has one
    val fee = cost.takeIf { it.signum() > 0 || storedFee != null }
    expect(refusal, changes) { app.updateTransaction(stored, entered, fee, typed) } ?: return
    val after = books().entry(stored.id)
    assertThat(app.transactions.getTransactionById(stored.id)!!.parts).isEqualTo(entered.parts)
    assertWithMessage("Worth on its day").that(after.number("amount_in_default_currency")).isEquivalentAccordingToCompareTo(worth ?: BigDecimal.ZERO)
    if (!keepsRate) requireRecordOf(stored.id, books, newCoin)
    requireFeeOf(stored.id, cost.takeIf { it.signum() > 0 })
    // What was found at the bank was this amount, in this wallet and on this day
    val isStillFound = stored.isChecked && sameLegs && dayOf(stored.timestamp) == dayOf(entered.timestamp)
    assertWithMessage("Still found at the bank").that(after.isSet("isChecked")).isEqualTo(isStillFound)
    offerUndo(stored.id, books, previous = stored, previousFee = storedFee)
}

private fun Books.name(walletId: String?): String? = walletId?.let { wallet(it)?.text("name") ?: "a deleted wallet" }

/**
 * What another amount is in the currency [code], after the first one was [converted] in it: at the
 * rate it was converted at. Where that is one the app knows, of that day or today's, it is known
 * exactly. A rate of the bank is only known from what arrived, as exactly as that was rounded.
 */
private fun Person.atTheRateOf(stored: Transaction, converted: BigDecimal, amount: BigDecimal, books: Books, code: String?): BigDecimal {
    val coin = stored.originalCurrency
    val decimals = books.coins[code]?.let { books.decimals(code!!) } ?: maxOf(converted.scale(), 0)
    if (code == stored.defaultCurrency && code in books.coins && coin in books.coins && code != coin) {
        fun ofItsDay(amount: BigDecimal) = books.converted(amount, stored.exchangeRate, BigDecimal.ONE, decimals)
        if (ofItsDay(stored.amount)?.compareTo(converted) == 0) return ofItsDay(amount)!!
    }
    if (code != null && books.worth(stored.amount, coin, code)?.compareTo(converted) == 0) return books.worth(amount, coin, code)!!
    if (code != null && code != coin) {
        // A tap on the form offers what arrives at either of the two rates
        for (second in listOf(false, true)) {
            if (books.worthAt(second, stored.amount, coin, code)?.compareTo(converted) == 0) return books.worthAt(second, amount, coin, code)!!
        }
    }
    return (converted * amount).divide(stored.amount, decimals, RoundingMode.HALF_UP)
}

suspend fun Person.deleteEntry() {
    val row = pickOrMake({ books().entries }) { write(TransactionType.EXPENSE) } ?: return
    val books = books()
    val entry = app.transactions.getTransactionById(row.text("id"))!!
    note("${row["type"]} ${row["amount"]} ${row["description"]}")
    val refusal = when {
        row.isSet("debtSettled") -> DomainError.DEBT_SETTLED_CANNOT_DELETE
        row.text("categoryId") in SystemCategories.personDebtIds -> DomainError.TRANSACTION_BELONGS_TO_DEBT
        row.text("categoryId") in SystemCategories.circleIds -> DomainError.TRANSACTION_BELONGS_TO_CIRCLE
        row.text("categoryId") in SystemCategories.loanIds || books.isInterest(row) -> DomainError.TRANSACTION_BELONGS_TO_LOAN
        row["sharedTotal"] != null -> DomainError.EXPENSE_IS_SHARED
        else -> null
    }
    // What a transfer has cost goes with it
    val changes = books.withoutEntry(listOf(row["id"], books.feeOf(row)?.get("id")))
    val deleted = expect(refusal, changes) { app.deleteTransaction(entry) } ?: return
    // A second tap finds nothing to delete
    assertThat(expect { app.deleteTransaction(entry) }).isNull()
    val hadPlace = entry.hasPlaceIn(books)
    val debtId = books.entries.firstOrNull { it.isSet("isDebt") && it["relatedTransactionId"] == entry.id }?.text("id")
    fun refusal(books: Books): DomainError? {
        // It may be back already, from the page with what was deleted
        if (books.entries.any { it["id"] == entry.id }) return null
        val isKept = books.mine("transactions").any { it["id"] == entry.id }
        val debt = books.entries.firstOrNull { it["id"] == debtId }
        val hasPlace = !hadPlace || entry.hasPlaceIn(books)
        val isOpen = debtId == null || debt != null && debt.isSet("isDebt") && !debt.isSet("debtSettled")
        if (!isKept || !hasPlace || !isOpen) return DomainError.UNDO_NOT_POSSIBLE
        return DomainError.MORE_THAN_IN_GOAL.takeIf { books.overdrawsGoal(books.wallets.associate { it.text("id") to entry.effectOn(it.text("id")) }) }
    }
    undoable = Undoable("the deletion", books, clock.now, ::refusal) { app.undoDelete(deleted) }
}

/** What is undone is as it was, to the last digit. */
suspend fun Person.undo() {
    fun offered() = listOfNotNull(undoable, undoableImport, restores.lastOrNull())
    if (offered().isEmpty()) write(TransactionType.EXPENSE)
    val last = offered().maxByOrNull { it.time } ?: return
    note(last.what)
    if (last === undoableImport && last.isGone(books())) {
        val before = books()
        assertThat(last.undo().isFailure).isTrue()
        before.requireSame(books(), "Undoing an import that is gone")
        undoableImport = null
        return
    }
    val refusal = last.refusal(books())
    if (refusal != null) {
        expect(refusal) { last.undo() }
        undoable = null
        return
    }
    val untilNow = books()
    (endingHalfWay(untilNow) { last.undo() } ?: last.undo()).getOrThrow()
    last.check(untilNow, books())
    // Currencies belong to the phone: those that came with a backup stay
    last.before?.requireSame(books(), "Undoing ${last.what}", except = if (last in restores) setOf("currencies") else emptySet())
    // Twice changes nothing more, as after a second tap on the button
    if (last === undoable) {
        val after = books()
        last.undo()
        after.requireSame(books(), "Undoing ${last.what} twice")
    }
    when (last) {
        undoable -> undoable = null
        undoableImport -> undoableImport = null
        else -> {
            restores -= last
            // It was in the data that has gone with it
            undoableImport = null
        }
    }
}

suspend fun Person.settle() {
    val row = pickOrMake({ books().entries.filter { it.isSet("isDebt") && !it.isSet("debtSettled") } }) { move(isDebt = true) } ?: return
    val books = books()
    val debt = app.transactions.getTransactionById(row.text("id"))!!
    note("${row["amount"]} between ${books.name(row["fromWalletId"])} and ${books.name(row["toWalletId"])}")
    // The money goes back the way it came
    val changes = books.wallets.associate { it.text("id") to books.effect(row, it.text("id")).negate() }
    val owing = books.wallet(row["toWalletId"])
    val refusal = if (owing == null) {
        books.refusesAmount(row.number("amount"), row.text("original_currency"), changes)
    } else {
        books.refusesAmount(row.number("destination_amount"), owing.text("currency"), changes)
    }
    expect(refusal, changes) { app.settleDebt(debt) } ?: return
    expect(DomainError.DEBT_NOT_OPEN) { app.settleDebt(debt) }
}

suspend fun Person.lend(to: String = if (oneIn(2)) next("Sam") else listOf("Sara", "Alex").pick()!!) {
    val books = books()
    val wallet = if (oneIn(3)) null else books.everyday().pick()
    val coin = wallet?.text("currency") ?: books.coins.keys.toList().pick()!!
    val amount = anyAmount(books.decimals(coin))
    val direction = if (oneIn(2)) DebtDirection.LENT else DebtDirection.BORROWED
    note("$direction $amount $coin, $to, ${wallet?.get("name") ?: "in none of the wallets"}")
    val debt = PersonDebt(
        id = newId(), person = to, direction = direction, amount = amount, currency = coin, description = anyText(),
        date = anyMoment(), dueDate = anyMoment().takeIf { oneIn(2) }, createdAt = clock.now, updatedAt = clock.now
    )
    val changes = wallet?.let { mapOf(it.text("id") to if (direction == DebtDirection.LENT) amount.negate() else amount) }.orEmpty()
    val refusal = wallet?.let { books.refusesAmount(amount, coin, changes) }
    expect(refusal, changes) { app.personDebts.add(debt, wallet?.text("id")) }
}

private suspend fun Person.anyDebt(): Books.Row? = pickOrMake({ books().mine("person_debts") }) { lend() }

suspend fun Person.payBack() {
    val debt = anyDebt() ?: return
    val books = books()
    val left = debt.number("amount") - books.paid(debt)
    val coin = debt.text("currency")
    val amount = partOf(left, books.decimals(coin))
    val wallet = if (oneIn(3)) null else books.everyday().filter { it["currency"] == coin }.pick()
    note("$amount of $left $coin to ${debt["person"]}, ${wallet?.get("name")}")
    val changes = wallet?.let { mapOf(it.text("id") to if (debt["direction"] == "LENT") amount else amount.negate()) }.orEmpty()
    val refusal = if (amount > left) DomainError.PAYMENT_TOO_LARGE else wallet?.let { books.refusesAmount(amount, coin, changes) }
    expect(refusal, changes) { app.personDebts.addPayment(debt.text("id"), amount, anyMoment(), wallet?.text("id")) }
}

private fun Books.withoutEntry(ids: List<String?>): Map<String, BigDecimal> {
    val gone = entries.filter { it["id"] in ids }
    return wallets.associate { wallet ->
        val id = wallet.text("id")
        id to gone.fold(BigDecimal.ZERO) { sum, entry -> sum - effect(entry, id) }
    }
}

suspend fun Person.deletePayment() {
    val payment = pickOrMake({ books().mine("debt_payments") }) { payBack() } ?: return
    val books = books()
    note("${payment["amount"]}")
    val deleted = expect(changes = books.withoutEntry(listOf(payment["transactionId"]))) {
        app.personDebts.deletePayment(payment.text("debtId"), payment.text("id"))
    }
    mayTakeBack(books) { app.personDebts.restorePayment(deleted!!) }
}

/** One payment for all that is open with somebody in one currency, or a part of it. What both owe each other can be set off. */
suspend fun Person.paySeveral() {
    val debt = anyDebt() ?: return
    val name = debt.text("person")
    val coin = debt.text("currency")
    if (books().mine("person_debts").count { it["person"] == name } < 2) lend(name)
    val books = books()
    val debts = app.debts.getAll().first().filter { personKey(it.debt.person) == personKey(name) }
    fun left(direction: String) = books.mine("person_debts")
        .filter { it["person"] == name && it["currency"] == coin && it["direction"] == direction }
        .fold(BigDecimal.ZERO) { sum, it -> sum + it.number("amount") - books.paid(it) }
    val (lent, borrowed) = left("LENT") to left("BORROWED")
    if (lent.signum() == 0 && borrowed.signum() == 0) return
    val isSettlement = oneIn(2)
    val plan = if (isSettlement) {
        PaymentPlanner.settlement(debts, coin)
    } else {
        val (direction, open) = if (lent.signum() > 0) DebtDirection.LENT to lent else DebtDirection.BORROWED to borrowed
        PaymentPlanner.payment(debts, coin, direction, partOf(open, books.decimals(coin)).min(open))
    }
    val wallet = if (oneIn(3)) null else books.everyday().filter { it["currency"] == coin }.pick()
    note("; ${if (isSettlement) "settle" else "pay"} ${plan.amount} $coin of $lent lent and $borrowed borrowed, $name, ${wallet?.get("name")}")
    if (isSettlement) assertThat(plan.amount).isEquivalentAccordingToCompareTo((lent - borrowed).abs())
    val change = if (plan.direction == DebtDirection.LENT) plan.amount else plan.amount.negate()
    val changes = wallet?.let { mapOf(it.text("id") to change) }.orEmpty()
    val refusal = wallet?.let { books.refusesAmount(plan.amount, coin, changes) }
    val payments = expect(refusal, changes) { app.personDebts.addPayments(plan.parts, anyMoment(), wallet?.text("id")) } ?: return
    val after = books()
    val open = after.mine("person_debts").filter { it["person"] == name && it["currency"] == coin }
    val stillOpen = open.fold(BigDecimal.ZERO) { sum, it -> sum + it.number("amount") - after.paid(it) }
    assertWithMessage("What is still open").that(stillOpen)
        .isEquivalentAccordingToCompareTo(if (isSettlement) BigDecimal.ZERO else lent + borrowed - plan.amount)
    mayTakeBack(books) { app.personDebts.undoPayments(payments) }
}

internal fun Books.paid(debt: Books.Row): BigDecimal =
    mine("debt_payments").filter { it["debtId"] == debt["id"] }.fold(BigDecimal.ZERO) { sum, it -> sum + it.number("amount") }

suspend fun Person.rename() {
    val debt = anyDebt() ?: return
    val name = if (oneIn(2)) "Sara" else next("Sam")
    note("${debt["person"]} is $name")
    val count = books().mine("person_debts").count { it["person"] == debt["person"] || it["person"] == name }
    expect { app.personDebts.rename(debt.text("person"), name) }
    assertThat(books().mine("person_debts").count { it["person"] == name }).isEqualTo(count)
}

suspend fun Person.changeDebt() {
    val debt = anyDebt() ?: return
    note("${debt["person"]}")
    expect { app.personDebts.edit(debt.text("id"), next("Alex"), anyText(), dueDate = anyMoment()) }
}

/** Somebody else has paid the bill, and does not want the rest. That was no expense then. */
private suspend fun Person.giveUpOwing(debt: Books.Row, bill: Books.Row) {
    val paid = books().paid(debt)
    val refusal = DomainError.DEBT_NOT_OPEN.takeIf { paid.compareTo(debt.number("amount")) == 0 }
    expect(refusal) { app.sharedExpense.giveUp(debt.text("id")) } ?: return
    val left = books().entries.firstOrNull { it["id"] == bill["id"] }
    if (paid.signum() == 0) assertThat(left).isNull() else assertThat(left!!.number("amount")).isEquivalentAccordingToCompareTo(paid)
}

suspend fun Person.deleteDebt() {
    val debt = anyDebt() ?: return
    val books = books()
    val payments = books.mine("debt_payments").filter { it["debtId"] == debt["id"] }
    note("${debt["person"]} with ${payments.size} payments")
    val bill = debt["expenseId"]?.let(books::entry)
    if (bill != null) {
        if (debt["direction"] == "BORROWED") return giveUpOwing(debt, bill)
        // The money for a bill was spent, so no wallet changes, and what is still open is the user's own part from now on
        val open = debt.number("amount") - books.paid(debt)
        val refusal = if (open.signum() == 0) DomainError.DEBT_NOT_OPEN else books.refusesAmount(bill.number("amount") + open, books.coinOf(bill), emptyMap())
        expect(refusal) { app.sharedExpense.giveUp(debt.text("id")) } ?: return
        assertThat(books().entry(bill.text("id")).number("amount")).isEquivalentAccordingToCompareTo(bill.number("amount") + open)
        return
    }
    expect(changes = books.withoutEntry(payments.map { it["transactionId"] } + debt["transactionId"])) {
        app.personDebts.delete(debt.text("id"))
    }
}

private val TAGS = listOf("Holiday 2027", "Café", "العمرة", "=1+1", "Work 🚌")

/** Most entries have none. */
fun Person.anyTags(): List<String> = if (oneIn(3)) TAGS.shuffled(random).take(random.nextInt(1, 4)) else emptyList()

/** Renames a tag, joins it with another one, or deletes it. Nothing else changes, and all of it can be undone. */
suspend fun Person.changeTag() {
    suspend fun inUse() = app.tags.observeTags().first()
    val tag = pickOrMake(::inUse) { write(TransactionType.EXPENSE) } ?: return
    val before = books()
    val other = inUse().filterNot { it.name == tag.name }.pick()
    val newName = if (other != null && oneIn(3)) other.name.uppercase() else TAGS.pick()!!
    val isDeleting = oneIn(3)
    note(if (isDeleting) "without ${tag.name}" else "${tag.name} is $newName")
    val changes = expect { if (isDeleting) app.changeTag.delete(tag.name) else app.changeTag.rename(tag.name, newName) }!!
    val withIt = before.entries.count { tag.name in tagsFromText(it["tags"]) }
    assertThat(withIt).isEqualTo(tag.uses)
    val after = inUse().associate { it.name to it.uses }
    if (isDeleting) {
        assertThat(after).doesNotContainKey(tag.name)
    } else {
        assertThat(after.values.max()).isAtLeast(withIt)
    }
    assertThat(books().entries.map { it["id"] }).containsExactlyElementsIn(before.entries.map { it["id"] })
    mayTakeBack(before) { app.changeTag.undo(changes) }
}
