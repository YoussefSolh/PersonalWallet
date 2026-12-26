package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.loans.LoanAnswer
import com.youssefsolh.personalwallet.domain.loans.LoanDetails
import com.youssefsolh.personalwallet.domain.loans.LoanPlanner
import com.youssefsolh.personalwallet.domain.loans.PaymentSplit
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecordOwner
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.worth.WorthKind
import com.youssefsolh.personalwallet.domain.worth.WorthOverview
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import com.youssefsolh.personalwallet.testutil.FixedTime
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Loans and everything the user has, with the real database. */
@RunWith(RobolectricTestRunner::class)
class LoansAndWorthTest {

    @get:Rule
    val time = FixedTime()

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var app: AppWithoutScreens

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()
    private fun String.amount() = BigDecimal(this)
    private val start = time.at("2026-01-10T09:00")

    @Before
    fun setUp() = runBlocking<Unit> {
        app = AppWithoutScreens(File(folder.root, "app").apply { mkdirs() })
        app.currencies.insertCurrency(Currency("USD", "Dollar", "$", isDefault = true))
        app.currencies.insertCurrency(Currency("EUR", "Euro", "€", exchangeRateToDefault = "0.5".amount()))
        wallet("bank", "3000")
    }

    @After
    fun tearDown() = app.close()

    private suspend fun wallet(id: String, balance: String, currency: String = "USD", kind: WalletKind = WalletKind.NORMAL, isInTotal: Boolean = true) =
        app.wallets.insertWallet(
            Wallet(
                id, id, balance.amount(), currency, createdAt = start, updatedAt = start, openingBalance = balance.amount(), kind = kind, isInTotal = isInTotal
            )
        )

    private suspend fun loan(isReceived: Boolean = false): String {
        val terms = (LoanPlanner.terms("1000".amount(), LoanKind.EQUAL_PAYMENTS, "12".amount(), null, 6, 2) as LoanAnswer.Terms).terms
        val details = LoanDetails("Car", currency = "USD", owed = "1000".amount(), terms = terms, nextDueDay = day("2026-01-31"), walletId = "bank")
        return app.loanUseCase.create(details, start, isReceived).getOrThrow().loanId
    }

    private suspend fun balance(id: String) = app.wallets.getWalletById(id)!!.balance
    private suspend fun worth(at: String): WorthOverview = app.observeWorth { time.at(at) }.first()
    private fun assertSame(actual: BigDecimal, expected: String) = assertThat(actual).isEquivalentAccordingToCompareTo(expected.amount())

    @Test
    fun `a date that was left out is not asked for again when the wallet has not come along`() = runBlocking<Unit> {
        val id = loan()
        val ruleId = checkNotNull(app.loans.getById(id)!!.loan.recurringId)
        app.answerBill.skip(ruleId, 0, time.at("2026-01-31T10:00")).getOrThrow()
        app.deleteWallet("bank").getOrThrow()
        AppWithoutScreens(File(folder.root, "other").apply { mkdirs() }, "other").use { other ->
            other.backups.restoreBackup(app.backups.createBackup().getOrThrow()).getOrThrow()
            suspend fun nextDue() = other.observeLoans().first().single().standing.nextDueDay
            val arrived = other.loans.observeAll().first().single().loan
            assertThat(arrived.walletId).isNull()
            assertThat(nextDue()).isEqualTo(day("2026-02-28"))

            val now = time.at("2026-02-02T10:00")
            val change = other.loanUseCase.payExtra(arrived.id, "100".amount(), day("2026-02-02"), null, now).getOrThrow()
            assertThat(other.recurring.getAll().first()).isEmpty()
            assertThat(nextDue()).isEqualTo(day("2026-02-28"))
            assertSame(other.loans.getById(arrived.id)!!.owed, "900")

            other.loanUseCase.undo(change, now).getOrThrow()
            assertThat(other.loans.getById(arrived.id)!!.payments).isEmpty()
            assertThat(nextDue()).isEqualTo(day("2026-02-28"))
        }
    }

    @Test
    fun `a payment changes the balance, the report has only its interest, and the balances are explained`() = runBlocking<Unit> {
        val id = loan(isReceived = true)
        assertSame(balance("bank"), "4000")
        val rule = app.recurring.getAll().first().single()
        app.answerBill.add(rule.id, 0, time.at("2026-01-31T10:00")).getOrThrow()

        assertSame(balance("bank"), "3827.45")
        assertSame(app.loans.getById(id)!!.owed, "837.45")
        val report = app.report(time.at("2026-01-01"), time.at("2026-02-01") - 1).getOrThrow()
        assertSame(report.totalExpense, "10")
        assertThat(report.categories.map { it.categoryId }).containsExactly(DefaultCategories.LOANS)
        assertThat(app.checkBalances().getOrThrow()).isEmpty()

        // The interest has an ordinary category and belongs to the loan all the same
        for (entry in app.transactions.getAllTransactions().first()) assertThat(app.deleteTransaction(entry).isFailure).isTrue()

        app.loanUseCase.delete(id, time.at("2026-02-02")).getOrThrow()
        assertSame(balance("bank"), "3000")
        assertThat(app.recurring.getAll().first()).isEmpty()
        assertThat(app.checkBalances().getOrThrow()).isEmpty()
    }

    @Test
    fun `the forecast has every payment that is left, and no more`() = runBlocking<Unit> {
        loan()
        val forecast = app.observeForecast { start }.first()
        // Six payments of about 172.55, the rest of a loan that is over in June
        assertThat((forecast.balance - forecast.months.last().balance).toDouble()).isWithin(0.5).of(1035.3)
        val rule = app.recurring.getAll().first().single()
        repeat(2) { app.answerBill.add(rule.id, it, time.at("2026-02-28T12:00")).getOrThrow() }
        val later = app.observeForecast { time.at("2026-03-01T09:00") }.first()
        assertThat((later.balance - later.months.last().balance).toDouble()).isWithin(0.5).of(690.2)
    }

    private suspend fun left(at: String) = app.observeLeft { time.at(at) }.first().left!!

    @Test
    fun `a budget for the interest counts it once in what is left until pay day`() = runBlocking<Unit> {
        app.payDaySettings.setPayDay(PayDay.DayOfMonth(1))
        loan()
        assertSame(left("2026-01-10T09:00").amount, "2827.45")
        suspend fun leftWithBudget(categoryId: String, amount: String): BigDecimal {
            app.budgets.setBudget(Budget("b", categoryId, amount.amount(), "USD", createdAt = start, updatedAt = start))
            return left("2026-01-10T09:00").amount
        }
        for (category in listOf(DefaultCategories.LOANS, Budget.ALL_SPENDING)) {
            // 10 of the 50 are the interest, which the payment has in it already
            assertSame(leftWithBudget(category, "50"), "2787.45")
            assertSame(leftWithBudget(category, "10"), "2827.45")
            // The interest is more than the budget has, and gives nothing back
            assertSame(leftWithBudget(category, "4"), "2827.45")
        }
        app.budgets.deleteBudget("b")
        // Paid: the interest is spent, and nothing is planned before pay day any more
        app.answerBill.add(app.recurring.getAll().first().single().id, 0, time.at("2026-01-11T10:00")).getOrThrow()
        assertSame(left("2026-01-12T09:00").amount, "2827.45")
        assertSame(leftWithBudget(DefaultCategories.LOANS, "50"), "2787.45")
    }

    /** 1200 at 12 percent, 100 of it every month: 112, 111 and so on until 101. */
    private suspend fun shrinkingLoan(walletId: String) {
        val terms = (LoanPlanner.terms("1200".amount(), LoanKind.EQUAL_PRINCIPAL, "12".amount(), null, 12, 2) as LoanAnswer.Terms).terms
        val details = LoanDetails("Home", currency = "USD", owed = "1200".amount(), terms = terms, nextDueDay = day("2026-01-31"), walletId = walletId)
        app.loanUseCase.create(details, start).getOrThrow()
    }

    @Test
    fun `payments that get smaller count with what each of them is`() = runBlocking<Unit> {
        app.wallets.deleteWallet("bank")
        wallet("small", "222.50")
        shrinkingLoan("small")
        val forecast = app.observeForecast { start }.first()
        assertThat(forecast.months.map { it.planned.toInt() }).containsExactly(112, 111, 110, 109, 108, 107, 106, 105, 104, 103, 102, 101, 0).inOrder()
        assertSame(forecast.balance - forecast.months.last().balance, "1278")

        val shortfall = app.observeShortfalls { time.at("2026-01-30T09:00") }.first().single()
        assertThat(LocalDate.ofEpochDay(shortfall.day).toString()).isEqualTo("2026-02-28")
        assertSame(shortfall.missing, "0.50")
        // What is stored about the payments is only the next one
        assertThat(app.recurring.getAll().first().single().plan).isNull()

        app.payDaySettings.setPayDay(PayDay.EveryWeeks(2, countedFrom = day("2026-03-05")))
        assertSame(left("2026-02-25T09:00").amount, "-0.50")
    }

    @Test
    fun `a list knows whose transaction it is`() = runBlocking<Unit> {
        val id = loan(isReceived = true)
        app.answerBill.add(app.recurring.getAll().first().single().id, 0, time.at("2026-01-31T10:00")).getOrThrow()
        app.addTransaction(
            Transaction("mine", "5".amount(), TransactionType.EXPENSE, "Fee", DefaultCategories.LOANS, "bank", null, timestamp = time.at("2026-02-01"))
        ).getOrThrow()
        app.circles.insert(
            SavingsCircle("c", "Family", "USD", "100".amount(), RecurrenceFrequency.MONTHLY, startDay = day("2026-01-15"), rounds = 4),
            listOf(CircleMember("me", "c", "", isMe = true))
        )
        app.addTransaction(
            Transaction("paid", "100".amount(), TransactionType.EXPENSE, "Family", SystemCategories.CIRCLE_PAID_IN, "bank", null, timestamp = time.at("2026-02-02"))
        ).getOrThrow()
        app.circles.insertPayments(
            listOf(CirclePayment("p", "c", "me", 1, CirclePaymentDirection.PAID_IN, "100".amount(), day("2026-02-02"), transactionId = "paid"))
        )
        val rows = app.listTransactions(TransactionFilter()).first().rows
        assertThat(rows.filter { it.owner == RecordOwner.Loan(id) }.map { it.item.transaction.categoryId })
            .containsExactly(SystemCategories.LOAN_RECEIVED, SystemCategories.LOAN_REPAID, DefaultCategories.LOANS)
        assertThat(rows.single { it.id == "paid" }.owner).isEqualTo(RecordOwner.Circle("c"))
        assertThat(rows.single { it.id == "mine" }.owner).isNull()
        val interest = rows.single { it.owner != null && it.item.transaction.categoryId == DefaultCategories.LOANS }
        assertThat(app.listTransactions.single(interest.id).first()!!.owner).isEqualTo(RecordOwner.Loan(id))
    }

    @Test
    fun `everything the user has is counted once`() = runBlocking<Unit> {
        wallet("euros", "50", "EUR")
        wallet("goal", "200", kind = WalletKind.SAVINGS)
        wallet("card", "-300", kind = WalletKind.CARD)
        wallet("business", "9999", isInTotal = false)
        val id = loan(isReceived = true)
        app.loanUseCase.pay(id, PaymentSplit("162.55".amount(), "10".amount()), day("2026-01-31"), "bank", time.at("2026-01-31T10:00")).getOrThrow()
        app.personDebts.add(PersonDebt("lent", "Sam", DebtDirection.LENT, "80".amount(), "USD", date = time.at("2026-02-01T10:00")), "bank").getOrThrow()
        app.personDebts.addPayment("lent", "30".amount(), time.at("2026-02-05T10:00"), "bank").getOrThrow()
        app.belongingUseCase.create(Belonging("gold", "Ring", BelongingKind.GOLD, "EUR"), "500".amount(), day("2026-01-20"), start).getOrThrow()

        val overview = worth("2026-03-10")
        val worth = overview.worth
        val amounts = (worth.own + worth.owe).associate { it.holding.kind to it.inDefault!!.stripTrailingZeros().toPlainString() }
        assertThat(amounts).containsExactly(
            WorthKind.WALLET, "100", WorthKind.GOAL, "200", WorthKind.CARD, "-300", WorthKind.LOAN, "-837.45", WorthKind.LENT, "50", WorthKind.BELONGING, "1000"
        )
        // 3000 + 100 + 200 - 300 + 1000, less 10 of interest: neither the loan nor the debt has made anybody richer
        assertSame(worth.total, "3990")
        assertThat(overview.notCounted.map { it.id }).containsExactly("business")
        assertThat(worth.line.map { it.amount.stripTrailingZeros().toPlainString() }).containsExactly("3990", "3990", "3990").inOrder()
    }

    @Test
    fun `what is in a savings group is counted until the user gives it up`() = runBlocking<Unit> {
        val circle = SavingsCircle("c", "Family", "USD", "100".amount(), RecurrenceFrequency.MONTHLY, startDay = day("2026-01-15"), rounds = 4)
        app.circles.insert(circle, listOf(CircleMember("me", "c", "", isMe = true, place = 2), CircleMember("sam", "c", "Sam", place = 1)))
        fun payment(id: String, member: String, on: String, amount: String, direction: CirclePaymentDirection = CirclePaymentDirection.PAID_IN) =
            CirclePayment(id, "c", member, 1, direction, amount.amount(), day(on))
        app.circles.insertPayments(listOf(payment("1", "me", "2026-01-15", "100"), payment("2", "sam", "2026-01-15", "100")))
        assertSame(worth("2026-02-10").worth.own.single { it.holding.kind == WorthKind.CIRCLE }.holding.amount, "100")
        app.circles.insertPayments(listOf(payment("3", "me", "2026-02-15", "400", CirclePaymentDirection.GOT_POT)))
        // Got early: that much is still to be paid in
        assertSame(worth("2026-03-10").worth.owe.single().holding.amount, "-300")
        app.circles.update(circle.copy(closedDay = day("2026-03-01"), settledDay = day("2026-03-12")))
        with(worth("2026-04-10").worth) {
            assertThat(owe).isEmpty()
            assertThat(line.map { it.amount.toInt() }).containsExactly(3100, 2700, 3000, 3000).inOrder()
        }
    }

    @Test
    fun `loans and things come through a backup, and go on there`() = runBlocking<Unit> {
        val id = loan(isReceived = true)
        val rule = app.recurring.getAll().first().single()
        app.answerBill.add(rule.id, 0, time.at("2026-01-31T10:00")).getOrThrow()
        app.belongingUseCase.create(Belonging("car", "Car", BelongingKind.CAR, "USD"), "5000".amount(), day("2026-01-20"), start).getOrThrow()
        val total = worth("2026-02-10").worth.total
        val backup = BackupFormat.encode(app.backups.createBackup().getOrThrow())
        app.loanUseCase.delete(id, time.at("2026-02-02")).getOrThrow()
        app.belongingUseCase.delete("car", time.at("2026-02-02")).getOrThrow()

        app.backups.restoreBackup(BackupFormat.decode(backup)).getOrThrow()
        assertSame(worth("2026-02-10").worth.total, total.toPlainString())
        val restored = app.recurring.getAll().first().single()
        app.answerBill.add(restored.id, 1, time.at("2026-02-28T10:00")).getOrThrow()
        assertSame(app.loans.observeAll().first().single().owed, "673.27")
        assertThat(app.checkBalances().getOrThrow()).isEmpty()
    }

    @Test
    fun `a thing keeps its past when it is gone, and an old value is marked`() = runBlocking<Unit> {
        app.belongingUseCase.create(Belonging("car", "Car", BelongingKind.CAR, "USD"), "5000".amount(), day("2026-01-20"), start).getOrThrow()
        app.belongingUseCase.setValue("car", "4500".amount(), day("2026-02-20"), start).getOrThrow()
        assertSame(worth("2026-03-10").worth.total, "7500")
        assertThat(worth("2027-02-21").worth.own.single { it.holding.id == "car" }.holding.isOld).isFalse()
        assertThat(worth("2027-02-22").worth.own.single { it.holding.id == "car" }.holding.isOld).isTrue()

        val gone = app.belongingUseCase.setValue("car", BigDecimal.ZERO, day("2026-03-10"), time.at("2026-03-10")).getOrThrow()
        val after = worth("2026-03-10").worth
        assertSame(after.total, "3000")
        assertThat(after.line.map { it.amount.toInt() }).containsExactly(8000, 7500, 3000).inOrder()
        assertThat(after.own.map { it.holding.id }).containsExactly("bank")

        app.belongingUseCase.undo(gone, time.at("2026-03-10")).getOrThrow()
        assertSame(worth("2026-03-10").worth.total, "7500")
        val deletion = app.belongingUseCase.delete("car", time.at("2026-03-11")).getOrThrow()
        assertThat(worth("2026-03-11").worth.line.map { it.amount.toInt() }.distinct()).containsExactly(3000)
        app.belongingUseCase.undo(deletion, time.at("2026-03-11")).getOrThrow()
        assertThat(app.belongings.getById("car")!!.values).hasSize(2)
        assertThat(app.belongingUseCase.undo(deletion, time.at("2026-03-11")).isFailure).isTrue()
    }

    @Test
    fun `the line of a wallet is its history, and later entries are in the number of today`() = runBlocking<Unit> {
        fun expense(amount: String, on: String) = Transaction(on, amount.amount(), TransactionType.EXPENSE, "", "expense_food", "bank", null, timestamp = time.at(on))
        // Written down for a day before the wallet was in the app
        app.addTransaction(expense("100", "2025-12-15")).getOrThrow()
        app.addTransaction(expense("200", "2026-02-15")).getOrThrow()
        app.addTransaction(expense("300", "2026-04-15")).getOrThrow()
        val worth = worth("2026-03-10").worth
        assertThat(worth.line.map { "${LocalDate.ofEpochDay(it.day)} ${it.amount.toInt()}" })
            .containsExactly("2025-12-31 2900", "2026-01-31 2900", "2026-02-28 2700", "2026-03-10 2400").inOrder()
        assertSame(worth.total, balance("bank").toPlainString())
        assertThat(LocalDays.number(time.at("2026-03-10"))).isEqualTo(worth.line.last().day)
    }
}
