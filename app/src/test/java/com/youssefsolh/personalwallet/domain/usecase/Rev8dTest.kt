package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.circles.HowPaid
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.loans.LoanAnswer
import com.youssefsolh.personalwallet.domain.loans.LoanDetails
import com.youssefsolh.personalwallet.domain.loans.LoanPlanner
import com.youssefsolh.personalwallet.domain.loans.PaymentSplit
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.sharing.FriendShares
import com.youssefsolh.personalwallet.domain.sharing.divideByShares
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.PaymentPlanner
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.math.BigDecimal
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
class Rev8dTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val app by lazy { AppWithoutScreens(folder.newFolder(), "many") }
    private val circle by lazy { SavingsCircleUseCase(app.circles, app.transactions, app.wallets, app.addTransaction, app.deleteTransaction, app.undoDelete, app.runner) }
    private val decimals = mapOf("USD" to 2, "JPY" to 0, "KWD" to 3)
    private val walletOf = HashMap<String, List<String>>()

    @Before
    fun start() = runBlocking {
        for ((code, places) in decimals) {
            app.addCurrency(Currency(code, code, code, decimals = places)).getOrThrow()
            app.createWallet("$code a", BigDecimal("1000000"), code)
            app.createWallet("$code b", BigDecimal("1000000"), code)
        }
        app.wallets.getAllWallets().first().groupBy { it.currency }.forEach { (code, wallets) -> walletOf[code] = wallets.map { it.id } }
    }

    @After
    fun close() = app.close()

    private suspend fun history() = app.transactions.search(TransactionFilter()).first()
    private suspend fun debts() = app.debts.getAll().first()
    private suspend fun picture() = debts().associate { it.debt.id to it.remaining.stripTrailingZeros().toPlainString() } to
        app.wallets.getAllWallets().first().associate { it.id to it.balance.stripTrailingZeros().toPlainString() }

    private suspend fun problem(): String? {
        if (app.checkBalances().getOrThrow().isNotEmpty()) return "balances"
        val live = debts()
        live.firstOrNull { it.remaining.signum() < 0 }?.let { return "overpaid ${it.debt.person} ${it.debt.amount} ${it.paid}" }
        val halves = app.rows("SELECT p.setOffId AS s, p.amount AS a, d.direction AS d, d.isDeleted AS x, d.currency AS c FROM debt_payments p JOIN person_debts d ON d.id = p.debtId WHERE p.setOffId IS NOT NULL").groupBy { it["s"] }
        for ((_, pair) in halves) {
            if (pair.size != 2) return "alone"
            if (BigDecimal(pair[0]["a"]).compareTo(BigDecimal(pair[1]["a"])) != 0 || pair[0]["d"] == pair[1]["d"] || pair[0]["c"] != pair[1]["c"]) return "unequal"
        }
        val counted = live.flatMap { it.payments }.mapNotNull { it.setOffId }.groupingBy { it }.eachCount()
        if (counted.values.any { it != 2 }) return "one side counts"
        return null
    }

    @Test
    fun `x sharing and setting off at random`() = runBlocking<Unit> {
        val random = Random(77)
        val log = mutableListOf<String>()
        val problems = linkedSetOf<String>()
        val counts = HashMap<String, Int>()
        repeat(1500) { step ->
            val code = decimals.keys.random(random)
            val places = decimals.getValue(code)
            val bill = history().filter { it.sharedTotal != null }.randomOrNull(random)
            val debt = debts().randomOrNull(random)
            val before = picture()
            val what = random.nextInt(12)
            var name = "$what"
            var result: Result<*>? = null
            var undone: Result<*>? = null
            when (what) {
                0, 1, 2 -> {
                    val existing = bill?.takeIf { random.nextInt(3) > 0 }
                    val total = BigDecimal(random.nextInt(500, 20_000)).movePointLeft(places)
                    val people = listOf("Anna", "Ben").shuffled(random).take(random.nextInt(1, 3))
                    val divided = divideByShares(total, places, 1, people.map { FriendShares(it, random.nextInt(1, 4)) })
                    val base = Transaction(
                        id = existing?.id ?: "bill $step", amount = divided.mine, type = TransactionType.EXPENSE, description = "B$step", categoryId = "expense_food",
                        fromWalletId = walletOf.getValue(code).random(random), toWalletId = null, timestamp = 1_000L + step, sharedTotal = total
                    )
                    val saved = if (random.nextBoolean()) {
                        app.sharedExpense.save(existing, base.copy(fromWalletId = null, originalCurrency = code), Sharing.PaidBy(people.first()))
                    } else app.sharedExpense.save(existing, base, Sharing.PaidByMe(divided.friends))
                    name = if (existing == null) "new" else "change"
                    result = saved
                    if (saved.isSuccess && random.nextInt(3) == 0) undone = app.sharedExpense.undo(saved.getOrThrow())
                }
                3 -> bill?.let {
                    name = "delete bill"
                    val deleted = app.sharedExpense.delete(it)
                    result = deleted
                    if (random.nextInt(3) == 0) undone = app.sharedExpense.undoDelete(deleted.getOrThrow()!!)
                }
                4 -> debt?.takeIf { it.debt.expenseId != null && !it.isSettled }?.let { name = "give up"; result = app.sharedExpense.giveUp(it.debt.id) }
                5 -> debt?.takeIf { !it.isSettled }?.let {
                    name = "pay"
                    val part = it.remaining.min(BigDecimal(random.nextInt(1, 9_000)).movePointLeft(decimals.getValue(it.debt.currency)))
                    val paid = app.personDebts.addPayment(it.debt.id, part, 1L, (walletOf.getValue(it.debt.currency) + null).random(random))
                    result = paid
                    if (random.nextInt(3) == 0) undone = app.personDebts.undoPayments(listOf(paid.getOrThrow()))
                }
                6, 7 -> debt?.let { d ->
                    name = "settle"
                    val same = debts().filter { it.debt.person == d.debt.person }
                    val plan = PaymentPlanner.settlement(same, d.debt.currency)
                    if (plan.parts.isNotEmpty()) {
                        val paid = app.personDebts.addPayments(plan.parts, 1L, (walletOf.getValue(d.debt.currency) + null).random(random))
                        result = paid
                        if (paid.isSuccess && random.nextInt(4) == 0) undone = app.personDebts.undoPayments(paid.getOrThrow())
                    }
                }
                8 -> debt?.payments?.randomOrNull(random)?.let {
                    name = "delete payment"
                    val gone = app.personDebts.deletePayment(debt.debt.id, it.id)
                    result = gone
                    if (random.nextBoolean()) undone = app.personDebts.restorePayment(gone.getOrThrow()!!)
                }
                9 -> debt?.takeIf { it.debt.expenseId == null && random.nextInt(3) == 0 }?.let { name = "delete debt"; result = app.personDebts.delete(it.debt.id) }
                10 -> {
                    name = "add debt"
                    result = app.personDebts.add(
                        PersonDebt("debt $step", listOf("Anna", "Ben").random(random), DebtDirection.entries.random(random), BigDecimal(random.nextInt(1, 9_000)).movePointLeft(places), code, date = 5L),
                        (walletOf.getValue(code) + null).random(random)
                    )
                }
                else -> {
                    val gone = app.recentlyDeleted.observe(System.currentTimeMillis()).first().entries.map { it.id }
                    val chosen = gone.shuffled(random).take(random.nextInt(1, 4)).toSet()
                    if (chosen.isNotEmpty()) {
                        if (random.nextInt(4) > 0) { name = "put back"; result = app.recentlyDeleted.putBack(chosen) }
                        else { name = "for good"; result = app.recentlyDeleted.deleteForGood(chosen) }
                    }
                }
            }
            log += "$step $name ${result?.isSuccess} ${undone?.isSuccess}"
            result?.let { counts.merge("$name ${it.isSuccess}", 1, Int::plus) }
            undone?.let { counts.merge("undo $name ${it.isSuccess}", 1, Int::plus) }
            val error = (result?.exceptionOrNull() as? DomainException)?.error
            if (result?.isFailure == true && error != DomainError.SHARED_PART_PAID_BACK) problems += "$name fails: ${result?.exceptionOrNull()} ${log.takeLast(4)}"
            if (undone?.isFailure == true) problems += "undo $name fails: ${undone?.exceptionOrNull()} ${log.takeLast(4)}"
            if (undone?.isSuccess == true && name != "new" && picture() != before) problems += "undo $name differs: ${log.takeLast(4)} $before ${picture()}"
            problem()?.let { problems += "$it: ${log.takeLast(8)}" }
        }
        problems += "COUNTS: $counts"
        if (problems.isNotEmpty()) throw AssertionError("expected none\n" + problems.groupBy { it.substringBefore(':') }.map { (k, v) -> "e: $k x${v.size} ${v.first().take(1800)}" }.joinToString("\n"))
    }

    private suspend fun atOnce(vararg works: suspend () -> Result<*>): List<Result<*>> = coroutineScope {
        List(6) { works.toList() }.flatten().map { work -> async(Dispatchers.IO) { work() } }.awaitAll()
    }

    @Test
    fun `x the same thing several times at once`() = runBlocking<Unit> {
        val (a, b) = walletOf.getValue("USD")
        fun bill(id: String, mine: String, from: String?) = Transaction(
            id = id, amount = BigDecimal(mine), type = TransactionType.EXPENSE, description = id, categoryId = "expense_food", fromWalletId = from, toWalletId = null,
            sharedTotal = BigDecimal("60.00"), originalCurrency = "USD"
        )
        app.sharedExpense.save(null, bill("mine", "20.00", a), Sharing.PaidByMe(listOf(FriendPart("Anna", BigDecimal("40.00"))))).getOrThrow()
        app.sharedExpense.save(null, bill("hers", "30.00", null), Sharing.PaidBy("Anna")).getOrThrow()
        val plan = PaymentPlanner.settlement(debts(), "USD")
        assertThat(atOnce({ app.personDebts.addPayments(plan.parts, 1L, b) }).count { it.isSuccess }).isEqualTo(1)
        assertThat(problem()).isNull()
        assertThat(debts().all { it.isSettled }).isTrue()
        val stored = app.transactions.getTransactionById("hers")!!
        val deleted = app.sharedExpense.delete(stored).getOrThrow()!!
        assertThat(debts().single().remaining.compareTo(BigDecimal("30"))).isEqualTo(0)
        val lent = debts().single().debt.id
        val results = atOnce({ app.sharedExpense.undoDelete(deleted) }, { app.personDebts.addPayment(lent, BigDecimal("30.00"), 1L, b) })
        println("UNDO OR PAY ${results.count { it.isSuccess }}")
        assertThat(problem()).isNull()

        val now = System.currentTimeMillis()
        val today = LocalDays.number(now)
        val terms = (LoanPlanner.terms(BigDecimal("1000"), LoanKind.EQUAL_PAYMENTS, BigDecimal("12"), null, 6, 2) as LoanAnswer.Terms).terms
        val loan = app.loanUseCase.create(LoanDetails("Car", currency = "USD", owed = BigDecimal("1000"), terms = terms, nextDueDay = today, walletId = a), now).getOrThrow()
        val split = PaymentSplit(BigDecimal("162.55"), BigDecimal("10.00"))
        val rule = loan.ruleAfter!!
        atOnce({ app.loanUseCase.payDue(loan.loanId, today, split, today, a, now) }, { app.answerBill.add(rule.id, 0, now) }).forEach { it.getOrThrow() }
        assertThat(app.loans.getById(loan.loanId)!!.payments).hasSize(1)
        assertThat(problem()).isNull()

        val group = SavingsCircle("c", "Family", "USD", BigDecimal("100"), RecurrenceFrequency.MONTHLY, startDay = today - 65, rounds = 5)
        circle.create(group, listOf(CircleMember("m", "c", "", isMe = true, place = 1), CircleMember("n", "c", "", isMe = true, place = 4)), upToDate = false, today = today).getOrThrow()
        circle.getPot("c", setOf("m"), HowPaid(today, b)).getOrThrow()
        circle.stop("c", today).getOrThrow()
        val open = atOnce({ circle.payOpen("c", BigDecimal("350"), HowPaid(today, b)) })
        assertThat(open.count { it.isSuccess }).isEqualTo(1)
        assertThat(app.circles.getById("c")!!.book().worth.compareTo(BigDecimal("-150"))).isEqualTo(0)
        assertThat(problem()).isNull()
        app.deleteWallet(b).getOrThrow()
        assertThat(problem()).isNull()
        circle.goOn("c").getOrThrow()
        circle.delete("c").getOrThrow()
        app.loanUseCase.delete(loan.loanId, now).getOrThrow()
        assertThat(problem()).isNull()
    }
}
