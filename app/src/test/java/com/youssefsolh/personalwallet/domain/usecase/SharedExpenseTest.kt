package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import com.youssefsolh.personalwallet.domain.util.PaymentPlanner
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.data.local.RoomDataMaintenance
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.sharing.FriendShares
import com.youssefsolh.personalwallet.domain.sharing.divideByShares
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.photosOf
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Bills that are shared with friends, on a real database. After each step the balances have to be what the history says. */
@RunWith(RobolectricTestRunner::class)
class SharedExpenseTest {

    private val room = RoomWallet()

    /** Cash starts with 100.00 and the bank with 1000.00. */
    @Before
    fun setUp() = runBlocking { room.setUp() }

    @After
    fun close() = room.close()

    private fun friends(vararg parts: Pair<String, String>) = Sharing.PaidByMe(parts.map { (name, amount) -> FriendPart(name, BigDecimal(amount)) })

    private val threeFriends = friends("Anna" to "15.00", "Ben" to "15.00", "Cem" to "15.00")

    private fun dinner(mine: String = "15.00", total: String = "60.00", from: String = "cash") =
        expense("dinner", mine, from).copy(sharedTotal = BigDecimal(total))

    private suspend fun pay(entered: Transaction = dinner(), sharing: Sharing? = threeFriends) =
        room.shared.save(null, entered, sharing).getOrThrow()

    private suspend fun change(entered: Transaction, sharing: Sharing?) = room.shared.save(room.stored("dinner"), entered, sharing)

    private suspend fun debts(): Map<String, PersonDebtWithPayments> = room.debts.getAll().first().associateBy { it.debt.person }

    private suspend fun open(): Map<String, String> = debts().mapValues { it.value.remaining.toPlainString() }

    private suspend fun paysBack(name: String, amount: String, wallet: String? = "bank") =
        room.people.addPayment(debts().getValue(name).debt.id, BigDecimal(amount), 2_000L, wallet).getOrThrow()

    /** What reports and budgets add up. */
    private suspend fun spent(): String = room.transactions.getIncomeAndExpensesBetween(0, Long.MAX_VALUE)
        .filter { it.categoryId !in SystemCategories.notInReports }.fold(BigDecimal.ZERO) { sum, entry -> sum + entry.amount }.toPlainString()

    private suspend fun history() = room.transactions.search(TransactionFilter()).first()

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as DomainException).error

    @Test
    fun `the wallet loses all of it, only the own part is spent, and everybody else owes theirs`() = runBlocking<Unit> {
        pay()
        room.assertBalances("cash" to "40.00")
        assertThat(spent()).isEqualTo("15.00")
        assertThat(open()).containsExactly("Anna", "15.00", "Ben", "15.00", "Cem", "15.00")
        assertThat(debts().values.map { it.debt.expenseId }.toSet()).containsExactly("dinner")
    }

    @Test
    fun `the bill of a credit card has all that was paid with it`() = runBlocking<Unit> {
        room.wallets.insertWallet(
            Wallet(id = "card", name = "Visa", balance = BigDecimal.ZERO, currency = "USD", kind = WalletKind.CARD, creditLimit = BigDecimal("1000"))
        )
        pay(dinner(from = "card"))
        assertThat(room.cards("card").first()!!.standing.owed).isEquivalentAccordingToCompareTo(BigDecimal("60"))
        assertThat(spent()).isEqualTo("15.00")
        room.assertBalances("card" to "-60.00")
    }

    @Test
    fun `when somebody else has paid no wallet changes`() = runBlocking<Unit> {
        pay(dinner().copy(fromWalletId = null, originalCurrency = "EUR"), Sharing.PaidBy("Ben"))
        room.assertBalances("cash" to "100.00", "bank" to "1000.00")
        assertThat(spent()).isEqualTo("15.00")
        val debt = debts().getValue("Ben").debt
        assertThat(debt.direction).isEqualTo(DebtDirection.BORROWED)
        assertThat(debt.currency).isEqualTo("EUR")
        assertThat(debt.transactionId).isNull()
        assertThat(room.stored("dinner").originalCurrency).isEqualTo("EUR")
    }

    @Test
    fun `paying back is no second expense`() = runBlocking<Unit> {
        pay(dinner().copy(fromWalletId = null, originalCurrency = "USD"), Sharing.PaidBy("Ben"))
        paysBack("Ben", "15.00")
        room.assertBalances("bank" to "985.00")
        assertThat(spent()).isEqualTo("15.00")
        assertThat(debts().getValue("Ben").isSettled).isTrue()
    }

    @Test
    fun `parts that are not the total are refused, and nothing is stored`() = runBlocking<Unit> {
        assertThat(room.shared.save(null, dinner(mine = "15.01"), threeFriends).isFailure).isTrue()
        assertThat(room.shared.save(null, dinner(), Sharing.PaidByMe(emptyList())).isFailure).isTrue()
        assertThat(room.shared.save(null, dinner(), null).isFailure).isTrue()
        assertThat(history()).isEmpty()
        room.assertBalances("cash" to "100.00")
    }

    @Test
    fun `an expense in no wallet is refused unless somebody else has paid`() = runBlocking<Unit> {
        assertThat(errorOf(room.add(expense("lost", "5.00").copy(fromWalletId = null)))).isEqualTo(DomainError.WALLET_NOT_FOUND)
    }

    @Test
    fun `another amount, another wallet and another friend change everything that belongs to it`() = runBlocking<Unit> {
        pay()
        val anna = debts().getValue("Anna").debt.id
        change(dinner(mine = "30.00", total = "90.00", from = "bank").copy(timestamp = 5_000L), friends("Anna" to "30.00", "Dora" to "30.00")).getOrThrow()
        room.assertBalances("cash" to "100.00", "bank" to "910.00")
        assertThat(open()).containsExactly("Anna", "30.00", "Dora", "30.00")
        assertThat(debts().getValue("Anna").debt.id).isEqualTo(anna)
        assertThat(history().map { it.timestamp }.toSet()).containsExactly(5_000L)
        assertThat(spent()).isEqualTo("30.00")
    }

    @Test
    fun `a wallet in another currency makes other debts`() = runBlocking<Unit> {
        room.addWallet("trip", "500.00", "EUR")
        pay()
        change(dinner(from = "trip"), threeFriends).getOrThrow()
        room.assertBalances("cash" to "100.00", "trip" to "440.00")
        assertThat(debts().values.map { it.debt.currency }.toSet()).containsExactly("EUR")
    }

    @Test
    fun `what was paid back is kept when the part changes, and a smaller part is refused`() = runBlocking<Unit> {
        pay()
        paysBack("Anna", "10.00")
        change(dinner(mine = "20.00"), friends("Anna" to "10.00", "Ben" to "15.00", "Cem" to "15.00")).getOrThrow()
        assertThat(debts().getValue("Anna").isSettled).isTrue()
        room.assertBalances("cash" to "40.00", "bank" to "1010.00")

        for (sharing in listOf(friends("Anna" to "9.00", "Ben" to "36.00"), friends("Ben" to "45.00"))) {
            assertThat(errorOf(change(dinner(), sharing))).isEqualTo(DomainError.SHARED_PART_PAID_BACK)
        }
        assertThat(errorOf(change(dinner().copy(fromWalletId = null, originalCurrency = "USD"), Sharing.PaidBy("Ben")))).isEqualTo(DomainError.SHARED_PART_PAID_BACK)
        room.assertBalances("cash" to "40.00", "bank" to "1010.00")
        assertThat(open()).containsExactly("Anna", "0.00", "Ben", "15.00", "Cem", "15.00")
    }

    @Test
    fun `an ordinary expense becomes a shared one and an ordinary one again`() = runBlocking<Unit> {
        room.add(expense("dinner", "60.00").copy(importId = "import")).getOrThrow()
        change(dinner().copy(importId = "import"), threeFriends).getOrThrow()
        // Undoing the import would leave the debts behind
        assertThat(room.stored("dinner").importId).isNull()
        room.assertBalances("cash" to "40.00")
        assertThat(spent()).isEqualTo("15.00")
        change(dinner(mine = "60.00").copy(sharedTotal = null), null).getOrThrow()
        room.assertBalances("cash" to "40.00")
        assertThat(spent()).isEqualTo("60.00")
        assertThat(debts()).isEmpty()
        assertThat(history().map { it.id }).containsExactly("dinner")
    }

    @Test
    fun `undoing puts back what was there before`() = runBlocking<Unit> {
        val first = pay()
        val before = history().map { it.id }.toSet()
        val changed = change(dinner(mine = "40.00", from = "bank"), friends("Anna" to "20.00")).getOrThrow()
        room.assertBalances("cash" to "100.00", "bank" to "940.00")
        room.shared.undo(changed).getOrThrow()
        room.assertBalances("cash" to "40.00", "bank" to "1000.00")
        assertThat(open()).containsExactly("Anna", "15.00", "Ben", "15.00", "Cem", "15.00")
        assertThat(history().map { it.id }.toSet()).isEqualTo(before)

        // The first message is still there, and nothing has changed since then
        room.shared.undo(first).getOrThrow()
        room.assertBalances("cash" to "100.00")
        assertThat(history()).isEmpty()
        assertThat(debts()).isEmpty()
    }

    @Test
    fun `undoing gives way to what was paid back since`() = runBlocking<Unit> {
        val saved = pay()
        paysBack("Anna", "5.00")
        assertThat(errorOf(room.shared.undo(saved))).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")
    }

    @Test
    fun `deleting takes debts and payments along, and undoing brings all of it back once`() = runBlocking<Unit> {
        pay()
        paysBack("Anna", "15.00")
        val deleted = room.shared.delete(room.stored("dinner")).getOrThrow()!!
        room.assertBalances("cash" to "100.00", "bank" to "1000.00")
        assertThat(history()).isEmpty()
        assertThat(debts()).isEmpty()
        repeat(2) { room.shared.undoDelete(deleted).getOrThrow() }
        room.assertBalances("cash" to "40.00", "bank" to "1015.00")
        assertThat(open()).containsExactly("Anna", "0.00", "Ben", "15.00", "Cem", "15.00")
    }

    /** What was lent is stored as it was, also where the list shows the bill as one row. */
    @Test
    fun `the lent transactions are back after undoing, and after a restart`() = runBlocking<Unit> {
        pay()
        paysBack("Ben", "5.00")
        val before = history().map { it.id }.toSet()
        assertThat(before).hasSize(5)
        val deleted = room.shared.delete(room.stored("dinner")).getOrThrow()!!
        repeat(2) { room.shared.undoDelete(deleted).getOrThrow() }
        assertThat(history().map { it.id }.toSet()).isEqualTo(before)
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")

        // After a restart nothing is known but what is stored
        room.shared.delete(room.stored("dinner")).getOrThrow()
        val shared = SharedExpenseUseCase(
            room.debts, room.transactions, room.currencies, room.categories, room.balances, room.add, room.update, room.delete, room.undoDelete, room.runner
        )
        val page = RecentlyDeletedUseCase(room.transactions, room.wallets, photosOf(), room.list, shared, room.runner)
        repeat(2) { page.putBack(setOf("dinner")).getOrThrow() }
        assertThat(history().map { it.id }.toSet()).isEqualTo(before)
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")
        assertThat(open()).containsExactly("Anna", "15.00", "Ben", "10.00", "Cem", "15.00")
        val row = room.list(TransactionFilter(walletId = "cash")).first().rows.single()
        assertThat(row.sharing!!.lentRows).hasSize(3)
    }

    @Test
    fun `nobody else may delete or change a shared expense or its debts`() = runBlocking<Unit> {
        pay()
        val stored = room.stored("dinner")
        assertThat(errorOf(room.delete(stored))).isEqualTo(DomainError.EXPENSE_IS_SHARED)
        assertThat(errorOf(room.update(stored, stored.copy(amount = BigDecimal.ONE)))).isEqualTo(DomainError.EXPENSE_IS_SHARED)
        assertThat(errorOf(room.people.delete(debts().getValue("Anna").debt.id))).isEqualTo(DomainError.EXPENSE_IS_SHARED)
        room.assertBalances("cash" to "40.00")
    }

    @Test
    fun `a friend's part that is never paid back becomes the user's own`() = runBlocking<Unit> {
        pay()
        paysBack("Anna", "5.00")
        room.shared.giveUp(debts().getValue("Anna").debt.id).getOrThrow()
        assertThat(spent()).isEqualTo("25.00")
        assertThat(open().getValue("Anna")).isEqualTo("0.00")
        room.shared.giveUp(debts().getValue("Ben").debt.id).getOrThrow()
        room.shared.giveUp(debts().getValue("Cem").debt.id).getOrThrow()
        assertThat(debts().keys).containsExactly("Anna")
        assertThat(spent()).isEqualTo("55.00")
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")
    }

    @Test
    fun `without anybody left it is an ordinary expense`() = runBlocking<Unit> {
        pay(dinner(mine = "45.00"), friends("Anna" to "15.00"))
        room.shared.giveUp(debts().getValue("Anna").debt.id).getOrThrow()
        val stored = room.stored("dinner")
        assertThat(stored.amount.toPlainString()).isEqualTo("60.00")
        assertThat(stored.sharedTotal).isNull()
        room.assertBalances("cash" to "40.00")
    }

    @Test
    fun `what does not have to be paid back was no expense`() = runBlocking<Unit> {
        pay(dinner().copy(fromWalletId = null, originalCurrency = "USD"), Sharing.PaidBy("Ben"))
        paysBack("Ben", "5.00")
        room.shared.giveUp(debts().getValue("Ben").debt.id).getOrThrow()
        assertThat(spent()).isEqualTo("5.00")
        assertThat(debts().getValue("Ben").isSettled).isTrue()
        room.assertBalances("bank" to "995.00")
    }

    @Test
    fun `categories stay in proportion when the part changes by itself`() = runBlocking<Unit> {
        val parts = listOf(TransactionPart("expense_food", BigDecimal("10.00")), TransactionPart("expense_transport", BigDecimal("5.00")))
        pay(dinner().copy(parts = parts))
        room.shared.giveUp(debts().getValue("Anna").debt.id).getOrThrow()
        assertThat(room.stored("dinner").parts.map { it.amount.toPlainString() }).containsExactly("20.00", "10.00").inOrder()
    }

    @Test
    fun `deleting the wallet leaves the debts as ordinary ones`() = runBlocking<Unit> {
        pay()
        val deleteWallet = DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner, room.debts)
        assertThat(deleteWallet.leavesDebts("cash")).isTrue()
        assertThat(deleteWallet.leavesDebts("bank")).isFalse()
        deleteWallet("cash").getOrThrow()
        assertThat(open()).hasSize(3)
        assertThat(debts().values.mapNotNull { it.debt.expenseId }).isEmpty()
        room.people.delete(debts().getValue("Anna").debt.id).getOrThrow()
        assertThat(open()).hasSize(2)
        room.assertBalances("bank" to "1000.00")
    }

    @Test
    fun `a list has one row for the bill, with all that has left the wallet`() = runBlocking<Unit> {
        pay()
        val list = room.list(TransactionFilter(walletId = "cash")).first()
        val row = list.rows.single()
        assertThat(row.id).isEqualTo("dinner")
        assertThat(row.amount.toPlainString()).isEqualTo("60.00")
        assertThat(row.sharing!!.debts).hasSize(3)
        assertThat(list.days.single().total!!.toPlainString()).isEqualTo("-60.00")
        assertThat(room.list.single("dinner").first()!!.amount.toPlainString()).isEqualTo("60.00")

        // In its category only the own part counts
        val inCategory = room.list(TransactionFilter(categoryIds = setOf("expense_food"))).first()
        assertThat(inCategory.rows.single().amount.toPlainString()).isEqualTo("15.00")
        assertThat(inCategory.days.single().total!!.toPlainString()).isEqualTo("-15.00")
    }

    @Test
    fun `at the bank it is one line`() = runBlocking<Unit> {
        pay()
        val compare = CompareBalanceUseCase(room.wallets, room.transactions, room.list, room.sum, room.add, room.runner, room.debts)
        compare.tick("dinner", isFound = true).getOrThrow()
        assertThat(history().all { it.isChecked }).isTrue()
        // Who has which part makes no difference to the bank, but what was paid does
        change(dinner(mine = "30.00").copy(isChecked = true), friends("Anna" to "30.00")).getOrThrow()
        assertThat(history().all { it.isChecked }).isTrue()
        change(dinner(mine = "31.00", total = "61.00").copy(isChecked = true), friends("Anna" to "30.00")).getOrThrow()
        assertThat(history().none { it.isChecked }).isTrue()
    }

    @Test
    fun `it comes back from the recently deleted ones with its debts, and goes for good with them`() = runBlocking<Unit> {
        pay()
        paysBack("Anna", "5.00")
        room.shared.delete(room.stored("dinner")).getOrThrow()
        val recentlyDeleted = RecentlyDeletedUseCase(
            room.transactions, room.wallets, photosOf(), room.list, room.shared, room.runner
        )
        val page = recentlyDeleted.observe(System.currentTimeMillis()).first()
        assertThat(page.entries.map { it.id }).containsExactly("dinner")
        assertThat(page.lostIds).isEmpty()
        assertThat(recentlyDeleted.putBack(setOf("dinner")).getOrThrow()).isEqualTo(0)
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")
        assertThat(open().getValue("Anna")).isEqualTo("10.00")

        room.shared.delete(room.stored("dinner")).getOrThrow()
        recentlyDeleted.deleteForGood(setOf("dinner")).getOrThrow()
        assertThat(room.transactions.search(TransactionFilter(deletedSince = 0L)).first()).isEmpty()
        assertThat(room.debts.getOfExpense("dinner", deleted = true)).isEmpty()
    }

    // What was set off against another debt

    /** Ben owes 15 of the user's dinner, and the user owes him 10. They settle up: 10 are set off, and he pays 5. */
    private suspend fun settleWithBen() {
        pay(dinner(mine = "45.00"), friends("Ben" to "15.00"))
        room.people.add(PersonDebt("taxi", "Ben", DebtDirection.BORROWED, BigDecimal("10.00"), "USD", date = 1_500L), walletId = null).getOrThrow()
        room.people.addPayments(PaymentPlanner.settlement(room.debts.getAll().first(), "USD").parts, 2_000L, "bank").getOrThrow()
        assertThat(room.debts.getAll().first().all { it.isSettled }).isTrue()
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")
    }

    private suspend fun openOfTaxi() = room.debts.getById("taxi")!!.remaining.toPlainString()

    private fun recentlyDeleted() = RecentlyDeletedUseCase(room.transactions, room.wallets, photosOf(), room.list, room.shared, room.runner)

    @Test
    fun `deleting a bill opens the debt it was set off against, and undoing closes it`() = runBlocking<Unit> {
        settleWithBen()
        val deleted = room.shared.delete(room.stored("dinner")).getOrThrow()!!
        assertThat(openOfTaxi()).isEqualTo("10.00")
        room.assertBalances("cash" to "100.00", "bank" to "1000.00")

        repeat(2) { room.shared.undoDelete(deleted).getOrThrow() }
        assertThat(room.debts.getAll().first().all { it.isSettled }).isTrue()
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")
    }

    @Test
    fun `a bill stays away once the other debt was paid in another way`() = runBlocking<Unit> {
        settleWithBen()
        val deleted = room.shared.delete(room.stored("dinner")).getOrThrow()!!
        room.people.addPayment("taxi", BigDecimal("0.01"), 3_000L, "bank").getOrThrow()
        assertThat(errorOf(room.shared.undoDelete(deleted))).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertThat(recentlyDeleted().putBack(setOf("dinner")).getOrThrow()).isEqualTo(1)
        assertThat(openOfTaxi()).isEqualTo("9.99")
        room.assertBalances("cash" to "100.00", "bank" to "999.99")
    }

    /** Ben's part of the dinner is set off against the user's part of a lunch that he has paid. */
    private suspend fun settleTwoBills() {
        pay(dinner(mine = "45.00"), friends("Ben" to "15.00"))
        val lunch = expense("lunch", "10.00").copy(sharedTotal = BigDecimal("20.00"), fromWalletId = null, originalCurrency = "USD")
        room.shared.save(null, lunch, Sharing.PaidBy("Ben")).getOrThrow()
        room.people.addPayments(PaymentPlanner.settlement(room.debts.getAll().first(), "USD").parts.filter { it.isSetOff }, 2_000L, null).getOrThrow()
    }

    private suspend fun openOf(billId: String) = room.shared.debtsOf(billId).associate { it.debt.person to it.remaining.toPlainString() }

    @Test
    fun `undoing a change of a bill closes again what was set off against another one`() = runBlocking<Unit> {
        settleTwoBills()
        val lunch = room.shared.delete(room.stored("lunch")).getOrThrow()!!
        // As long as the lunch is gone nothing was paid back of the dinner, so Ben can be taken out
        val changed = change(dinner(mine = "45.00"), friends("Anna" to "15.00")).getOrThrow()
        room.shared.undoDelete(lunch).getOrThrow()
        assertThat(openOf("lunch")).containsExactly("Ben", "10.00")

        room.shared.undo(changed).getOrThrow()
        assertThat(openOf("dinner")).containsExactly("Ben", "5.00")
        assertThat(openOf("lunch")).containsExactly("Ben", "0.00")
        room.assertBalances("cash" to "40.00")
    }

    @Test
    fun `undoing a change of a bill gives way when the other one was paid in another way`() = runBlocking<Unit> {
        settleTwoBills()
        val lunch = room.shared.delete(room.stored("lunch")).getOrThrow()!!
        val changed = change(dinner(mine = "45.00"), friends("Anna" to "15.00")).getOrThrow()
        room.shared.undoDelete(lunch).getOrThrow()
        room.people.addPayment(room.shared.debtsOf("lunch").single().debt.id, BigDecimal("10.00"), 3_000L, "bank").getOrThrow()

        assertThat(errorOf(room.shared.undo(changed))).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertThat(openOf("dinner")).containsExactly("Anna", "15.00")
        assertThat(openOf("lunch")).containsExactly("Ben", "0.00")
        room.assertBalances("cash" to "40.00", "bank" to "990.00")
    }

    @Test
    fun `a bill that is deleted for good leaves nothing that was set off`() = runBlocking<Unit> {
        settleWithBen()
        room.shared.delete(room.stored("dinner")).getOrThrow()
        recentlyDeleted().deleteForGood(setOf("dinner")).getOrThrow()
        assertThat(openOfTaxi()).isEqualTo("10.00")
        assertThat(rowsOf("debt_payments")).isEqualTo(0)
    }

    @Test
    fun `after thirty days nothing is left of a bill and what was set off with it`() = runBlocking<Unit> {
        settleWithBen()
        room.shared.delete(room.stored("dinner")).getOrThrow()
        RoomDataMaintenance(room.database).clearDeleted(System.currentTimeMillis() + 31L * 24 * 60 * 60 * 1000)
        assertThat(openOfTaxi()).isEqualTo("10.00")
        assertThat(rowsOf("debt_payments")).isEqualTo(0)
    }

    private fun rowsOf(table: String): Int =
        room.database.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun `deleting an ordinary debt or a payment opens the other side as well`() = runBlocking<Unit> {
        settleWithBen()
        val half = room.debts.getById("taxi")!!.payments.single()
        val deleted = room.people.deletePayment("taxi", half.id).getOrThrow()!!
        assertThat(room.debts.getAll().first().associate { it.debt.person + it.debt.direction to it.remaining.toPlainString() })
            .containsExactly("BenLENT", "10.00", "BenBORROWED", "10.00")
        repeat(2) { room.people.restorePayment(deleted).getOrThrow() }
        assertThat(room.debts.getAll().first().all { it.isSettled }).isTrue()

        room.people.delete("taxi").getOrThrow()
        assertThat(open()).containsExactly("Ben", "10.00")
        room.assertBalances("cash" to "40.00", "bank" to "1005.00")
    }

    @Test
    fun `several debts are set off in pairs that come to the same on both sides`() = runBlocking<Unit> {
        fun debt(id: String, direction: DebtDirection, amount: String) = PersonDebt(id, "Ben", direction, BigDecimal(amount), "USD", date = 1_000L)
        for ((id, direction, amount) in listOf(
            Triple("a", DebtDirection.LENT, "7.00"), Triple("b", DebtDirection.LENT, "8.00"), Triple("c", DebtDirection.BORROWED, "10.00"),
            Triple("d", DebtDirection.BORROWED, "2.00")
        )) room.people.add(debt(id, direction, amount), walletId = null).getOrThrow()
        val recorded = room.people.addPayments(PaymentPlanner.settlement(room.debts.getAll().first(), "USD").parts, 2_000L, null).getOrThrow()
        val pairs = recorded.filter { it.setOffId != null }.groupBy { it.setOffId }.values
        assertThat(pairs.all { it.size == 2 && it[0].amount.compareTo(it[1].amount) == 0 }).isTrue()
        assertThat(room.debts.getAll().first().all { it.isSettled }).isTrue()
        room.people.delete("c").getOrThrow()
        // 7 and 3 were set off against it, 2 against the other one, and 3 were paid
        assertThat(listOf("a", "b", "d").map { room.debts.getById(it)!!.remaining.toPlainString() }).containsExactly("7.00", "3.00", "0.00").inOrder()
    }

    // Other kinds of entries that become a shared expense, and the way back

    @Test
    fun `a transfer has its fee again after undoing`() = runBlocking<Unit> {
        room.add(transfer("dinner", "60.00"), fee = BigDecimal("2.00")).getOrThrow()
        room.assertBalances("cash" to "160.00", "bank" to "938.00")
        val saved = change(dinner(from = "bank"), threeFriends).getOrThrow()
        room.assertBalances("cash" to "100.00", "bank" to "940.00")
        room.shared.undo(saved).getOrThrow()
        room.assertBalances("cash" to "160.00", "bank" to "938.00")
        assertThat(room.transactions.findFeeOf("dinner")!!.amount.toPlainString()).isEqualTo("2.00")
    }

    @Test
    fun `a shared expense becomes a transfer with a fee, and a shared expense again`() = runBlocking<Unit> {
        pay()
        val saved = room.shared.save(room.stored("dinner"), transfer("dinner", "60.00", from = "cash", to = "bank"), null, fee = BigDecimal("1.50")).getOrThrow()
        room.assertBalances("cash" to "38.50", "bank" to "1060.00")
        assertThat(debts()).isEmpty()
        room.shared.undo(saved).getOrThrow()
        room.assertBalances("cash" to "40.00", "bank" to "1000.00")
        assertThat(room.transactions.findFeeOf("dinner")).isNull()
        assertThat(open()).hasSize(3)
    }

    @Test
    fun `all that hangs on an entry is there again after undoing`() = runBlocking<Unit> {
        room.debitCards.insert(DebitCard("visa", "bank", "Visa"))
        val parts = listOf(TransactionPart("expense_food", BigDecimal("40.00")), TransactionPart("expense_transport", BigDecimal("20.00"), "Taxi"))
        val before = expense("dinner", "60.00", from = "bank").copy(
            parts = parts, tags = listOf("Holiday"), debitCardId = "visa", importId = "import", isChecked = true
        )
        room.add(before).getOrThrow()
        val stored = room.stored("dinner")
        val mine = stored.copy(
            amount = BigDecimal("30.00"), sharedTotal = BigDecimal("60.00"),
            parts = listOf(parts[0].copy(amount = BigDecimal("20.00")), parts[1].copy(amount = BigDecimal("10.00")))
        )
        val saved = change(mine, friends("Ben" to "30.00")).getOrThrow()
        assertThat(room.stored("dinner").run { Triple(tags, debitCardId, isChecked) }).isEqualTo(Triple(listOf("Holiday"), "visa", true))
        room.shared.undo(saved).getOrThrow()
        assertThat(room.stored("dinner")).isEqualTo(stored)
        room.assertBalances("bank" to "940.00")
    }

    /** Whatever is done, in whatever order: the balances are the history, and a bill with its debts is what was paid. */
    @Test
    fun `any order of changes leaves everything in agreement`() = runBlocking<Unit> {
        val random = Random(20261226)
        val names = listOf("Anna", "Ben", "Cem", "Dora")
        repeat(250) { step ->
            val bills = history().filter { it.sharedTotal != null }
            val bill = bills.randomOrNull(random)
            val debt = debts(all = true).randomOrNull(random)
            when (random.nextInt(8)) {
                0, 1, 2 -> {
                    val existing = bill?.takeIf { random.nextBoolean() }
                    val total = BigDecimal(random.nextInt(10, 20_000)).movePointLeft(2)
                    val people = names.shuffled(random).take(random.nextInt(1, 4))
                    val divided = divideByShares(total, 2, random.nextInt(1, 3), people.map { FriendShares(it, random.nextInt(1, 4)) })
                    val base = expense(existing?.id ?: "bill $step", "1.00", listOf("cash", "bank").random(random), time = random.nextLong(1_000L, 9_000_000_000L))
                    val saved = if (random.nextInt(4) == 0) {
                        val entered = base.copy(amount = divided.mine, sharedTotal = total, fromWalletId = null, originalCurrency = "USD")
                        room.shared.save(existing, entered, Sharing.PaidBy(people.first()))
                    } else {
                        room.shared.save(existing, base.copy(amount = divided.mine, sharedTotal = total), Sharing.PaidByMe(divided.friends))
                    }
                    if (saved.isFailure) assertThat(errorOf(saved)).isEqualTo(DomainError.SHARED_PART_PAID_BACK)
                    if (saved.isSuccess && random.nextInt(3) == 0) room.shared.undo(saved.getOrThrow()).getOrThrow()
                }
                3 -> bill?.let {
                    val deleted = room.shared.delete(it).getOrThrow()!!
                    if (random.nextBoolean()) room.shared.undoDelete(deleted).getOrThrow()
                }
                4 -> debt?.takeIf { !it.isSettled }?.let { room.shared.giveUp(it.debt.id).getOrThrow() }
                5, 6 -> debt?.takeIf { !it.isSettled }?.let {
                    val part = it.remaining.multiply(BigDecimal(random.nextInt(1, 101))).movePointLeft(2).setScale(2, RoundingMode.UP)
                    room.people.addPayment(it.debt.id, part, 1L, listOf("cash", "bank", null).random(random)).getOrThrow()
                }
                else -> debt?.payments?.firstOrNull()?.let { room.people.deletePayment(debt.debt.id, it.id).getOrThrow() }
            }
            requireAgreement()
        }
        assertThat(history()).isNotEmpty()
    }

    private suspend fun debts(all: Boolean): List<PersonDebtWithPayments> = room.debts.getAll().first().filter { all || !it.isSettled }

    private suspend fun requireAgreement() {
        assertThat(CheckBalancesUseCase(room.wallets, room.transactions, room.runner)().getOrThrow()).isEmpty()
        val history = history().associateBy { it.id }
        val byBill = debts(all = true).groupBy { it.debt.expenseId }
        assertThat(history.keys).containsAtLeastElementsIn(byBill.keys)
        for (bill in history.values.filter { it.sharedTotal != null }) {
            val debts = byBill.getValue(bill.id)
            if (bill.fromWalletId == null) {
                assertThat(debts.single().debt.amount).isEquivalentAccordingToCompareTo(bill.amount)
            } else {
                val lent = debts.map { history.getValue(it.debt.transactionId!!) }
                assertThat(lent.map { it.amount.toDouble() }).isEqualTo(debts.map { it.debt.amount.toDouble() })
                assertThat(lent.map { it.fromWalletId }.toSet()).containsExactly(bill.fromWalletId)
                assertThat(lent.fold(bill.amount) { sum, part -> sum + part.amount }).isEquivalentAccordingToCompareTo(bill.sharedTotal)
            }
            assertThat(debts.all { it.paid <= it.debt.amount }).isTrue()
        }
        // Nothing was lent without a debt
        val lent = history.values.filter { it.categoryId == SystemCategories.DEBT_LENT }.map { it.id }
        assertThat(lent).containsExactlyElementsIn(byBill.values.flatten().mapNotNull { it.debt.transactionId })
    }
}
