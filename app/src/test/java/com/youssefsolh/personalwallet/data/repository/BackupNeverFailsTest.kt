package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * One value that a backup has no room for must not keep all others from being saved. It should not get in, and if it is there all
 * the same, the backup is made without it and says so.
 */
@RunWith(RobolectricTestRunner::class)
class BackupNeverFailsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var app: AppWithoutScreens

    @Before
    fun open() = runBlocking<Unit> {
        app = AppWithoutScreens(folder.newFolder())
        app.currencies.insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true))
        app.wallets.insertWallet(Wallet("w", "Cash", BigDecimal("40.00"), openingBalance = BigDecimal("100.00")))
    }

    @After
    fun close() = app.close()

    /** Makes a backup and reads it, as another phone would. */
    private suspend fun backUp(): BackupData {
        val made = app.backups.createBackup().getOrThrow()
        return BackupFormat.decode(BackupFormat.encode(made)).copy(flaws = made.flaws)
    }

    private val transaction = Transaction("t", BigDecimal("60.00"), TransactionType.EXPENSE, "Rent", "food", "w", null, timestamp = 1, createdAt = 1, updatedAt = 1)
    private val rule = RecurringTransaction(
        "r", BigDecimal("7"), TransactionType.EXPENSE, "Bus", "food", "w", null, RecurrenceFrequency.MONTHLY, startDate = 1, createdAt = 1, updatedAt = 1,
        previousAmount = BigDecimal("6"), amountChangedOn = 5, trialEndsOn = 6
    )
    private val debt = PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal("20"), "USD", date = 1, dueDate = 2, createdAt = 1, updatedAt = 1)
    private val payment = DebtPayment("p", "d", BigDecimal("5"), date = 1, createdAt = 1)
    private val circle = SavingsCircle(
        "o", "Family", "USD", BigDecimal("50"), RecurrenceFrequency.MONTHLY, startDay = 1, rounds = 4, closedDay = 2, settledDay = 3, createdAt = 1, updatedAt = 1
    )
    private val member = CircleMember("m", "o", "Kim", place = 2, createdAt = 1)
    private val paidIn = CirclePayment("q", "o", "m", 1, CirclePaymentDirection.PAID_IN, BigDecimal("50"), day = 1, createdAt = 1)
    private val loan = Loan(
        "l", "Car", "Bank", "USD", borrowed = BigDecimal("900"), owedAtStart = BigDecimal("800"), startedOn = 1, firstDueDay = 2, kind = LoanKind.EQUAL_PAYMENTS,
        ratePerYear = BigDecimal("4.5"), payment = BigDecimal("30"), numberOfPayments = 30, createdAt = 1, updatedAt = 1
    )
    private val instalment = LoanPayment("n", "l", day = 1, dueDay = 2, principal = BigDecimal("27"), interest = BigDecimal("3"), extra = BigDecimal("1"), createdAt = 1)
    private val belonging = Belonging("b", "Ring", BelongingKind.GOLD, "USD", quantity = BigDecimal("7.5"), createdAt = 1, updatedAt = 1)
    private val value = BelongingValue("v", "b", day = 1, value = BigDecimal("400"), createdAt = 1)

    private suspend fun fill() {
        app.categories.insertCategory(Category("food", "Food", "F", "#FF0000", TransactionType.EXPENSE, createdAt = 1, updatedAt = 1))
        app.transactions.insertTransaction(transaction)
        app.budgets.setBudget(Budget("budget", "food", BigDecimal("300"), "USD", createdAt = 1, updatedAt = 1, startDate = 1))
        app.recurring.insert(rule)
        app.debts.insertDebt(debt)
        app.debts.insertPayment(payment)
        app.debitCardRepository.insert(DebitCard("v", "w", "Visa", expiry = 202811, createdAt = 1, updatedAt = 1))
        app.circles.insert(circle, listOf(member))
        app.circles.insertPayments(listOf(paidIn))
        app.loans.insert(loan)
        app.loans.insertPayment(instalment)
        app.belongings.insert(belonging)
        app.belongings.putValue(value)
        app.database.attachmentDao().insert(Attachment("a", "t", "photo", "key", "sum", 7L, createdAt = 1).toEntity(app.owner.id()))
    }

    /** Goes by the columns that the database has, so that one that is new is not forgotten. */
    @Test
    fun `whatever is stored in any column, there is a backup of everything else`() = runBlocking<Unit> {
        fill()
        val whole = backUp()
        assertThat(whole.flaws).isEmpty()
        val tables = app.rows("SELECT name FROM sqlite_master WHERE type = 'table'").map { it.getValue("name")!! }
            .filter { table -> app.rows("PRAGMA table_info($table)").any { it["name"] == "userId" } } + "currencies"
        var tried = 0
        for (table in tables) {
            // The built-in categories are not in it, and what belongs to nobody can't be found
            val mine = if (table == "currencies") "1" else "userId = '${app.owner.id()}'"
            for (column in app.rows("PRAGMA table_info($table)").filter { it["name"] !in setOf("id", "code", "userId") && it["pk"] == "0" }) {
                val name = column.getValue("name")
                val absurd = if (column["type"] == "INTEGER") {
                    listOf(Long.MAX_VALUE, Long.MIN_VALUE, -1L)
                } else {
                    listOf("1E+30", "-1E+30", "1E-60", "1E+999999999", "1E-999999999", "-1", "", "nonsense", "x".repeat(10_000))
                }
                for (bad in absurd) {
                    val before = app.rows("SELECT rowid AS row, $name AS value FROM $table WHERE $mine")
                    app.sql("UPDATE $table SET $name = ? WHERE $mine", bad)
                    val what = "$table.$name = ${bad.toString().take(20)}"
                    val made = runCatching { backUp() }.getOrElse { throw AssertionError("No backup with $what", it) }
                    // Whatever it has to do without, the money that the user sees stays the same, unless it is the wallet itself
                    if (table != "wallets") {
                        assertWithMessage(what).that(made.wallets.single().balance).isEquivalentAccordingToCompareTo(BigDecimal("40"))
                    }
                    val spent = made.transactions.filter { it.fromWalletId == "w" && !it.isDeleted }.fold(BigDecimal.ZERO) { sum, it -> sum + it.amount }
                    made.wallets.singleOrNull()?.let {
                        // What is unsound comes back in a form that adds up. A number that is only wrong is for the monthly check
                        if (made.flaws.isNotEmpty() && (table != "transactions" || name !in setOf("type", "fromWalletId", "toWalletId"))) {
                            assertWithMessage(what).that(it.openingBalance - spent).isEquivalentAccordingToCompareTo(it.balance)
                        }
                    }
                    before.forEach { app.sql("UPDATE $table SET $name = ? WHERE rowid = ?", it["value"], it["row"]) }
                    tried++
                }
            }
        }
        assertThat(tried).isAtLeast(500)
        assertThat(backUp().copy(timestamp = whole.timestamp)).isEqualTo(whole)
    }

    @Test
    fun `what is left out or changed is named, until it is put right`() = runBlocking<Unit> {
        fill()
        app.sql("UPDATE transactions SET amount = '1E+30'")
        app.sql("UPDATE loans SET firstDueDay = 9000000000")
        val made = backUp()
        assertThat(made.flaws.map { Triple(it.kind.name, it.name, it.isLeftOut) })
            .containsExactly(Triple("TRANSACTION", "Rent", true), Triple("LOAN", "Car", false))
        assertThat(app.backups.observeFlaws().first()).containsExactlyElementsIn(made.flaws)

        app.sql("UPDATE transactions SET amount = '60.00'")
        app.sql("UPDATE loans SET firstDueDay = 2")
        assertThat(backUp().flaws).isEmpty()
        assertThat(app.backups.observeFlaws().first()).isEmpty()
    }

    @Test
    fun `what a lost record has booked can be deleted on the other phone`() = runBlocking<Unit> {
        app.transactions.insertTransaction(transaction.copy(categoryId = "debt_lent"))
        app.debts.insertDebt(debt.copy(transactionId = "t"))
        app.sql("UPDATE person_debts SET amount = '0'")
        val made = backUp()
        assertThat(made.personDebts).isEmpty()
        AppWithoutScreens(folder.newFolder(), "other").use { other ->
            other.backups.restoreBackup(made).getOrThrow()
            other.deleteTransaction(other.transactions.getAllTransactions().first().single()).getOrThrow()
            assertThat(other.wallets.getAllWallets().first().single().balance).isEquivalentAccordingToCompareTo(BigDecimal("100"))
        }
    }

    @Test
    fun `nothing stays tied to a row that could not even be read`() = runBlocking<Unit> {
        fill()
        app.transactions.insertTransaction(transaction.copy(id = "fee", relatedTransactionId = "t", amount = BigDecimal("1")))
        app.transactions.insertTransaction(transaction.copy(id = "lent", relatedTransactionId = "t", debtSettled = true, amount = BigDecimal("1")))
        app.transactions.insertTransaction(transaction.copy(id = "partner", relatedTransactionId = "fee", amount = BigDecimal("1")))
        app.sql("UPDATE transactions SET amount = 'nonsense' WHERE id = 't'")
        val made = backUp().transactions.associateBy { it.id }
        assertThat(made.keys).containsExactly("fee", "lent", "partner")
        assertThat(made.values.map { it.relatedTransactionId }).containsExactly(null, null, "fee")
        assertThat(made.getValue("lent").debtSettled).isFalse()
        app.sql("UPDATE transactions SET amount = '60.00' WHERE id = 't'")

        // For each kind of owner, the owner itself and what it was paid with
        val owners = listOf(
            Triple("person_debts", "direction", SystemCategories.DEBT_LENT), Triple("debt_payments", "amount", SystemCategories.DEBT_REPAID_BY_ME),
            Triple("circle_payments", "direction", SystemCategories.CIRCLE_PAID_IN), Triple("loans", "kind", SystemCategories.LOAN_RECEIVED),
            Triple("loan_payments", "principal", SystemCategories.LOAN_REPAID)
        )
        for ((table, column, category) in owners) {
            val id = "booked by $table"
            val link = if (table == "loans") "receivedTransactionId" else "transactionId"
            app.transactions.insertTransaction(transaction.copy(id = id, categoryId = category, amount = BigDecimal("1")))
            val before = app.rows("SELECT $column AS value, $link AS link FROM $table").single()
            app.sql("UPDATE $table SET $link = ?", id)
            assertWithMessage(table).that(backUp().transactions.single { it.id == id }.categoryId).isEqualTo(category)

            app.sql("UPDATE $table SET $column = 'nonsense'")
            assertWithMessage(table).that(backUp().transactions.single { it.id == id }.categoryId).isEqualTo(SystemCategories.ADJUSTMENT_EXPENSE)
            app.sql("UPDATE $table SET $column = ?, $link = ?", before["value"], before["link"])
            app.sql("DELETE FROM transactions WHERE id = ?", id)
        }
    }

    @Test
    fun `a link that has led nowhere for long is not touched because of something else`() = runBlocking<Unit> {
        // The settlement went with its wallet
        app.transactions.insertTransaction(transaction.copy(relatedTransactionId = "gone", debtSettled = true))
        app.sql("UPDATE wallets SET goalDate = ?", Long.MAX_VALUE)
        val made = backUp()
        assertThat(made.flaws).hasSize(1)
        assertThat(made.transactions.single().run { relatedTransactionId to debtSettled }).isEqualTo("gone" to true)
    }

    @Test
    fun `what was set off stays linked under new ids, and a half without its partner claims none`() = runBlocking<Unit> {
        fun half(id: String, debtId: String) = payment.copy(id = id, debtId = debtId, setOffId = "both")
        suspend fun restored(made: BackupData): BackupData = AppWithoutScreens(folder.newFolder(), "phone ${made.flaws.size}").use { other ->
            other.backups.restoreBackup(made).getOrThrow()
            other.backups.createBackup().getOrThrow()
        }
        app.debts.insertDebt(debt)
        app.debts.insertDebt(debt.copy(id = "back", person = "Sam", direction = DebtDirection.BORROWED))
        app.debts.insertPayment(half("1", "d"))
        app.debts.insertPayment(half("2", "back"))

        // Another record has to be mended, so everything goes through the same hands
        app.transactions.insertTransaction(transaction)
        app.sql("UPDATE transactions SET timestamp = ?", Long.MAX_VALUE)
        val both = backUp()
        assertThat(both.flaws).hasSize(1)
        assertThat(both.debtPayments.map { it.setOffId }).containsExactly("both", "both")
        val arrived = restored(both).debtPayments
        assertThat(arrived.map { it.setOffId }.distinct()).hasSize(1)
        assertThat(arrived.first().setOffId).isNotIn(listOf(null, "both"))
        assertThat(arrived.map { it.debtId }.distinct()).hasSize(2)

        app.sql("UPDATE person_debts SET amount = '0' WHERE id = 'back'")
        val one = backUp()
        assertThat(one.flaws.map { it.isLeftOut }).containsExactly(false, true)
        assertThat(one.debtPayments.map { it.id to it.setOffId }).containsExactly("1" to null)
        assertThat(restored(one).debtPayments.single().setOffId).isNull()

        // The same when only the payment is lost
        app.sql("UPDATE person_debts SET amount = '20' WHERE id = 'back'")
        app.sql("UPDATE debt_payments SET amount = '1E+30' WHERE id = '2'")
        assertThat(backUp().debtPayments.map { it.id to it.setOffId }).containsExactly("1" to null)
    }

    // ---- Nothing like that gets in

    private val largest = BigDecimal("9".repeat(Limits.STORED_DIGITS) + "." + "9".repeat(Limits.STORED_DECIMALS))
    private val tooLarge = BigDecimal.ONE.scaleByPowerOfTen(Limits.STORED_DIGITS)
    private val smallest = BigDecimal.ONE.scaleByPowerOfTen(-Limits.STORED_DECIMALS)
    private val tooSmall = BigDecimal.ONE.scaleByPowerOfTen(-Limits.STORED_DECIMALS - 1)
    private val firstDay = -25_567L
    private val lastDay = 84_370L

    /** [allowed] are stored, are in a backup and come back as they were. [refused] are not stored at all. */
    private suspend fun <T> check(what: String, allowed: List<T>, refused: List<T>, store: suspend (T) -> Unit, read: BackupData.() -> List<T>) {
        for (record in allowed) {
            store(record)
            val made = backUp()
            assertWithMessage("$what: $record").that(made.flaws).isEmpty()
            assertWithMessage(what).that(made.read()).contains(record)
        }
        for (record in refused) {
            assertWithMessage("$what: $record").that(runCatching { store(record) }.isFailure).isTrue()
            assertThat(backUp().flaws).isEmpty()
        }
    }

    private val none = BigDecimal.ZERO
    private val less = BigDecimal("-0.01")

    @Test
    fun `the largest and the smallest circle, and nothing beyond`() = runBlocking<Unit> {
        app.circles.insert(circle, listOf(member))
        suspend fun store(it: SavingsCircle) = app.circles.update(it)
        check(
            "Circle",
            listOf(
                circle.copy(contribution = largest, startDay = lastDay, closedDay = lastDay, settledDay = lastDay, rounds = Limits.CIRCLE_ROUNDS),
                circle.copy(contribution = smallest, startDay = firstDay, closedDay = firstDay, settledDay = firstDay, rounds = 1),
                circle.copy(name = "n".repeat(Limits.NAME_LENGTH), note = "n".repeat(Limits.DESCRIPTION_LENGTH))
            ),
            listOf(
                circle.copy(contribution = tooLarge), circle.copy(contribution = tooSmall), circle.copy(contribution = none), circle.copy(contribution = less),
                circle.copy(startDay = lastDay + 9), circle.copy(startDay = firstDay - 9), circle.copy(closedDay = lastDay + 9), circle.copy(settledDay = lastDay + 9),
                circle.copy(rounds = 0), circle.copy(rounds = Limits.CIRCLE_ROUNDS + 1)
            ),
            { store(it) }, { circles }
        )
        check(
            "Member", listOf(member.copy(place = 1), member.copy(place = Limits.CIRCLE_ROUNDS), member.copy(name = "n".repeat(Limits.NAME_LENGTH))),
            listOf(member.copy(place = 0), member.copy(place = Limits.CIRCLE_ROUNDS + 1)), { app.circles.updateMembers(listOf(it)) }, { circleMembers }
        )
        check(
            "Payment",
            listOf(paidIn.copy(id = "1", amount = largest, day = lastDay, round = Limits.CIRCLE_ROUNDS), paidIn.copy(id = "2", amount = smallest, day = firstDay)),
            listOf(
                paidIn.copy(id = "3", amount = tooLarge), paidIn.copy(id = "3", amount = none), paidIn.copy(id = "3", day = lastDay + 9),
                paidIn.copy(id = "3", day = firstDay - 9), paidIn.copy(id = "3", round = 0), paidIn.copy(id = "3", round = Limits.CIRCLE_ROUNDS + 1)
            ),
            { app.circles.insertPayments(listOf(it)) }, { circlePayments }
        )
        // A text that is too long is cut as a restore would cut it
        store(circle.copy(name = "n".repeat(Limits.NAME_LENGTH + 1)))
        assertThat(backUp().circles.single().name).hasLength(Limits.NAME_LENGTH)
    }

    @Test
    fun `the largest and the smallest loan, and nothing beyond`() = runBlocking<Unit> {
        app.loans.insert(loan)
        check(
            "Loan",
            listOf(
                loan.copy(
                    borrowed = largest, owedAtStart = largest, payment = largest, ratePerYear = BigDecimal(Limits.RATE_PER_YEAR), startedOn = lastDay,
                    firstDueDay = lastDay, numberOfPayments = 2 * Limits.LOAN_PAYMENTS
                ),
                loan.copy(borrowed = smallest, owedAtStart = none, payment = none, ratePerYear = none, startedOn = firstDay, firstDueDay = firstDay, numberOfPayments = 1)
            ),
            listOf(
                loan.copy(borrowed = tooLarge), loan.copy(borrowed = none), loan.copy(owedAtStart = tooLarge), loan.copy(owedAtStart = less),
                loan.copy(payment = tooLarge), loan.copy(payment = less), loan.copy(ratePerYear = less), loan.copy(ratePerYear = BigDecimal(Limits.RATE_PER_YEAR + 1)),
                loan.copy(startedOn = lastDay + 9), loan.copy(firstDueDay = firstDay - 9), loan.copy(numberOfPayments = 2 * Limits.LOAN_PAYMENTS + 1),
                loan.copy(numberOfPayments = -1)
            ),
            { app.loans.update(it) }, { loans }
        )
        check(
            "Payment",
            listOf(
                instalment.copy(id = "1", principal = largest, interest = largest, extra = largest, day = lastDay, dueDay = lastDay),
                instalment.copy(id = "2", principal = largest.negate(), interest = none, extra = none, day = firstDay, dueDay = firstDay, isCorrection = true)
            ),
            listOf(
                instalment.copy(id = "3", principal = tooLarge), instalment.copy(id = "3", interest = tooLarge), instalment.copy(id = "3", extra = tooSmall),
                instalment.copy(id = "3", day = lastDay + 9), instalment.copy(id = "3", dueDay = lastDay + 9)
            ),
            { app.loans.insertPayment(it) }, { loanPayments }
        )
    }

    @Test
    fun `the largest and the smallest belonging, and nothing beyond`() = runBlocking<Unit> {
        app.belongings.insert(belonging)
        check(
            "Belonging", listOf(belonging.copy(quantity = largest, unit = "n".repeat(Limits.NAME_LENGTH)), belonging.copy(quantity = smallest)),
            listOf(belonging.copy(quantity = tooLarge), belonging.copy(quantity = none), belonging.copy(quantity = less)), { app.belongings.update(it) }, { belongings }
        )
        check(
            "Value", listOf(value.copy(id = "1", value = largest, day = lastDay), value.copy(id = "2", value = none, day = firstDay)),
            listOf(
                value.copy(id = "3", value = tooLarge), value.copy(id = "3", value = less), value.copy(id = "3", day = lastDay + 9),
                value.copy(id = "3", day = firstDay - 9)
            ),
            { app.belongings.putValue(it) }, { belongingValues }
        )
    }

    @Test
    fun `the largest and the smallest of everything older, and nothing beyond`() = runBlocking<Unit> {
        val (first, last) = firstDay * DAY to lastDay * DAY
        app.recurring.insert(rule)
        check(
            "Rule",
            listOf(
                rule.copy(amount = largest, previousAmount = largest, startDate = last, endDate = last, trialEndsOn = lastDay, amountChangedOn = lastDay, nextIndex = 110_000),
                rule.copy(amount = smallest, previousAmount = smallest, startDate = first, endDate = first, trialEndsOn = firstDay, amountChangedOn = firstDay)
            ),
            listOf(
                rule.copy(amount = tooLarge), rule.copy(previousAmount = tooLarge), rule.copy(previousAmount = none), rule.copy(startDate = last + 9 * DAY),
                rule.copy(endDate = last + 9 * DAY), rule.copy(trialEndsOn = lastDay + 9), rule.copy(amountChangedOn = firstDay - 9), rule.copy(nextIndex = -1)
            ),
            { app.recurring.update(it) }, { recurring }
        )
        app.debts.insertDebt(debt)
        check(
            "Debt", listOf(debt.copy(amount = largest, date = last, dueDate = last), debt.copy(amount = smallest, date = first, dueDate = first)),
            listOf(debt.copy(amount = tooLarge), debt.copy(amount = none), debt.copy(date = last + 9 * DAY), debt.copy(dueDate = first - 9 * DAY)),
            { app.debts.updateDebt(it) }, { personDebts }
        )
        check(
            "Paid back", listOf(payment.copy(id = "1", amount = largest, date = last), payment.copy(id = "2", amount = smallest, date = first)),
            listOf(payment.copy(id = "3", amount = tooLarge), payment.copy(id = "3", amount = less), payment.copy(id = "3", date = last + 9 * DAY)),
            { app.debts.insertPayment(it) }, { debtPayments }
        )
        check(
            "Wallet",
            listOf(wallet("1").copy(balance = largest, openingBalance = largest, creditLimit = largest, goalDate = last, checkedUntil = lastDay), wallet("2").copy(balance = largest.negate(), openingBalance = largest.negate())),
            listOf(wallet("3").copy(balance = tooLarge), wallet("3").copy(creditLimit = tooLarge), wallet("3").copy(goalDate = last + 9 * DAY), wallet("3").copy(checkedUntil = lastDay + 9)),
            { app.wallets.insertWallet(it) }, { wallets.map { wallet -> wallet.copy(currencySymbol = "", currencyDecimals = 2) } }
        )
        // In no wallet, so that no balance has to follow
        val shared = transaction.copy(fromWalletId = null, sharedTotal = largest, originalCurrency = "USD")
        check(
            "Transaction",
            listOf(shared.copy(id = "1", amount = largest, timestamp = last), shared.copy(id = "2", amount = smallest, timestamp = first)),
            listOf(shared.copy(id = "3", amount = tooLarge), shared.copy(id = "3", sharedTotal = tooLarge), shared.copy(id = "3", timestamp = last + 9 * DAY)),
            { app.transactions.insertTransaction(it) }, { transactions }
        )
        assertThat(runCatching { app.transactions.updateTransaction(shared.copy(id = "1", timestamp = first - 9 * DAY)) }.isFailure).isTrue()
        assertThat(runCatching { app.budgets.setBudget(Budget("b", "food", tooLarge, "USD")) }.isFailure).isTrue()
        assertThat(runCatching { app.currencies.updateCurrency(app.currencies.getCurrencyByCode("USD")!!.copy(decimals = 9)) }.isFailure).isTrue()
        assertThat(backUp().flaws).isEmpty()
    }

    private fun wallet(id: String) = Wallet(id, id, BigDecimal.ZERO, createdAt = 1, updatedAt = 1)

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
