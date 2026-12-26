package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportColumn
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.exporting.ExportTarget
import com.youssefsolh.personalwallet.domain.exporting.PlainWords
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.longuse.withoutIds
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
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

@RunWith(RobolectricTestRunner::class)
class CirclesLoansAndBelongingsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var app: AppWithoutScreens

    @Before
    fun open() {
        app = AppWithoutScreens(folder.newFolder())
    }

    @After
    fun close() = app.close()

    private fun circle(id: String = "c") = SavingsCircle(
        id = id, name = "Family", currency = "USD", contribution = BigDecimal("100.00"), frequency = RecurrenceFrequency.MONTHLY,
        startDay = LocalDate.of(2027, 1, 31).toEpochDay(), rounds = 3, isOrganiser = true, walletId = "w", note = "n", closedDay = 4, settledDay = 5,
        createdAt = 1, updatedAt = 1
    )

    private fun payment(id: String, member: String, round: Int, direction: CirclePaymentDirection, amount: String) = CirclePayment(
        id = id, circleId = "c", memberId = member, round = round, direction = direction, amount = BigDecimal(amount), day = round.toLong(),
        transactionId = "t", method = CirclePaymentMethod.CASH, createdAt = 1
    )

    @Test
    fun `a circle comes back as it was saved, and knows what the user has in it`() = runBlocking<Unit> {
        val me = CircleMember("me", "c", "", isMe = true, place = 2, isHalf = true, createdAt = 1)
        val undecided = CircleMember("sam", "c", "Sam", createdAt = 1)
        app.circles.insert(circle(), listOf(undecided, me))
        val payments = listOf(
            payment("1", "me", 1, CirclePaymentDirection.PAID_IN, "50.00"), payment("2", "sam", 1, CirclePaymentDirection.PAID_IN, "100.00"),
            payment("3", "me", 2, CirclePaymentDirection.GOT_POT, "150.00")
        )
        app.circles.insertPayments(payments)

        val saved = app.circles.observeAll().first().single()
        assertThat(saved.circle.copy(updatedAt = 1)).isEqualTo(circle())
        // A backup looks at the circle alone
        assertThat(saved.circle.updatedAt).isGreaterThan(1)
        assertThat(saved.members).containsExactly(me, undecided).inOrder()
        assertThat(saved.payments).isEqualTo(payments)
        assertThat(saved.ownBalance).isEqualTo(BigDecimal("-100.00"))
        assertThat(app.circles.getById("c")).isEqualTo(saved)
        assertThat(app.circles.findByTransaction("t")).hasSize(3)

        app.circles.deletePayment(payments.last())
        assertThat(app.circles.getById("c")!!.payments).hasSize(2)
        app.circles.update(circle().copy(isDeleted = true))
        assertThat(app.circles.observeAll().first()).isEmpty()
        assertThat(app.circles.getById("c")).isNull()
        app.circles.update(circle())
        assertThat(app.circles.getById("c")!!.payments).hasSize(2)
    }

    @Test
    fun `the round of a circle that begins on the last day of a month stays there`() {
        assertThat((1..4).map { LocalDate.ofEpochDay(circle().dayOf(it)).toString() })
            .containsExactly("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30").inOrder()
    }

    @Test
    fun `a loan comes back as it was saved, and is found by all that belongs to it`() = runBlocking<Unit> {
        val loan = Loan(
            id = "l", name = "Car", lender = "Bank", currency = "KWD", note = "n", borrowed = BigDecimal("1000.000"), owedAtStart = BigDecimal("900.000"),
            startedOn = 1, firstDueDay = 2, kind = LoanKind.EQUAL_PAYMENTS, ratePerYear = BigDecimal("4.75"), isRateEstimated = true,
            payment = BigDecimal("50.125"), numberOfPayments = 20, walletId = "w", recurringId = "r", receivedTransactionId = "in", createdAt = 1, updatedAt = 1
        )
        val payment = LoanPayment(
            id = "p", loanId = "l", day = 3, dueDay = 2, principal = BigDecimal("46.000"), interest = BigDecimal("4.125"), extra = BigDecimal("10.000"),
            transactionId = "principal", interestTransactionId = "interest", isCorrection = false, createdAt = 1
        )
        app.loans.insert(loan)
        app.loans.insertPayment(payment)

        val saved = app.loans.observeAll().first().single()
        assertThat(saved.loan.copy(updatedAt = 1)).isEqualTo(loan)
        assertThat(saved.payments).containsExactly(payment)
        assertThat(saved.owed).isEqualTo(BigDecimal("844.000"))
        for (id in listOf("in", "principal", "interest")) assertThat(app.loans.findByTransaction(id)).isEqualTo(saved)
        assertThat(app.loans.findByRule("r")).isEqualTo(saved)
        assertThat(app.loans.findByTransaction("another")).isNull()

        app.loans.update(loan.copy(isDeleted = true))
        assertThat(app.loans.findByRule("r")).isNull()
        assertThat(app.loans.findByTransaction("in")).isNull()
    }

    @Test
    fun `a belonging has one value a day`() = runBlocking<Unit> {
        val gold = Belonging("b", "Ring", BelongingKind.GOLD, "USD", "n", BigDecimal("7.5"), "g", createdAt = 1, updatedAt = 1)
        app.belongings.insert(gold)
        app.belongings.putValue(BelongingValue("1", "b", day = 10, value = BigDecimal("500"), createdAt = 1))
        app.belongings.putValue(BelongingValue("2", "b", day = 5, value = BigDecimal("400"), createdAt = 1))
        app.belongings.putValue(BelongingValue("3", "b", day = 10, value = BigDecimal("510"), createdAt = 1))

        val saved = app.belongings.observeAll().first().single()
        assertThat(saved.belonging.copy(updatedAt = 1)).isEqualTo(gold)
        assertThat(saved.values.map { it.id }).containsExactly("2", "3").inOrder()
        assertThat(listOf(4L, 9L, 10L).map { saved.valueOn(it)?.id }).containsExactly(null, "2", "3").inOrder()
        app.belongings.deleteValue(saved.values.last())
        assertThat(app.belongings.getById("b")!!.values).hasSize(1)
    }

    @Test
    fun `the debts of a shared expense go with it and come back`() = runBlocking<Unit> {
        fun debt(id: String, expense: String?) =
            PersonDebt(id, id, DebtDirection.LENT, BigDecimal("15.00"), "USD", date = 1, createdAt = 1, updatedAt = 1, expenseId = expense)
        listOf(debt("Sam", "dinner"), debt("Kim", "dinner"), debt("Ali", "taxi"), debt("Eva", null)).forEach { app.debts.insertDebt(it) }
        app.debts.insertPayment(DebtPayment("p", "Sam", BigDecimal("5.00"), date = 2, createdAt = 1))

        app.debts.markOfExpense("dinner", isDeleted = true, time = 7)
        assertThat(app.debts.getAll().first().map { it.debt.id }).containsExactly("Ali", "Eva")
        assertThat(app.debts.getById("Sam")).isNull()
        assertThat(app.debts.getOfExpense("dinner")).isEmpty()
        val deleted = app.debts.getOfExpense("dinner", deleted = true)
        assertThat(deleted.map { it.debt.updatedAt }).containsExactly(7L, 7L)
        assertThat(deleted.first { it.debt.id == "Sam" }.payments).hasSize(1)

        app.debts.markOfExpense("dinner", isDeleted = false, time = 8)
        assertThat(app.debts.getOfExpense("dinner").map { it.debt.id }).containsExactly("Sam", "Kim")
    }

    // What happens to all of it

    private val day = 24L * 60 * 60 * 1000

    private fun debt(id: String, expense: String? = null) =
        PersonDebt(id, id, DebtDirection.LENT, BigDecimal("15.00"), "USD", date = 1, createdAt = 1, updatedAt = 1, expenseId = expense)

    /** One of every kind, each with something below it. The wallet has gone through nothing of it. */
    private suspend fun fill() {
        app.currencies.insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true))
        app.wallets.insertWallet(Wallet("w", "Cash", BigDecimal("100.00"), openingBalance = BigDecimal("100.00"), checkedUntil = 20_000))
        app.addTransaction(expense("dinner").copy(sharedTotal = BigDecimal("60.00"))).getOrThrow()
        app.debts.insertDebt(debt("Sam", "dinner"))
        app.debts.insertPayment(DebtPayment("d", "Sam", BigDecimal("5.00"), date = 2, createdAt = 1))
        app.circles.insert(circle(), listOf(CircleMember("me", "c", "", isMe = true, place = 1, createdAt = 1)))
        app.circles.insertPayments(listOf(payment("1", "me", 1, CirclePaymentDirection.PAID_IN, "100.00").copy(transactionId = "dinner")))
        app.loans.insert(loan())
        app.loans.insertPayment(LoanPayment("p", "l", day = 3, principal = BigDecimal("46.00"), interestTransactionId = "dinner", createdAt = 1))
        app.belongings.insert(Belonging("b", "Ring", BelongingKind.GOLD, "USD", createdAt = 1, updatedAt = 1))
        app.belongings.putValue(BelongingValue("v", "b", day = 10, value = BigDecimal("500"), createdAt = 1))
    }

    private fun expense(id: String) = Transaction(
        id = id, amount = BigDecimal("15.00"), type = TransactionType.EXPENSE, description = "", categoryId = DefaultCategories.LOANS, fromWalletId = "w",
        toWalletId = null
    )

    private fun loan() = Loan(
        id = "l", name = "Car", currency = "USD", owedAtStart = BigDecimal("900.00"), startedOn = 1, firstDueDay = 2, kind = LoanKind.NO_INTEREST,
        payment = BigDecimal("50.00"), walletId = "w", createdAt = 1, updatedAt = 1
    )

    private val tables = listOf(
        "savings_circles", "circle_members", "circle_payments", "loans", "loan_payments", "belongings", "belonging_values", "person_debts", "debt_payments"
    )

    private fun counts() = tables.associateWith { app.rows("SELECT id FROM $it").size }

    /** Goes by the tables that the database has, so that none is forgotten. */
    @Test
    fun `every table with an owner takes part when data moves, is looked for and is deleted`() = runBlocking<Unit> {
        fill()
        val owned = app.rows("SELECT name FROM sqlite_master WHERE type = 'table'").map { it.getValue("name")!! }
            .filter { table -> app.rows("PRAGMA table_info($table)").any { it["name"] == "userId" } }
        assertThat(owned).containsAtLeastElementsIn(tables)
        fun ownersOf(table: String) = app.rows("SELECT DISTINCT userId FROM $table WHERE userId <> 'default'").map { it["userId"] }
        // Those that nothing of this example is in
        val empty = owned.filter { ownersOf(it).isEmpty() }
        assertThat(empty).containsExactly("categories", "budgets", "recurring_transactions", "attachments", "debit_cards")

        val me = app.owner.id()
        app.runner.runInTransaction { app.userData.moveData(listOf(me), "sam") }
        for (table in owned - empty) assertWithMessage(table).that(ownersOf(table)).containsExactly("sam")
        app.runner.runInTransaction { app.userData.moveData(listOf("sam"), me) }

        // One table after the other holds the only thing that somebody has
        for (table in owned - empty) {
            app.sql("UPDATE $table SET userId = 'replaced_by_restore:x'")
            assertWithMessage(table).that(app.userData.ownersOfReplacedData()).containsExactly("replaced_by_restore:x")
            assertWithMessage(table).that(app.userData.lastChanges().keys).contains("replaced_by_restore:x")
            app.sql("UPDATE $table SET userId = ?", me)
        }

        app.runner.runInTransaction { app.userData.deleteEverything() }
        for (table in owned - "categories") assertWithMessage(table).that(app.rows("SELECT * FROM $table")).isEmpty()
    }

    @Test
    fun `something without a wallet is worth keeping, and what was deleted is not counted`() = runBlocking<Unit> {
        val me = app.owner.id()
        assertThat(app.userData.hasRecords(me)).isFalse()
        val belonging = Belonging("b", "Ring", BelongingKind.GOLD, "USD", createdAt = 1, updatedAt = 1)
        app.belongings.insert(belonging)
        assertThat(app.userData.hasRecords(me)).isTrue()
        assertThat(app.userData.observeUse(me).first().isEmpty).isFalse()
        app.belongings.update(belonging.copy(isDeleted = true))
        assertThat(app.userData.hasRecords(me)).isFalse()
        assertThat(app.userData.observeUse(me).first().isEmpty).isTrue()
    }

    @Test
    fun `a backup notices what was added and what was taken away below a record`() = runBlocking<Unit> {
        fill()
        val me = app.owner.id()
        val later = System.currentTimeMillis() + 1
        val payment = app.circles.getById("c")!!.payments.single()
        assertThat(app.userData.wasChangedAfter(me, later)).isFalse()
        while (System.currentTimeMillis() <= later) Thread.sleep(1)
        app.circles.deletePayment(payment)
        assertThat(app.userData.wasChangedAfter(me, later)).isTrue()
    }

    @Test
    fun `what was deleted stays for a month with all that belongs to it, and then goes`() = runBlocking<Unit> {
        fill()
        val before = counts()
        val now = System.currentTimeMillis()
        val then = now - 29 * day
        fun mark(time: Long) = listOf("savings_circles", "loans", "belongings", "person_debts").forEach {
            app.sql("UPDATE $it SET isDeleted = 1, updatedAt = $time")
        }
        mark(then)
        app.maintenance.clearDeleted(now)
        assertThat(counts()).isEqualTo(before)
        // It is still there, and nothing shows it
        assertThat(app.debts.getAll().first()).isEmpty()
        assertThat(app.circles.observeAll().first()).isEmpty()
        assertThat(app.backups.createBackup().getOrThrow().run { listOf(circleMembers, circlePayments, loanPayments, belongingValues, debtPayments).flatten() }).isEmpty()

        mark(now - 31 * day)
        app.maintenance.clearDeleted(now)
        assertThat(counts().values.toSet()).containsExactly(0)
        assertThat(app.transactions.getAllTransactions().first()).hasSize(1)
    }

    @Test
    fun `the debts of an expense that was deleted for good do not outlive it`() = runBlocking<Unit> {
        app.debts.insertDebt(debt("Sam", "gone"))
        app.debts.insertDebt(debt("Kim"))
        app.debts.markOfExpense("gone", isDeleted = true, time = System.currentTimeMillis())
        app.maintenance.clearDeleted(System.currentTimeMillis())
        assertThat(app.rows("SELECT id FROM person_debts").map { it["id"] }).containsExactly("Kim")
    }

    /** Every place that could show a debt that is on its way out, by what the user would see. */
    @Test
    fun `a deleted debt counts nowhere`() = runBlocking<Unit> {
        fill()
        app.currencies.insertCurrency(Currency("EUR", "Euro", "€"))
        app.debts.insertDebt(debt("Kim", "dinner").copy(currency = "EUR"))
        val uses = app.userData.observeUse(app.owner.id()).first().entries
        assertThat(app.deleteCurrency("EUR").isFailure).isTrue()

        app.debts.markOfExpense("dinner", isDeleted = true, time = System.currentTimeMillis())

        assertThat(app.debts.getAll().first()).isEmpty()
        assertThat(listOf("Sam", "Kim").map { app.debts.getById(it) }).containsExactly(null, null)
        assertThat(app.userData.observeUse(app.owner.id()).first().entries).isEqualTo(uses - 2)
        assertThat(app.backups.createBackup().getOrThrow().run { personDebts + debtPayments }).isEmpty()
        assertThat(app.deleteCurrency("EUR").isSuccess).isTrue()
    }

    @Test
    fun `a restore brings all of it under new ids, and undoing it brings back what was there`() = runBlocking<Unit> {
        fill()
        val made = BackupFormat.decode(BackupFormat.encode(app.backups.createBackup().getOrThrow()))
        val before = tables.associateWith { app.rows("SELECT * FROM $it") }

        app.backups.restoreBackup(made).getOrThrow()

        val restored = app.backups.createBackup().getOrThrow()
        assertThat(restored.withoutIds()).containsExactlyElementsIn(made.withoutIds())
        val expense = app.transactions.getAllTransactions().first().single().id
        assertThat(expense).isNotEqualTo("dinner")
        assertThat(restored.personDebts.single().expenseId).isEqualTo(expense)
        assertThat(restored.circlePayments.single().transactionId).isEqualTo(expense)
        assertThat(restored.loanPayments.single().interestTransactionId).isEqualTo(expense)
        assertThat(restored.loans.single().walletId).isEqualTo(restored.wallets.single().id)
        assertThat(app.checkBalances().getOrThrow()).isEmpty()

        app.backups.undoRestore().getOrThrow()
        assertThat(tables.associateWith { app.rows("SELECT * FROM $it") }).isEqualTo(before)
    }

    @Test
    fun `only the loan itself can change its interest, as long as there is a loan`() = runBlocking<Unit> {
        fill()
        val interest = app.transactions.getTransactionById("dinner")!!
        for (refused in listOf(app.deleteTransaction(interest), app.updateTransaction(interest, interest.copy(amount = BigDecimal.ONE)))) {
            assertThat((refused.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.TRANSACTION_BELONGS_TO_LOAN)
        }
        assertThat(app.wallets.getWalletById("w")!!.balance).isEquivalentAccordingToCompareTo(BigDecimal("85"))
        app.loans.update(loan().copy(isDeleted = true))
        // It is shared as well, so its debts go with it
        app.sharedExpense.delete(interest).getOrThrow()
        assertThat(app.wallets.getWalletById("w")!!.balance).isEquivalentAccordingToCompareTo(BigDecimal("100"))
    }

    @Test
    fun `a wallet that a circle or a loan is paid from stays when an import is undone`() = runBlocking<Unit> {
        fill()
        app.wallets.insertWallet(Wallet("c", "For the circle", BigDecimal.ZERO))
        app.wallets.insertWallet(Wallet("nothing", "Unused", BigDecimal.ZERO))
        app.circles.update(circle().copy(walletId = "c"))
        app.imports.deleteUnusedWallets(listOf("c", "nothing"))
        assertThat(app.wallets.getAllWallets().first().map { it.id }).containsExactly("w", "c")
    }

    @Test
    fun `the export has a table for each, and what was paid for all`() = runBlocking<Unit> {
        fill()
        val rows = HashMap<String, List<Map<String, ExportCell>>>()
        val target = object : ExportTarget {
            override suspend fun addTable(name: String, headings: List<String>, write: suspend (addRow: (List<ExportCell>) -> Unit) -> Unit) {
                rows[name] = buildList { write { add(headings.zip(it).toMap()) } }
            }
            override suspend fun addText(name: String, text: String) = Unit
            override suspend fun addPicture(folder: String, name: String, picture: ByteArray) = Unit
        }
        app.exportEverything(ExportChoice(), PlainWords, CsvStyle.WITH_POINT, target)
        fun cell(table: ExportTable, column: ExportColumn) = rows.getValue(table.name).single().getValue(column.name)
        fun number(table: ExportTable, column: ExportColumn) = (cell(table, column) as ExportCell.Number).value

        assertThat(number(ExportTable.TRANSACTIONS, ExportColumn.SHARED_TOTAL)).isEqualTo(BigDecimal("60.00"))
        assertThat(number(ExportTable.CIRCLES, ExportColumn.PAID_IN)).isEquivalentAccordingToCompareTo(BigDecimal("100"))
        assertThat(cell(ExportTable.CIRCLE_PAYMENTS, ExportColumn.WALLET)).isEqualTo(ExportCell.Text("Cash"))
        assertThat(number(ExportTable.LOANS, ExportColumn.STILL_OPEN)).isEquivalentAccordingToCompareTo(BigDecimal("854"))
        assertThat(number(ExportTable.BELONGINGS, ExportColumn.VALUE)).isEquivalentAccordingToCompareTo(BigDecimal("500"))
        assertThat(rows.keys).containsAtLeast(ExportTable.CIRCLE_SHARES.name, ExportTable.LOAN_PAYMENTS.name, ExportTable.BELONGING_VALUES.name)
    }
}
