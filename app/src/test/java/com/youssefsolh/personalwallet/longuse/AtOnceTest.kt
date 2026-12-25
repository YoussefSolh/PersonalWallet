package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.GoalDetails
import com.youssefsolh.personalwallet.domain.usecase.PaidOff
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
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
import java.math.BigDecimal
import java.util.concurrent.atomic.AtomicInteger

/**
 * The same thing from several sides at the same moment: a button that is tapped twice, the
 * notification and the screen, the daily work while somebody has the app open. It happens once.
 */
@RunWith(RobolectricTestRunner::class)
class AtOnceTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { AppWithoutScreens(folder.newFolder(), "at_once") }
    private lateinit var cash: String
    private lateinit var bank: String
    private val now = System.currentTimeMillis()

    @Before
    fun start() = runBlocking {
        app.addCurrency(Currency("USD", "US Dollar", "$")).getOrThrow()
        app.createWallet("Cash", BigDecimal("1000.00"), "USD")
        app.createWallet("Bank", BigDecimal("1000.00"), "USD")
        cash = idOf("Cash")
        bank = idOf("Bank")
    }

    @After
    fun close() = app.close()

    private suspend fun idOf(wallet: String) = app.wallets.getAllWallets().first().single { it.name == wallet }.id
    private suspend fun balance(id: String) = app.wallets.getWalletById(id)!!.balance.stripTrailingZeros().toPlainString()

    private fun entry(id: String, amount: String = "10.00", to: String? = null, isDebt: Boolean = false) = Transaction(
        id = id, amount = BigDecimal(amount), type = if (to == null) TransactionType.EXPENSE else TransactionType.TRANSFER, description = id,
        categoryId = if (to == null) "expense_food" else SystemCategories.TRANSFER, fromWalletId = cash, toWalletId = to, isDebt = isDebt
    )

    private suspend fun stored(id: String) = app.transactions.getTransactionById(id)!!

    /** Everything in [works] several times, all at the same time. */
    private suspend fun atOnce(vararg works: suspend () -> Result<*>): List<Result<*>> = coroutineScope {
        List(TIMES) { works.toList() }.flatten().map { work -> async(Dispatchers.IO) { work() } }.awaitAll()
    }

    private suspend fun requireBalances(cash: String, bank: String = "1000") {
        assertThat(balance(this.cash)).isEqualTo(cash)
        assertThat(balance(this.bank)).isEqualTo(bank)
        Books.of(app).requireSound()
    }

    private fun rule(id: String, asksFirst: Boolean = false) = RecurringTransaction(
        id = id, amount = BigDecimal("5.00"), type = TransactionType.EXPENSE, description = id, categoryId = "expense_rent", fromWalletId = cash,
        toWalletId = null, frequency = RecurrenceFrequency.DAILY, startDate = now - 3 * DAY, asksFirst = asksFirst
    )

    @Test
    fun `what is deleted or undone at once is so once`() = runBlocking {
        app.addTransaction(entry("lunch")).getOrThrow()
        val lunch = stored("lunch")
        val deletions = atOnce({ app.deleteTransaction(lunch) }).map { it.getOrThrow() }
        assertThat(deletions.filterNotNull()).hasSize(1)
        requireBalances(cash = "1000")

        val deleted = (app.addTransaction(entry("tea")).getOrThrow().let { app.deleteTransaction(stored("tea")) }).getOrThrow()!!
        atOnce({ app.undoDelete(deleted) }).forEach { it.getOrThrow() }
        requireBalances(cash = "990")

        val before = stored("tea")
        app.updateTransaction(before, before.copy(amount = BigDecimal("30.00"))).getOrThrow()
        val saved = SavedEntry(stored("tea"), previous = before)
        assertThat(atOnce({ app.undoSaved(saved) }).count { it.isSuccess }).isEqualTo(1)
        requireBalances(cash = "990")
    }

    @Test
    fun `changing and deleting at once leaves the one or the other`() = runBlocking {
        app.addTransaction(entry("lunch")).getOrThrow()
        val lunch = stored("lunch")
        atOnce({ app.updateTransaction(lunch, lunch.copy(amount = BigDecimal("25.00"))) }, { app.deleteTransaction(lunch) })
        val isThere = app.transactions.getTransactionById("lunch") != null
        requireBalances(cash = if (isThere) "975" else "1000")
    }

    @Test
    fun `a debt is settled once and paid back once`() = runBlocking {
        app.addTransaction(entry("loan", "100.00", to = bank, isDebt = true)).getOrThrow()
        requireBalances(cash = "900", bank = "1100")
        val loan = stored("loan")
        assertThat(atOnce({ app.settleDebt(loan) }).count { it.isSuccess }).isEqualTo(1)
        requireBalances(cash = "1000")

        app.personDebts.add(PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal("40.00"), "USD", date = now), cash).getOrThrow()
        assertThat(atOnce({ app.personDebts.addPayment("d", BigDecimal("40.00"), now, cash) }).count { it.isSuccess }).isEqualTo(1)
        requireBalances(cash = "1000")
        atOnce({ app.personDebts.delete("d") })
        requireBalances(cash = "1000")
    }

    @Test
    fun `money leaves a savings goal once`() = runBlocking {
        val holiday = GoalDetails(GoalLabel("", "Holiday"), "USD", BigDecimal("500.00"), alreadySaved = BigDecimal("50.00"))
        val goal = app.goals.create(holiday).getOrThrow()
        val results = atOnce({ app.goals.takeOut(goal, cash, BigDecimal("50.00")) }, { app.goals.finish(goal, cash) })
        assertThat(results.any { it.isSuccess }).isTrue()
        assertThat(balance(goal)).isEqualTo("0")
        requireBalances(cash = "1050")
    }

    @Test
    fun `the daily work and an answered bill add each date once`() = runBlocking {
        app.saveRule.create(rule("rent"), now).getOrThrow()
        app.saveRule.create(rule("bill", asksFirst = true), now).getOrThrow()
        val first = app.recurring.getById("bill")!!.nextIndex
        atOnce({ app.addDue(now) }, { app.answerBill.add("bill", first, now) }, { app.answerBill.skip("bill", first, now) })

        val entries = app.transactions.getAllTransactions().first()
        assertThat(entries.filter { it.description == "rent" }).hasSize(4)
        val answered = entries.count { it.description == "bill" }
        assertThat(answered).isAtMost(1)
        assertThat(app.recurring.getById("bill")!!.nextIndex).isEqualTo(first + 1)
        requireBalances(cash = if (answered == 1) "975" else "980")
    }

    @Test
    fun `the rest of a purchase in instalments is paid once, and taken back once`() = runBlocking<Unit> {
        val bought = now - 40 * DAY
        val saved = app.instalments.buy(entry("phone", "100.00").copy(timestamp = bought), 6, decimals = 2, now = bought).getOrThrow()
        requireBalances(cash = "983.34")
        // Whichever comes first: the daily work adds what is due, and all that is left then is paid
        val paid = atOnce({ app.instalments.payOff(saved.rule.id, now) }, { app.addDue(now) }).mapNotNull { it.getOrThrow() as? PaidOff }.single()
        requireBalances(cash = "900")
        atOnce({ app.instalments.undoPayOff(paid, now) })
        assertThat(app.recurring.getById(saved.rule.id)!!.nextIndex).isEqualTo(paid.before.nextIndex)
        requireBalances(cash = (BigDecimal("1000") - BigDecimal("16.66") * BigDecimal(paid.before.nextIndex)).toPlainString())

        val again = app.instalments.buy(entry("chair", "60.00"), 2, decimals = 2, now = now).getOrThrow()
        assertThat(atOnce({ app.instalments.undoBuy(again) }).count { it.isSuccess }).isEqualTo(1)
        assertThat(app.recurring.getAll().first().map { it.id }).containsExactly(saved.rule.id)
    }

    @Test
    fun `the difference to the bank is booked once`() = runBlocking {
        val seen = app.compare.observe(cash, now).first()!!.amount
        val booked = atOnce({ app.compare.adjust(cash, BigDecimal("-12.50"), seen, now) }).map { it.getOrThrow() }
        assertThat(booked.filterNotNull()).hasSize(1)
        requireBalances(cash = "987.5")
    }

    @Test
    fun `a restore during the daily work, a new entry and a backup leaves everything whole`() = runBlocking {
        app.saveRule.create(rule("rent"), now).getOrThrow()
        app.addTransaction(entry("lunch")).getOrThrow()
        val backup = app.backups.createBackup().getOrThrow()
        repeat(5) { round ->
            val count = AtomicInteger()
            val results = atOnce(
                { app.backups.restoreBackup(backup) },
                { app.addDue(now) },
                { app.addTransaction(entry("extra $round ${count.incrementAndGet()}").copy(fromWalletId = idOf("Cash"))) },
                { app.backups.createBackup().onSuccess { made -> requireWhole(made.wallets.map { it.id }.toSet(), made.transactions) } }
            )
            // The wallet may be another one by the time the entry is saved
            val failures = results.mapNotNull { it.exceptionOrNull() }.filterNot { (it as? DomainException)?.error == DomainError.WALLET_NOT_FOUND }
            assertWithMessage("Failures").that(failures).isEmpty()
            Books.of(app).requireSound()
        }
    }

    /** Nobody sees a restore half way through. */
    private fun requireWhole(wallets: Set<String>, entries: List<Transaction>) =
        assertThat(entries.filterNot { it.fromWalletId in wallets }).isEmpty()

    private companion object {
        const val TIMES = 4
        const val DAY = 24L * 60 * 60 * 1000
    }
}
