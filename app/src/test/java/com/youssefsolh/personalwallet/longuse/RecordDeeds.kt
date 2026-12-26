package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import java.math.BigDecimal

// Bills shared with friends, savings circles, loans and belongings, the way their records and transactions belong together

private val Person.today: Long get() = dayOf(clock.now).toEpochDay()

/** All of it or nothing, as for everything that belongs together. */
private suspend fun <T : Any> Person.together(work: suspend () -> T): Result<T> = runCatching { app.runner.runInTransaction { work() } }

private fun Person.booking(amount: BigDecimal, wallet: String, isIncome: Boolean, category: String, sharedTotal: BigDecimal? = null) = Transaction(
    id = newId(), amount = amount, type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE, description = anyText(),
    categoryId = category, fromWalletId = wallet.takeUnless { isIncome }, toWalletId = wallet.takeIf { isIncome }, timestamp = anyMoment(),
    createdAt = clock.now, updatedAt = clock.now, sharedTotal = sharedTotal
)

/** Takes back what these have done, as far as it is still there: with a wallet its entries are gone. */
private suspend fun Person.unbook(ids: Collection<String?>): List<DeletedTransaction> = ids.filterNotNull().distinct().mapNotNull { id ->
    app.transactions.getTransactionById(id)?.let { app.deleteTransaction(it, fromDebt = true).getOrThrow() }
}

private suspend fun Person.bookAgain(deleted: List<DeletedTransaction>) = deleted.forEach { app.undoDelete(it).getOrThrow() }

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
    val debts = parts.drop(1).map { part ->
        PersonDebt(
            newId(), next("Friend"), DebtDirection.LENT, part, coin, date = expense.timestamp, createdAt = clock.now, updatedAt = clock.now, expenseId = expense.id
        )
    }
    // One after the other, so each on the way has to be storable as well
    val refusal = parts.firstNotNullOfOrNull { books.refusesAmount(it, coin, mapOf(id to it.negate())) }
        ?: books.refusesAmount(parts.first(), coin, mapOf(id to total.negate()))
    expect(refusal, mapOf(id to total.negate())) {
        together {
            app.addTransaction(expense).getOrThrow()
            debts.forEach { app.personDebts.add(it, id).getOrThrow() }
        }
    } ?: return
    val spentBefore = books.reported("EXPENSE", Long.MIN_VALUE, Long.MAX_VALUE).size
    assertWithMessage("Only one's own part is spent").that(books().reported("EXPENSE", Long.MIN_VALUE, Long.MAX_VALUE)).hasSize(spentBefore + 1)
}

/** The expense goes with all its debts, unless somebody has paid something back already. */
suspend fun Person.deleteSharedBill() {
    suspend fun choices() = books().let { books ->
        val owing = books.mine("person_debts").groupBy { it["expenseId"] }
        val paid = books.mine("debt_payments").map { it["debtId"] }.toSet()
        books.entries.filter { entry -> owing[entry["id"]]?.none { it["id"] in paid } == true }
    }
    val row = pickOrMake(::choices) { shareBill() } ?: return
    val books = books()
    val expenseId = row.text("id")
    val debts = app.debts.getOfExpense(expenseId)
    note("${row["amount"]} with ${debts.size} debts")
    val ids = debts.map { it.debt.transactionId } + expenseId
    val deleted = expect(changes = books.without(ids)) {
        together {
            app.debts.markOfExpense(expenseId, isDeleted = true, time = clock.now)
            unbook(ids)
        }
    } ?: return
    val gone = debts.map { it.debt.id }
    assertThat(books().mine("person_debts").map { it["id"] }.intersect(gone.toSet())).isEmpty()
    assertThat(app.debts.getOfExpense(expenseId, deleted = true).map { it.debt.id }).containsExactlyElementsIn(gone)
    mayTakeBack(books) {
        together {
            bookAgain(deleted)
            app.debts.markOfExpense(expenseId, isDeleted = false, time = clock.now)
        }
    }
}

// Savings circles

suspend fun Person.newCircle() {
    val books = books()
    val wallet = books.everyday().pick().takeUnless { oneIn(4) }
    val coin = wallet?.text("currency") ?: books.coins.keys.toList().pick()!!
    val rounds = random.nextInt(2, 9)
    val circle = SavingsCircle(
        newId(), next("Circle"), coin, anyAmount(books.decimals(coin)), RecurrenceFrequency.entries.pick()!!, today + random.nextInt(-200, 30), rounds,
        isOrganiser = oneIn(2), walletId = wallet?.text("id"), note = anyText(), closedDay = today.takeIf { oneIn(6) },
        settledDay = today.takeIf { oneIn(6) }, createdAt = clock.now, updatedAt = clock.now
    )
    note("${circle.name}, ${circle.contribution} $coin, $rounds rounds")
    val members = (1..rounds).map { place ->
        CircleMember(newId(), circle.id, next("Member"), isMe = place == 1 || oneIn(5), place = place.takeUnless { oneIn(5) }, isHalf = oneIn(6), createdAt = clock.now)
    }
    expect { together { app.circles.insert(circle, members) } }
}

private suspend fun Person.anyCircle(): Books.Row? = pickOrMake({ books().living("savings_circles") }) { newCircle() }

suspend fun Person.payCircle() {
    val row = anyCircle() ?: return
    val books = books()
    val circle = app.circles.getById(row.text("id"))!!
    val member = circle.members.pick()!!
    val coin = circle.circle.currency
    val isPot = oneIn(4)
    val amount = if (oneIn(3)) anyAmount(books.decimals(coin)) else circle.circle.contribution
    val wallet = books.everyday().filter { it["currency"] == coin }.pick().takeIf { member.isMe && !oneIn(4) }
    note("$amount $coin ${if (isPot) "to" else "from"} ${member.name}, ${wallet?.get("name")}")
    val booking = wallet?.let {
        booking(amount, it.text("id"), isIncome = isPot, if (isPot) SystemCategories.CIRCLE_POT else SystemCategories.CIRCLE_PAID_IN)
    }
    val changes = wallet?.let { mapOf(it.text("id") to if (isPot) amount else amount.negate()) }.orEmpty()
    val payment = CirclePayment(
        newId(), circle.circle.id, member.id, random.nextInt(1, circle.circle.rounds + 1),
        if (isPot) CirclePaymentDirection.GOT_POT else CirclePaymentDirection.PAID_IN, amount, today, booking?.id, createdAt = clock.now
    )
    expect(wallet?.let { books.refusesAmount(amount, coin, changes) }, changes) {
        together {
            booking?.let { app.addTransaction(it).getOrThrow() }
            app.circles.insertPayments(listOf(payment))
        }
    } ?: return
    val change = if (!member.isMe) BigDecimal.ZERO else if (isPot) amount.negate() else amount
    assertWithMessage("What the user has in the circle").that(app.circles.getById(circle.circle.id)!!.ownBalance)
        .isEquivalentAccordingToCompareTo(circle.ownBalance + change)
    mayTakeBack(books) {
        together {
            app.circles.deletePayment(payment)
            unbook(listOf(booking?.id))
        }
    }
}

suspend fun Person.deleteCircle() {
    val row = anyCircle() ?: return
    val books = books()
    val stored = app.circles.getById(row.text("id"))!!
    val ids = stored.payments.map { it.transactionId }
    note("${stored.circle.name} with ${ids.size} payments")
    val deleted = expect(changes = books.without(ids)) {
        together {
            app.circles.update(stored.circle.copy(isDeleted = true, updatedAt = clock.now))
            unbook(ids)
        }
    } ?: return
    assertThat(app.circles.getById(stored.circle.id)).isNull()
    mayTakeBack(books) {
        together {
            bookAgain(deleted)
            app.circles.update(stored.circle)
        }
    }
}

// Loans

suspend fun Person.newLoan() {
    val books = books()
    val wallet = books.everyday().pick()
    val coin = wallet?.text("currency") ?: books.coins.keys.toList().pick()!!
    val amount = anyAmount(books.decimals(coin))
    val received = wallet?.takeIf { oneIn(2) }?.let { booking(amount, it.text("id"), isIncome = true, SystemCategories.LOAN_RECEIVED) }
    val loan = Loan(
        newId(), next("Loan"), anyText(), coin, anyText(), borrowed = amount.takeIf { oneIn(2) }, owedAtStart = amount, startedOn = today, firstDueDay = today + 30,
        kind = LoanKind.entries.pick()!!, ratePerYear = BigDecimal(random.nextInt(0, 60)), isRateEstimated = oneIn(3), payment = anyAmount(books.decimals(coin)),
        numberOfPayments = random.nextInt(1, 400).takeUnless { oneIn(4) }, walletId = wallet?.get("id"),
        recurringId = books.mine("recurring_transactions").pick()?.get("id")?.takeIf { oneIn(3) },
        receivedTransactionId = received?.id, createdAt = clock.now, updatedAt = clock.now
    )
    note("${loan.name}, $amount $coin" + if (received != null) " into ${wallet["name"]}" else "")
    val changes = if (received == null) emptyMap() else mapOf(wallet.text("id") to amount)
    expect(received?.let { books.refusesAmount(amount, coin, changes) }, changes) {
        together {
            received?.let { app.addTransaction(it).getOrThrow() }
            app.loans.insert(loan)
        }
    }
}

private suspend fun Person.anyLoan(): Books.Row? = pickOrMake({ books().living("loans") }) { newLoan() }

suspend fun Person.payLoan() {
    val row = anyLoan() ?: return
    val books = books()
    val stored = app.loans.getById(row.text("id"))!!
    val coin = stored.loan.currency
    val wallet = books.everyday().filter { it["currency"] == coin }.pick()
    val isCorrection = wallet == null || oneIn(5)
    val (principal, interest) = anyAmount(books.decimals(coin)) to anyAmount(books.decimals(coin))
    note(if (isCorrection) "$principal $coin more is owed" else "$principal and $interest $coin from ${wallet["name"]}")
    val bookings = if (isCorrection) emptyList() else listOf(
        booking(principal, wallet.text("id"), isIncome = false, SystemCategories.LOAN_REPAID),
        booking(interest, wallet.text("id"), isIncome = false, DefaultCategories.LOANS)
    )
    val payment = LoanPayment(
        newId(), stored.loan.id, today, dueDay = today.takeIf { !isCorrection && oneIn(2) }, principal = if (isCorrection) principal.negate() else principal,
        interest = if (isCorrection) BigDecimal.ZERO else interest, transactionId = bookings.firstOrNull()?.id, interestTransactionId = bookings.lastOrNull()?.id,
        isCorrection = isCorrection, createdAt = clock.now
    )
    val changes = if (isCorrection) emptyMap() else mapOf(wallet.text("id") to (principal + interest).negate())
    val refusal = if (isCorrection) null else listOf(principal, interest).firstNotNullOfOrNull { books.refusesAmount(it, coin, changes) }
    expect(refusal, changes) {
        together {
            bookings.forEach { app.addTransaction(it).getOrThrow() }
            app.loans.insertPayment(payment)
        }
    } ?: return
    assertWithMessage("Still owed").that(app.loans.getById(stored.loan.id)!!.owed).isEquivalentAccordingToCompareTo(stored.owed - payment.principal)
    for (booking in bookings) {
        assertThat(app.loans.findByTransaction(booking.id)!!.loan.id).isEqualTo(stored.loan.id)
        val saved = app.transactions.getTransactionById(booking.id)!!
        expect(DomainError.TRANSACTION_BELONGS_TO_LOAN) { app.deleteTransaction(saved) }
        expect(DomainError.TRANSACTION_BELONGS_TO_LOAN) { app.updateTransaction(saved, saved.copy(description = "another")) }
    }
    mayTakeBack(books) {
        together {
            app.loans.deletePayment(payment)
            unbook(bookings.map { it.id })
        }
    }
}

suspend fun Person.deleteLoan() {
    val row = anyLoan() ?: return
    val books = books()
    val stored = app.loans.getById(row.text("id"))!!
    val ids = stored.payments.flatMap { listOf(it.transactionId, it.interestTransactionId) } + stored.loan.receivedTransactionId
    note("${stored.loan.name} with ${stored.payments.size} payments")
    val deleted = expect(changes = books.without(ids)) {
        together {
            val taken = unbook(ids)
            app.loans.update(stored.loan.copy(isDeleted = true, updatedAt = clock.now))
            taken
        }
    } ?: return
    mayTakeBack(books) {
        together {
            bookAgain(deleted)
            app.loans.update(stored.loan)
        }
    }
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
    expect { together { app.belongings.insert(belonging) } }
}

/** Says what something is worth on a day, or deletes it. No wallet has a part in that. */
suspend fun Person.valueBelonging() {
    val row = pickOrMake({ books().living("belongings") }) { newBelonging() } ?: return
    val books = books()
    val stored = app.belongings.getById(row.text("id"))!!
    if (oneIn(4)) {
        note("without ${stored.belonging.name}")
        expect { together { app.belongings.update(stored.belonging.copy(isDeleted = true, updatedAt = clock.now)) } }
        mayTakeBack(books) { together { app.belongings.update(stored.belonging) } }
        return
    }
    val day = today - random.nextInt(0, 4)
    val value = BelongingValue(newId(), stored.belonging.id, day, if (oneIn(6)) BigDecimal.ZERO else anyAmount(2), createdAt = clock.now)
    note("${stored.belonging.name} is worth ${value.value}")
    expect { together { app.belongings.putValue(value) } }
    val now = app.belongings.getById(stored.belonging.id)!!
    assertThat(now.values).containsExactlyElementsIn(stored.values.filterNot { it.day == day } + value)
    mayTakeBack(books) {
        together {
            app.belongings.deleteValue(value)
            stored.values.firstOrNull { it.day == day }?.let { app.belongings.putValue(it) }
            Unit
        }
    }
}
