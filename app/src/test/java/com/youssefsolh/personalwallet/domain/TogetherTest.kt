package com.youssefsolh.personalwallet.domain

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.circles.*
import com.youssefsolh.personalwallet.domain.loans.*
import com.youssefsolh.personalwallet.domain.model.*
import com.youssefsolh.personalwallet.domain.sharing.*
import com.youssefsolh.personalwallet.domain.usecase.*
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TogetherTest {
    @get:Rule val folder = TemporaryFolder()
    private val app by lazy { AppWithoutScreens(folder.newFolder(), "together") }
    private val circle by lazy {
        SavingsCircleUseCase(app.circles, app.transactions, app.wallets, app.addTransaction, app.deleteTransaction, app.undoDelete, app.runner)
    }
    private val now = System.currentTimeMillis()
    private val today = LocalDays.number(now)
    private lateinit var cash: String
    private lateinit var bank: String
    private fun String.d() = BigDecimal(this)

    @Before fun start() = runBlocking {
        app.addCurrency(Currency("USD", "US Dollar", "$")).getOrThrow()
        cash = wallet("Cash"); bank = wallet("Bank")
    }
    @After fun close() = app.close()

    private suspend fun wallet(name: String): String {
        app.createWallet(name, "100000.00".d(), "USD")
        return app.wallets.getAllWallets().first().first { it.name == name }.id
    }

    private fun details(walletId: String?, nextDue: Long, owed: String = "1000", payments: Int = 6) = LoanDetails(
        name = "Car", currency = "USD", owed = owed.d(), nextDueDay = nextDue, walletId = walletId,
        terms = (LoanPlanner.terms(owed.d(), LoanKind.EQUAL_PAYMENTS, "12".d(), null, payments, 2) as LoanAnswer.Terms).terms
    )
    private suspend fun standing(id: String) = app.observeLoans().first().first { it.id == id }.standing
    private fun iso(day: Long) = LocalDate.ofEpochDay(day).toString()
    private fun dayIn(months: Int) = LocalDate.ofEpochDay(today).withDayOfMonth(15).plusMonths(months.toLong()).toEpochDay()

    @Test fun `a loan goes on after its wallet was deleted`() = runBlocking<Unit> {
        val id = app.loanUseCase.create(details(bank, dayIn(-1)), now).getOrThrow().loanId
        val dates = mutableListOf(iso(standing(id).next!!.day))
        app.deleteWallet(bank).getOrThrow()
        repeat(2) {
            app.loanUseCase.pay(id, PaymentSplit("162.55".d(), "10".d()), today, null, now).getOrThrow()
            dates += iso(standing(id).next!!.day)
        }
        assertThat(dates).containsExactly(iso(dayIn(-1)), iso(dayIn(0)), iso(dayIn(1))).inOrder()
    }

    @Test fun `a loan keeps its next day when it no longer has a wallet`() = runBlocking<Unit> {
        val id = app.loanUseCase.create(details(bank, dayIn(-2)), now).getOrThrow().loanId
        val rule = app.loans.getById(id)!!.loan.recurringId!!
        app.answerBill.skip(rule, 0, now).getOrThrow()
        app.answerBill.add(rule, 1, now).getOrThrow()
        val next = standing(id).next!!.day
        assertThat(iso(next)).isEqualTo(iso(dayIn(0)))
        app.loanUseCase.edit(id, details(null, next).copy(terms = standing(id).terms), now).getOrThrow()
        assertThat(iso(standing(id).next!!.day)).isEqualTo(iso(next))
    }

    @Test fun `undoing a bill that was a transfer brings back the fee`() = runBlocking<Unit> {
        val t = Transaction("t", "50".d(), TransactionType.TRANSFER, "", SystemCategories.TRANSFER, bank, cash, timestamp = now)
        app.addTransaction(t, fee = "2".d()).getOrThrow()
        val before = app.wallets.getWalletById(bank)!!.balance
        val stored = app.transactions.getTransactionById("t")!!
        val saved = app.sharedExpense.save(
            stored, stored.copy(type = TransactionType.EXPENSE, toWalletId = null, categoryId = "expense_food", amount = "25".d(), sharedTotal = "50".d(), destinationAmount = null),
            Sharing.PaidByMe(listOf(FriendPart("Anna", "25".d())))
        ).getOrThrow()
        app.sharedExpense.undo(saved).getOrThrow()
        assertThat(app.checkBalances().getOrThrow()).isEmpty()
        assertThat(app.wallets.getWalletById(bank)!!.balance).isEquivalentAccordingToCompareTo(before)
    }

    @Test fun `undoing brings back the photo of a debt`() = runBlocking<Unit> {
        val bill = Transaction("b", "20".d(), TransactionType.EXPENSE, "Dinner", "expense_food", cash, null, timestamp = now, sharedTotal = "60".d())
        app.sharedExpense.save(null, bill, Sharing.PaidByMe(listOf(FriendPart("Anna", "20".d()), FriendPart("Ben", "20".d())))).getOrThrow()
        val ben = app.debts.getAll().first().first { it.debt.person == "Ben" }.debt.id
        val columns = app.rows("PRAGMA table_info(attachments)")
        val values = columns.map { c ->
            when (c["name"]) {
                "recordId" -> ben
                "userId" -> app.owner.id()
                "id" -> "photo"
                else -> if (c["type"] == "TEXT") "x" else if (c["type"] == "BLOB") ByteArray(1) else 1
            }
        }
        app.sql("INSERT INTO attachments (${columns.joinToString { it["name"]!! }}) VALUES (${columns.joinToString { "?" }})", *values.toTypedArray())
        val saved = app.sharedExpense.save(app.transactions.getTransactionById("b"), app.transactions.getTransactionById("b")!!.copy(amount = "40".d()), Sharing.PaidByMe(listOf(FriendPart("Anna", "20".d())))).getOrThrow()
        app.sharedExpense.undo(saved).getOrThrow()
        assertThat(app.debts.getById(ben)).isNotNull()
        assertThat(app.rows("SELECT id FROM attachments WHERE recordId = '$ben'")).hasSize(1)
    }

    private suspend fun circleOf(rounds: Int, place: Int, start: Long): String {
        val c = SavingsCircle(UUID.randomUUID().toString(), "Family", "USD", "100".d(), RecurrenceFrequency.MONTHLY, start, rounds, walletId = cash)
        circle.create(c, listOf(CircleMember(UUID.randomUUID().toString(), c.id, "", isMe = true, place = place)), false, today).getOrThrow()
        return c.id
    }
    private suspend fun book(id: String) = app.circles.getById(id)!!.book()

    @Test fun `a group that goes on again asks only for what is owed`() = runBlocking<Unit> {
        val id = circleOf(10, 1, dayIn(-2))
        val me = book(id).mine.map { it.id }.toSet()
        circle.getPot(id, me, HowPaid(today, cash)).getOrThrow()
        for (r in 1..3) circle.payIn(id, r, me, HowPaid(today, cash)).getOrThrow()
        circle.stop(id, today).getOrThrow()
        circle.payOpen(id, "400".d(), HowPaid(today, cash)).getOrThrow()
        circle.goOn(id).getOrThrow()
        assertThat(book(id).worth).isEquivalentAccordingToCompareTo("-300".d())
        assertThat(book(id).planned(book(id).lastDay).fold(BigDecimal.ZERO) { s, p -> s + p.amount }).isEquivalentAccordingToCompareTo("300".d())
    }

    @Test fun `a group that got smaller is only over when nothing is owed`() = runBlocking<Unit> {
        val id = circleOf(4, 1, dayIn(-2))
        val me = book(id).mine.map { it.id }.toSet()
        circle.getPot(id, me, HowPaid(today, cash)).getOrThrow()
        circle.edit(book(id).circle.copy(rounds = 3), book(id).members).getOrThrow()
        for (r in 1..3) circle.payIn(id, r, me, HowPaid(today, cash)).getOrThrow()
        assertWithMessage("over with ${book(id).worth}").that(book(id).isOver && book(id).worth.signum() != 0).isFalse()
    }

    @Test fun `deleting a bill opens what was set off against it`() = runBlocking<Unit> {
        val mine = Transaction("b", "15".d(), TransactionType.EXPENSE, "Dinner", "expense_food", cash, null, timestamp = now, sharedTotal = "30".d())
        app.sharedExpense.save(null, mine, Sharing.PaidByMe(listOf(FriendPart("Ben", "15".d())))).getOrThrow()
        val his = mine.copy(id = "h", amount = "10".d(), sharedTotal = "20".d(), fromWalletId = null, originalCurrency = "USD")
        app.sharedExpense.save(null, his, Sharing.PaidBy("Ben")).getOrThrow()
        val before = everything()
        val plan = com.youssefsolh.personalwallet.domain.util.PaymentPlanner.settlement(app.debts.getAll().first(), "USD")
        app.personDebts.addPayments(plan.parts, now, cash).getOrThrow()
        assertThat(everything()).isEquivalentAccordingToCompareTo(before)
        app.sharedExpense.delete(app.transactions.getTransactionById("b")!!).getOrThrow()
        assertThat(app.debts.getAll().first().map { it.debt.direction to it.remaining.toPlainString() }).containsExactly(DebtDirection.BORROWED to "10")
        assertThat(everything()).isEquivalentAccordingToCompareTo(before)
    }

    @Test fun `a form of a loan that was open while a payment was answered`() = runBlocking<Unit> {
        val id = app.loanUseCase.create(details(bank, dayIn(-1)), now).getOrThrow().loanId
        val form = details(bank, standing(id).next!!.day).copy(name = "Red car", terms = standing(id).terms)
        app.answerBill.add(app.loans.getById(id)!!.loan.recurringId!!, 0, now).getOrThrow()
        app.loanUseCase.edit(id, form, now).getOrThrow()
        assertThat(iso(standing(id).next!!.day)).isEqualTo(iso(dayIn(0)))
        assertThat(standing(id).terms.paymentsLeft).isEqualTo(5)
    }

    // Everything at random

    /** Wallets, debts, circles and loans together, and what was spent: only income changes the sum of all. */
    private suspend fun everything(): BigDecimal {
        val worth = app.observeWorth().first().worth.total
        val spent = app.transactions.search(TransactionFilter()).first()
            .filter { it.type == TransactionType.EXPENSE && it.categoryId !in SystemCategories.notInReports }.fold(BigDecimal.ZERO) { s, t -> s + t.amount }
        return worth + spent
    }

    private suspend fun snapshot(): List<Any?> = listOf(
        app.transactions.search(TransactionFilter()).first().map { it.copy(updatedAt = 0) }.sortedBy { it.id },
        app.debts.getAll().first().map { it.copy(debt = it.debt.copy(updatedAt = 0)) }.sortedBy { it.debt.id },
        app.circles.observeAll().first().map { it.copy(circle = it.circle.copy(updatedAt = 0), payments = it.payments.sortedBy { p -> p.id }) }.sortedBy { it.circle.id },
        app.loans.observeAll().first().map { it.copy(loan = it.loan.copy(updatedAt = 0), payments = it.payments.sortedBy { p -> p.id }) }.sortedBy { it.loan.id },
        app.recurring.getAll().first().map { it.copy(updatedAt = 0) }.sortedBy { it.id },
        app.wallets.getAllWallets().first().map { it.id to it.balance.stripTrailingZeros().toPlainString() }.sortedBy { it.first }
    )

    @Test fun `whatever is done nothing is counted twice, and undoing brings back all of it`() = runBlocking<Unit> {
        for (seed in 7..20) {
            val random = Random(seed)
            fun amount(max: Int) = BigDecimal(random.nextInt(1, max)).movePointLeft(2)
            repeat(130) { step ->
                val before = snapshot()
                val sum = everything()
                var isNeutral = true
                var undo: (suspend () -> Unit)? = null
                val wallets = app.wallets.getAllWallets().first().map { it.id }
                val wallet = wallets.random(random)
                val what = random.nextInt(15)
                val loan = app.loans.observeAll().first().randomOrNull(random)
                val ring = app.circles.observeAll().first().randomOrNull(random)?.book()
                val bill = app.transactions.search(TransactionFilter()).first().filter { it.sharedTotal != null }.randomOrNull(random)
                val debt = app.debts.getAll().first().filter { !it.isSettled }.randomOrNull(random)
                val moment = now - random.nextLong(0, 200) * LocalDays.DAY_MILLIS
                when (what) {
                    0, 1 -> {
                        val total = amount(9_000) + "1".d()
                        val bills = divideByShares(total, 2, 1, listOf("Anna", "Ben", "Cem").shuffled(random).take(random.nextInt(1, 4)).map { FriendShares(it, random.nextInt(1, 3)) })
                        val id = bill?.id?.takeIf { random.nextBoolean() } ?: UUID.randomUUID().toString()
                        val existing = app.transactions.getTransactionById(id)
                        val own = random.nextInt(4) != 0
                        val e = (existing ?: Transaction(id, "1".d(), TransactionType.EXPENSE, "Bill $step", "expense_food", wallet, null, createdAt = now))
                            .copy(amount = bills.mine, sharedTotal = total, fromWalletId = wallet.takeIf { own }, originalCurrency = "USD", timestamp = moment)
                        app.sharedExpense.save(existing, e, if (own) Sharing.PaidByMe(bills.friends) else Sharing.PaidBy("Dora"))
                            .onSuccess { saved -> undo = { app.sharedExpense.undo(saved).getOrThrow() } }
                    }
                    2 -> bill?.let { val d = app.sharedExpense.delete(it).getOrThrow()!!; undo = { app.sharedExpense.undoDelete(d).getOrThrow() } }
                    3, 4 -> debt?.let {
                        val part = it.remaining.min(amount(3_000))
                        val p = app.personDebts.addPayment(it.debt.id, part, moment, wallet).getOrThrow()
                        undo = { app.personDebts.undoPayments(listOf(p)).getOrThrow() }
                    }
                    5 -> debt?.let { if (it.debt.expenseId != null) app.sharedExpense.giveUp(it.debt.id).getOrThrow() }
                    6 -> if (loan == null || random.nextInt(4) == 0) {
                        val c = app.loanUseCase.create(details(wallet.takeIf { random.nextInt(4) != 0 }, dayIn(-random.nextInt(0, 8)), "${random.nextInt(100, 3000)}", random.nextInt(1, 30)), now, isReceived = true).getOrThrow()
                        isNeutral = app.loans.getById(c.loanId)!!.loan.receivedTransactionId != null
                        undo = { app.loanUseCase.undo(c, now).getOrThrow() }
                    }
                    7, 8 -> loan?.let { item ->
                        val s = standing(item.loan.id)
                        s.next?.let { n ->
                            val c = app.loanUseCase.pay(item.loan.id, PaymentSplit(n.principal, n.interest), today, wallet, now).getOrThrow()
                            undo = { app.loanUseCase.undo(c, now).getOrThrow() }
                        }
                    }
                    9 -> loan?.takeIf { it.owed.signum() > 0 }?.let { item ->
                        val c = app.loanUseCase.payExtra(item.loan.id, item.owed.min(amount(20_000)), today, wallet, now).getOrThrow()
                        undo = { app.loanUseCase.undo(c, now).getOrThrow() }
                    }
                    10 -> loan?.payments?.randomOrNull(random)?.let { p ->
                        val c = app.loanUseCase.removePayment(p.loanId, p.id, now).getOrThrow()
                        undo = { app.loanUseCase.undo(c, now).getOrThrow() }
                    }
                    11 -> loan?.let { item ->
                        val rule = item.loan.recurringId?.let { app.recurring.getById(it) }
                        if (rule != null && !rule.hasEnded) {
                            var added: Transaction? = null
                            app.answerBill.add(rule.id, rule.nextIndex, now) { added = it }.getOrThrow()
                            added?.let { a -> undo = { assertThat(app.undoAddedBill(rule.id, rule.nextIndex, a, now, rule).getOrThrow()).isTrue() } }
                        }
                    }
                    12 -> if (ring == null || random.nextInt(4) == 0) {
                        circleOf(random.nextInt(2, 12), random.nextInt(1, 3), dayIn(-random.nextInt(0, 9)))
                    } else if (random.nextInt(3) == 0) {
                        val d = circle.delete(ring.circle.id).getOrThrow(); undo = { circle.restore(d).getOrThrow() }
                    }
                    13 -> ring?.let { b ->
                        val ids = b.mine.map { it.id }.toSet()
                        val paid = if (random.nextInt(3) == 0) circle.getPot(b.circle.id, ids, HowPaid(today, wallet), keptBack = random.nextBoolean()).getOrThrow()
                        else circle.payIn(b.circle.id, random.nextInt(1, b.circle.rounds + 1), ids, HowPaid(today, wallet)).getOrThrow()
                        if (paid.isNotEmpty()) undo = { circle.undo(b.circle.id, paid.map { it.id }.toSet()).getOrThrow() }
                    }
                    14 -> ring?.payments?.randomOrNull(random)?.let { p ->
                        val r = circle.undo(p.circleId, setOf(p.id)).getOrThrow()!!
                        undo = { circle.putBack(r).getOrThrow() }
                    }
                }
                val note = "seed $seed step $step deed $what"
                assertWithMessage(note).that(app.checkBalances().getOrThrow()).isEmpty()
                if (isNeutral) assertWithMessage(note).that(everything()).isEquivalentAccordingToCompareTo(sum)
                val back = undo
                if (back != null && random.nextInt(3) == 0) {
                    runCatching { back() }.onFailure { throw AssertionError("$note undo: $it", it) }
                    assertWithMessage("$note undone").that(snapshot()).isEqualTo(before)
                }
            }
        }
    }
}
