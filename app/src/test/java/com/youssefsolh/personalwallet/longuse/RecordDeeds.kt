package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.HowPaid
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.loans.LoanAnswer
import com.youssefsolh.personalwallet.domain.loans.LoanDetails
import com.youssefsolh.personalwallet.domain.loans.LoanPlanner
import com.youssefsolh.personalwallet.domain.loans.LoanTerms
import com.youssefsolh.personalwallet.domain.loans.PaymentSplit
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import java.math.BigDecimal

// Bills shared with friends, savings circles, loans and belongings, the way their records and transactions belong together

private val Person.today: Long get() = dayOf(clock.now).toEpochDay()

private fun Person.booking(amount: BigDecimal, wallet: String, isIncome: Boolean, category: String, sharedTotal: BigDecimal? = null) = Transaction(
    id = newId(), amount = amount, type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE, description = anyText(),
    categoryId = category, fromWalletId = wallet.takeUnless { isIncome }, toWalletId = wallet.takeIf { isIncome }, timestamp = anyMoment(),
    createdAt = clock.now, updatedAt = clock.now, sharedTotal = sharedTotal
)

/** What the balances are without these, as far as they are still there: with a wallet its entries are gone. */
private fun Books.without(ids: Collection<String?>): Map<String, BigDecimal> {
    val gone = entries.filter { entry -> entry.text("id") in ids }
    return wallets.associate { wallet -> wallet.text("id") to gone.fold(BigDecimal.ZERO) { sum, entry -> sum - effect(entry, wallet.text("id")) } }
}

// Bills

suspend fun Person.shareBill() {
    val books = books()
    val wallet = books.everyday().pick() ?: return
    val id = wallet.text("id")
    val coin = wallet.text("currency")
    val parts = List(random.nextInt(2, 5)) { anyAmount(books.decimals(coin)) }
    val total = parts.reduce(BigDecimal::add)
    note("$total $coin from ${wallet["name"]}, of it ${parts.first()} for oneself, the others ${parts.drop(1)}")
    val expense = booking(parts.first(), id, isIncome = false, books.categoriesFor(TransactionType.EXPENSE).pick()!!, sharedTotal = total)
    val friends = parts.drop(1).map { FriendPart(next("Friend"), it) }
    // One after the other, so each on the way has to be storable as well
    val refusal = parts.firstNotNullOfOrNull { books.refusesAmount(it, coin, mapOf(id to it.negate())) }
        ?: books.refusesAmount(parts.first(), coin, mapOf(id to total.negate()))
    expect(refusal, mapOf(id to total.negate())) {
        app.sharedExpense.save(null, expense, Sharing.PaidByMe(friends))
    } ?: return
    val spentBefore = books.reported("EXPENSE", Long.MIN_VALUE, Long.MAX_VALUE).size
    assertWithMessage("Only one's own part is spent").that(books().reported("EXPENSE", Long.MIN_VALUE, Long.MAX_VALUE)).hasSize(spentBefore + 1)
}

/** The expense goes with all its debts and with what was paid back. */
suspend fun Person.deleteSharedBill() {
    suspend fun choices() = books().let { books ->
        val owing = books.mine("person_debts").map { it["expenseId"] }.toSet()
        books.entries.filter { entry -> entry["id"] in owing }
    }
    val row = pickOrMake(::choices) { shareBill() } ?: return
    val books = books()
    val expenseId = row.text("id")
    val debts = app.debts.getOfExpense(expenseId)
    note("${row["amount"]} with ${debts.size} debts")
    val ids = debts.flatMap { item -> item.payments.map { it.transactionId } + item.debt.transactionId } + expenseId
    val stored = app.transactions.getTransactionById(expenseId)!!
    val deleted = expect(changes = books.without(ids)) { app.sharedExpense.delete(stored).map { it!! } } ?: return
    val gone = debts.map { it.debt.id }
    assertThat(books().mine("person_debts").map { it["id"] }.intersect(gone.toSet())).isEmpty()
    assertThat(app.debts.getOfExpense(expenseId, deleted = true).map { it.debt.id }).containsExactlyElementsIn(gone)
    mayTakeBack(books) { app.sharedExpense.undoDelete(deleted) }
}

/** Another total, other parts, another payer, or nobody has a part any more. */
suspend fun Person.changeSharedBill() {
    val row = pickOrMake({ books().entries.filter { it["sharedTotal"] != null } }) { if (oneIn(2)) billOfAnother() else shareBill() } ?: return
    val books = books()
    val stored = app.transactions.getTransactionById(row.text("id"))!!
    val debts = books.mine("person_debts").filter { it["expenseId"] == stored.id }
    val wallet = books.wallet(stored.fromWalletId)
    val coin = books.coinOf(row)
    val mine = anyAmount(books.decimals(coin))
    val isUnshared = oneIn(5) && wallet != null
    val payer = if (wallet == null) debts.first().text("person") else null
    // Some stay with another part, one may go, one may be new
    val friends = if (payer != null || isUnshared) {
        emptyList()
    } else {
        val staying = debts.filterNot { oneIn(4) }.map { FriendPart(it.text("person"), if (oneIn(2)) it.number("amount") else anyAmount(books.decimals(coin))) }
        staying + if (staying.isEmpty() || oneIn(4)) listOf(FriendPart(next("Friend"), anyAmount(books.decimals(coin)))) else emptyList()
    }
    val total = when {
        isUnshared -> null
        payer != null -> mine + BigDecimal.ONE
        else -> friends.fold(mine) { sum, friend -> sum + friend.amount }
    }
    val sharing = if (payer != null) Sharing.PaidBy(payer) else Sharing.PaidByMe(friends).takeUnless { isUnshared }
    note("${stored.sharedTotal} is $total, $mine of it for oneself, ${payer ?: friends}")
    val changed = stored.copy(amount = mine, sharedTotal = total, description = anyText(), parts = emptyList())
    val gone = debts.filter { debt -> payer == null && friends.none { it.person == debt["person"] } }
    fun partOf(debt: Books.Row) = if (payer != null) mine else friends.firstOrNull { it.person == debt["person"] }?.amount ?: BigDecimal.ZERO
    val isPaidBack = debts.any { debt -> books.paid(debt).let { it > partOf(debt) || it.signum() > 0 && debt in gone } }
    val changes = wallet?.let {
        // The parts of the friends are in the same wallet as the expense
        val before = row.number("amount") + debts.map { debt -> books.entries.firstOrNull { it["id"] == debt["transactionId"] }?.number("amount") ?: BigDecimal.ZERO }.sum()
        mapOf(it.text("id") to before - (total ?: mine))
    }.orEmpty()
    val refusal = if (isPaidBack) DomainError.SHARED_PART_PAID_BACK else books.refusesAmount(total ?: mine, coin, changes)
    val saved = expect(refusal, changes) { app.sharedExpense.save(stored, changed, sharing) } ?: return
    val after = books().mine("person_debts").filter { it["expenseId"] == stored.id }
    assertThat(after.map { it["person"] to it.number("amount").stripTrailingZeros() })
        .containsExactlyElementsIn(if (payer != null) listOf(payer to mine.stripTrailingZeros()) else friends.map { it.person to it.amount.stripTrailingZeros() })
    mayTakeBack(books) { app.sharedExpense.undo(saved) }
}

/** A friend has paid. What the user owes them is spent, and no wallet has a part in it. */
suspend fun Person.billOfAnother() {
    val books = books()
    val coin = books.coins.keys.toList().pick()!!
    val mine = anyAmount(books.decimals(coin))
    note("$mine $coin of a bill that somebody else has paid")
    val expense = booking(mine, wallet = "", isIncome = false, books.categoriesFor(TransactionType.EXPENSE).pick()!!, sharedTotal = mine + mine)
        .copy(fromWalletId = null, originalCurrency = coin)
    val saved = expect(books.refusesAmount(mine + mine, coin, emptyMap())) { app.sharedExpense.save(null, expense, Sharing.PaidBy(next("Payer"))) } ?: return
    val debt = books().mine("person_debts").single { it["expenseId"] == expense.id }
    assertThat(listOf(debt["direction"], debt["currency"], debt["transactionId"])).containsExactly("BORROWED", coin, null).inOrder()
    mayTakeBack(books) { app.sharedExpense.undo(saved) }
}

private fun Collection<BigDecimal>.sum(): BigDecimal = fold(BigDecimal.ZERO, BigDecimal::add)

// Savings circles

private fun Books.halfOf(member: Books.Row, circle: Books.Row): BigDecimal =
    circle.number("contribution").let { if (member.isSet("isHalf")) it.multiply(BigDecimal("0.5")) else it }

private fun Books.sharesOf(circle: Books.Row) = mine("circle_members").filter { it["circleId"] == circle["id"] }
private fun Books.paymentsOf(circle: Books.Row) = mine("circle_payments").filter { it["circleId"] == circle["id"] }

/** What this share has still to pay in for a round, or to get of its pot. */
private fun Books.missing(circle: Books.Row, member: Books.Row, round: Int?): BigDecimal {
    val done = paymentsOf(circle).filter { it["memberId"] == member["id"] && if (round == null) it["direction"] == "GOT_POT" else it["direction"] == "PAID_IN" && it["round"] == "$round" }
    val whole = halfOf(member, circle) * BigDecimal(if (round == null) circle.time("rounds") else 1)
    return (whole - done.map { it.number("amount") }.sum()).max(BigDecimal.ZERO)
}

/** What the user has in it: paid in and not got back. */
private fun Books.inCircle(circle: Books.Row): BigDecimal {
    val own = sharesOf(circle).filter { it.isSet("isMe") }.map { it["id"] }
    return paymentsOf(circle).filter { it["memberId"] in own }.map { if (it["direction"] == "PAID_IN") it.number("amount") else it.number("amount").negate() }.sum()
}

suspend fun Person.newCircle() {
    val books = books()
    val wallet = books.everyday().pick().takeUnless { oneIn(4) }
    val coin = wallet?.text("currency") ?: books.coins.keys.toList().pick()!!
    val rounds = random.nextInt(2, 9)
    val circle = SavingsCircle(
        newId(), next("Circle"), coin, anyAmount(books.decimals(coin)), RecurrenceFrequency.entries.pick()!!, today + random.nextInt(-100, 30), rounds,
        isOrganiser = oneIn(2), walletId = wallet?.text("id"), note = anyText(), createdAt = clock.now, updatedAt = clock.now
    )
    val members = (1..rounds).flatMap { place ->
        val isHalf = oneIn(6)
        List(if (isHalf) 2 else 1) { half ->
            CircleMember(
                newId(), circle.id, next("Member"), isMe = place == 1 && half == 0 || oneIn(6), place = place.takeUnless { oneIn(6) }, isHalf = isHalf, createdAt = clock.now
            )
        }
    }
    // The form saves only what has no problem
    if (CircleBook(circle, members).problem(books.decimals(coin)) != null) return note("${circle.name} can't be saved")
    val upToDate = oneIn(2)
    note("${circle.name}, ${circle.contribution} $coin, $rounds rounds ${circle.frequency}, up to date: $upToDate")
    expect { app.circleUseCase.create(circle, members, upToDate, today) } ?: return
    if (circle.isOrganiser && upToDate) {
        val now = books()
        val row = now.living("savings_circles").single { it["id"] == circle.id }
        val over = (1..rounds).count { circle.dayOf(it) < today }
        for (member in now.sharesOf(row)) assertThat((1..rounds).count { now.missing(row, member, it).signum() == 0 }).isEqualTo(over)
    }
}

private suspend fun Person.anyCircle(): Books.Row? = pickOrMake({ books().living("savings_circles") }) { newCircle() }

suspend fun Person.payCircle() {
    val row = anyCircle() ?: return
    val books = books()
    val id = row.text("id")
    val coin = row.text("currency")
    val shares = books.sharesOf(row)
    val wallet = books.everyday().filter { it["currency"] == coin }.pick()?.takeUnless { oneIn(4) }
    if (row["closedDay"] != null) return payAfterStop(row, wallet)

    val isPot = oneIn(4)
    val chosen = if (isPot) {
        shares.filter { it["place"] != null }.groupBy { it["place"] }.values.toList().pick() ?: return
    } else {
        shares.shuffled(random).take(random.nextInt(1, shares.size + 1))
    }
    val round = if (isPot) chosen.first().text("place").toInt() else random.nextInt(1, row.text("rounds").toInt() + 1)
    val open = chosen.associateWith { books.missing(row, it, if (isPot) null else round) }.filterValues { it.signum() > 0 }
    val all = open.values.sum()
    val keptBack = isPot && oneIn(3)
    val amount = if (oneIn(3) && all.signum() > 0) partOf(all, books.decimals(coin)) else null
    note("${row["name"]}, ${amount ?: "all"} of $all $coin for ${open.size} shares ${if (isPot) "from the pot" else "into round $round"}, ${wallet?.get("name")}")

    // In the order of the list, each share takes what it misses
    var left = amount ?: all
    val given = books.inOrder(shares).filter { it in open.keys }.associateWith { open.getValue(it).min(left).also { part -> left -= part } }
    fun own(parts: Map<Books.Row, BigDecimal>) = parts.filterKeys { it.isSet("isMe") }.values.sum()
    val back = if (keptBack) chosen.associateWith { books.missing(row, it, round) } else emptyMap()
    val change = if (isPot) own(given) - own(back) else own(given).negate()
    val changes = wallet?.let { mapOf(it.text("id") to change) }.orEmpty()
    val refusal = when {
        open.isEmpty() && !keptBack -> null
        amount != null && amount > all -> DomainError.PAYMENT_TOO_LARGE
        wallet == null -> null
        else -> books.refusesAmount(own(given), coin, mapOf(wallet.text("id") to own(given))) ?: books.refusesAmount(own(back), coin, changes)
    }
    val how = HowPaid(today - random.nextInt(0, 20), wallet?.text("id"), CirclePaymentMethod.entries.pick()?.takeIf { oneIn(2) })
    val ids = chosen.mapTo(LinkedHashSet()) { it.text("id") }
    val paid = expect(refusal, changes) {
        if (isPot) app.circleUseCase.getPot(id, ids, how, amount, keptBack) else app.circleUseCase.payIn(id, round, ids, how, amount)
    } ?: return
    val now = books()
    assertWithMessage("What the user has in the circle").that(now.inCircle(row)).isEquivalentAccordingToCompareTo(books.inCircle(row) - if (isPot) own(given) - own(back) else own(given).negate())
    if (paid.isEmpty()) return
    if (mayTakeBack(books) { app.circleUseCase.undo(id, paid.mapTo(HashSet()) { it.id }).map { it!! } }) return
    if (oneIn(3)) {
        // Taken back from the page of the circle, and that is undone
        val withIt = now.paymentsOf(row).filter { it["id"] in paid.map { payment -> payment.id } }
        val removed = expect(changes = now.without(withIt.map { it["transactionId"] })) { app.circleUseCase.undo(id, paid.mapTo(HashSet()) { it.id }) }!!
        mayTakeBack(now) { app.circleUseCase.putBack(removed) }
    } else if (oneIn(3)) {
        expect { app.circleUseCase.correct(id, paid.mapTo(HashSet()) { it.id }, today, CirclePaymentMethod.CASH) }
    }
}

/** The members as the app has them: by their place, those without one last, then as they came. */
private fun Books.inOrder(shares: List<Books.Row>) =
    shares.sortedWith(compareBy({ it["place"] == null }, { it["place"]?.toInt() ?: 0 }, { it.time("createdAt") }, { it["id"] }))

/** The group has stopped, and some of what is open is paid all the same. */
private suspend fun Person.payAfterStop(circle: Books.Row, wallet: Books.Row?) {
    val books = books()
    val coin = circle.text("currency")
    // Nothing is open any more once the user has said that nothing will come
    val open = if (circle["settledDay"] != null) BigDecimal.ZERO else books.inCircle(circle)
    if (books.sharesOf(circle).none { it.isSet("isMe") }) return note("${circle["name"]} has stopped")
    val amount = partOf(open.abs(), books.decimals(coin))
    note("${circle["name"]} has stopped with $open $coin, $amount of it, ${wallet?.get("name")}")
    val changes = wallet?.let { mapOf(it.text("id") to if (open.signum() > 0) amount else amount.negate()) }.orEmpty()
    val refusal = if (amount > open.abs()) DomainError.PAYMENT_TOO_LARGE else wallet?.let { books.refusesAmount(amount, coin, changes) }
    val paid = expect(refusal, changes) { app.circleUseCase.payOpen(circle.text("id"), amount, HowPaid(today, wallet?.text("id"))) } ?: return
    assertThat(books().inCircle(circle).abs()).isEquivalentAccordingToCompareTo(open.abs() - amount)
    mayTakeBack(books) { app.circleUseCase.undo(circle.text("id"), paid.mapTo(HashSet()) { it.id }).map { it!! } }
}

/** Its name and days, another turn for somebody, or the group stops, goes on, or nothing more will come. */
suspend fun Person.changeCircle() {
    val row = anyCircle() ?: return
    val books = books()
    val id = row.text("id")
    val book = app.circles.getById(id)!!.book()
    val isClosed = row["closedDay"] != null
    when (random.nextInt(4)) {
        0 -> {
            val name = next("Circle")
            note("${row["name"]} is $name")
            expect { app.circleUseCase.edit(book.circle.copy(name = name, note = anyText()), book.members) }
            val ids = books.paymentsOf(row).map { it["transactionId"] }
            assertThat(books().entries.filter { it["id"] in ids }.map { it["description"] }.toSet() - name).isEmpty()
        }
        1 -> {
            val member = book.members.pick() ?: return
            val target = book.swapTargets(member, today).pick() ?: return note("nobody can change turns")
            note("${member.name} moves from ${member.place} to ${target.place}")
            val before = expect { app.circleUseCase.move(id, member.id, target, today) }!!
            mayTakeBack(books) { app.circleUseCase.undoMove(before) }
        }
        2 -> {
            note(if (isClosed) "${row["name"]} goes on" else "${row["name"]} stops")
            expect { if (isClosed) app.circleUseCase.goOn(id) else app.circleUseCase.stop(id, today) }
            if (isClosed && row["settledDay"] == null) mayTakeBack(books) { app.circleUseCase.stop(id, row.time("closedDay")) }
            if (!isClosed) mayTakeBack(books) { app.circleUseCase.goOn(id) }
        }
        else -> {
            if (!isClosed) return note("${row["name"]} goes on anyway")
            val isSettled = row["settledDay"] != null
            note("${row["name"]}: nothing more will come, ${!isSettled}")
            expect { if (isSettled) app.circleUseCase.unsettle(id) else app.circleUseCase.settle(id, today) }
            if (!isSettled) mayTakeBack(books) { app.circleUseCase.unsettle(id) }
        }
    }
}

suspend fun Person.deleteCircle() {
    val row = anyCircle() ?: return
    val books = books()
    val ids = books.paymentsOf(row).map { it["transactionId"] }
    note("${row["name"]} with ${ids.size} payments")
    val deleted = expect(changes = books.without(ids)) { app.circleUseCase.delete(row.text("id")) } ?: return
    assertThat(app.circles.getById(row.text("id"))).isNull()
    mayTakeBack(books) { app.circleUseCase.restore(deleted) }
}

// Loans

private fun Books.paidForLoan(loan: Books.Row) = mine("loan_payments").filter { it["loanId"] == loan["id"] }

private fun Books.owed(loan: Books.Row): BigDecimal =
    loan.number("owedAtStart") - paidForLoan(loan).map { it.number("principal") + it.number("extra") }.sum()

private fun Person.anyTerms(owed: BigDecimal, decimals: Int): LoanTerms? {
    val answer = LoanPlanner.terms(
        owed, LoanKind.entries.pick()!!, BigDecimal(random.nextInt(0, 400)).movePointLeft(1),
        payment = null, payments = random.nextInt(1, 40), decimals = decimals
    )
    return (answer as? LoanAnswer.Terms)?.terms
}

suspend fun Person.newLoan() {
    val books = books()
    val wallet = books.everyday().filter { it["kind"] == "NORMAL" }.pick()?.takeUnless { oneIn(4) }
    val coin = wallet?.text("currency") ?: books.coins.keys.toList().pick()!!
    val amount = BigDecimal.valueOf(random.nextLong(100, 1_000_000), books.decimals(coin))
    val terms = anyTerms(amount, books.decimals(coin)) ?: return note("no plan for $amount $coin")
    val isReceived = wallet != null && oneIn(2)
    val details = LoanDetails(
        next("Loan"), anyText(), anyText(), coin, amount, borrowed = amount.takeIf { oneIn(2) }, terms, nextDueDay = today + random.nextInt(-40, 40), walletId = wallet?.text("id")
    )
    note("${details.name}, $amount $coin, ${terms.kind} at ${terms.ratePerYear}, ${terms.payment} times ${terms.paymentsLeft}" + if (isReceived) " into ${wallet!!["name"]}" else "")
    val changes = if (isReceived) mapOf(wallet!!.text("id") to amount) else emptyMap()
    val change = expect(if (isReceived) books.refusesAmount(amount, coin, changes) else null, changes) { app.loanUseCase.create(details, clock.now, isReceived) } ?: return
    val saved = books().living("loans").single { it["id"] == change.loanId }
    assertWithMessage("A loan with a wallet asks for its payments").that(saved["recurringId"] != null).isEqualTo(wallet != null)
    mayTakeBack(books) { app.loanUseCase.undo(change, clock.now) }
}

private suspend fun Person.anyLoan(): Books.Row? = pickOrMake({ books().living("loans") }) { newLoan() }

suspend fun Person.payLoan() {
    val row = anyLoan() ?: return
    val books = books()
    val id = row.text("id")
    val coin = row.text("currency")
    val decimals = books.decimals(coin)
    val owed = books.owed(row)
    val wallet = books.everyday().filter { it["currency"] == coin }.pick()?.takeUnless { oneIn(4) }
    val kind = random.nextInt(4)
    if (kind == 3) {
        val left = if (oneIn(5)) BigDecimal.ZERO else partOf(owed.abs(), decimals)
        note("$left instead of $owed $coin is left of ${row["name"]}")
        val change = expect { app.loanUseCase.correct(id, left, today, clock.now) } ?: return
        assertThat(books().owed(row)).isEquivalentAccordingToCompareTo(left)
        mayTakeBack(books) { app.loanUseCase.undo(change, clock.now) }
        return
    }
    val isExtra = kind == 2
    val principal = partOf(owed.max(BigDecimal.ZERO), decimals)
    val interest = if (isExtra || oneIn(3)) BigDecimal.ZERO else anyAmount(decimals)
    note("$principal${if (isExtra) " on top" else " and $interest"} of $owed $coin for ${row["name"]}, ${wallet?.get("name")}")
    val changes = wallet?.let { mapOf(it.text("id") to (principal + interest).negate()) }.orEmpty()
    val refusal = when {
        principal > owed -> DomainError.PAYMENT_TOO_LARGE
        wallet == null -> null
        else -> listOf(principal, interest).firstNotNullOfOrNull { books.refusesAmount(it, coin, changes) }
    }
    val day = today - random.nextInt(0, 20)
    val change = expect(refusal, changes) {
        if (isExtra) {
            app.loanUseCase.payExtra(id, principal, day, wallet?.text("id"), clock.now)
        } else {
            app.loanUseCase.pay(id, PaymentSplit(principal, interest), day, wallet?.text("id"), clock.now)
        }
    } ?: return
    val now = books()
    assertWithMessage("Still owed").that(now.owed(row)).isEquivalentAccordingToCompareTo(owed - principal)
    for (booking in change.added) {
        val saved = app.transactions.getTransactionById(booking.id)!!
        expect(DomainError.TRANSACTION_BELONGS_TO_LOAN) { app.deleteTransaction(saved) }
        expect(DomainError.TRANSACTION_BELONGS_TO_LOAN) { app.updateTransaction(saved, saved.copy(description = "another")) }
    }
    if (mayTakeBack(books) { app.loanUseCase.undo(change, clock.now) } || !oneIn(3)) return
    // One of its payments is taken away again
    val payment = now.paidForLoan(row).pick()!!
    note(", and without ${payment["principal"]} of ${payment["day"]}")
    val removed = expect(changes = now.without(listOf(payment["transactionId"], payment["interestTransactionId"]))) {
        app.loanUseCase.removePayment(id, payment.text("id"), clock.now)
    }!!
    mayTakeBack(now) { app.loanUseCase.undo(removed, clock.now) }
}

suspend fun Person.changeLoan() {
    val row = anyLoan() ?: return
    val books = books()
    val coin = row.text("currency")
    val owed = books.owed(row)
    val terms = anyTerms(owed, books.decimals(coin)) ?: return note("nothing to change about ${row["name"]}")
    val wallet = books.everyday().filter { it["kind"] == "NORMAL" && it["currency"] == coin }.pick()?.takeUnless { oneIn(4) }
    val details = LoanDetails(
        next("Loan"), anyText(), anyText(), coin, owed, borrowed = null, terms, nextDueDay = today + random.nextInt(0, 40), walletId = wallet?.text("id")
    )
    note("${row["name"]} is ${details.name}, ${terms.kind} at ${terms.ratePerYear}, ${terms.payment} times ${terms.paymentsLeft}, ${wallet?.get("name")}")
    val change = expect { app.loanUseCase.edit(row.text("id"), details, clock.now) } ?: return
    assertThat(books().owed(row)).isEquivalentAccordingToCompareTo(owed)
    mayTakeBack(books) { app.loanUseCase.undo(change, clock.now) }
}

suspend fun Person.deleteLoan() {
    val row = anyLoan() ?: return
    val books = books()
    val payments = books.paidForLoan(row)
    val ids = payments.flatMap { listOf(it["transactionId"], it["interestTransactionId"]) } + row["receivedTransactionId"]
    note("${row["name"]} with ${payments.size} payments")
    val change = expect(changes = books.without(ids)) { app.loanUseCase.delete(row.text("id"), clock.now) } ?: return
    assertThat(books().mine("recurring_transactions").map { it["id"] }).doesNotContain(row["recurringId"] ?: "none")
    mayTakeBack(books) { app.loanUseCase.undo(change, clock.now) }
}

// Belongings

suspend fun Person.newBelonging() {
    val books = books()
    val coin = books.coins.keys.toList().pick()!!
    val belonging = Belonging(
        newId(), next("Belonging"), BelongingKind.entries.pick()!!, coin, anyText(), quantity = anyAmount(3).takeIf { oneIn(2) },
        unit = "g".takeIf { oneIn(2) }, createdAt = clock.now, updatedAt = clock.now
    )
    note("${belonging.name} in $coin")
    val change = expect { app.belongingUseCase.create(belonging, anyAmount(2), today, clock.now) } ?: return
    mayTakeBack(books) { app.belongingUseCase.undo(change, clock.now) }
}

/** Says what something is worth on a day, changes or deletes it. No wallet has a part in that. */
suspend fun Person.valueBelonging() {
    val row = pickOrMake({ books().living("belongings") }) { newBelonging() } ?: return
    val books = books()
    val stored = app.belongings.getById(row.text("id"))!!
    val id = stored.belonging.id
    val day = today - random.nextInt(0, 4)
    val value = if (oneIn(6)) BigDecimal.ZERO else anyAmount(2)
    note("${stored.belonging.name}, ")
    val change = expect {
        when (random.nextInt(6)) {
            0 -> app.belongingUseCase.delete(id, clock.now).also { note("deleted") }
            1 -> app.belongingUseCase.edit(stored.belonging.copy(name = next("Belonging")), clock.now).also { note("another name") }
            2 -> app.belongingUseCase.removeValue(id, stored.values.pick() ?: BelongingValue("none", id, 0, value), clock.now).also { note("without a value") }
            else -> app.belongingUseCase.setValue(id, value, day, clock.now).also { note("worth $value") }
        }
    } ?: return
    mayTakeBack(books) { app.belongingUseCase.undo(change, clock.now) }
}

// Subscriptions

/** A mark, another price or the end, as the page of the subscriptions offers them. */
suspend fun Person.changeSubscription() {
    val row = pickOrMake({ books().mine("recurring_transactions").filter { it["type"] == "EXPENSE" && it["instalmentTotal"] == null && it["categoryId"] != "loan_repaid" } }) { newRule() } ?: return
    if (row["type"] != "EXPENSE" || row["instalmentTotal"] != null) return
    val books = books()
    val isOne = row.isSet("isSubscription")
    note("${row["description"]}, ${if (isOne) "ended" else "a subscription"}")
    val change = expect { if (isOne) app.changeSubscription.end(row.text("id"), clock.now) else app.changeSubscription.mark(row.text("id"), clock.now) } ?: return
    if (isOne) assertWithMessage("Nothing comes any more").that(datesUntil(books().mine("recurring_transactions").single { it["id"] == row["id"] }, dayOf(clock.now).plusYears(2))).isEqualTo(0)
    mayTakeBack(books) { app.changeSubscription.undo(change) }
}
