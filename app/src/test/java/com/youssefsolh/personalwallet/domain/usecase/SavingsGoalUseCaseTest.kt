package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.isFinishedGoal
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class SavingsGoalUseCaseTest {

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val update = UpdateTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val deleteTransaction = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val deleteWallet = DeleteWalletUseCase(store.walletRepository, store.transactionRepository, store.debitCards, store.runner, store.personDebtRepository)
    private val check = CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner)
    private val goals = SavingsGoalUseCase(
        store.walletRepository, store.transactionRepository, store.recurringRepository, add, deleteWallet, updater, store.runner
    )

    private val holiday = GoalDetails(GoalLabel("🏖️", "Holiday"), currency = "USD", target = BigDecimal("1200.00"), date = 99L)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addCurrency("XXX", "0")
        everyday("cash", "1000.00")
        everyday("euros", "1000.00", "EUR")
    }

    private fun everyday(id: String, balance: String, currency: String = "USD") {
        store.wallets[id] =
            Wallet(id = id, name = id, balance = BigDecimal(balance), openingBalance = BigDecimal(balance), currency = currency)
    }

    private suspend fun newGoal(details: GoalDetails = holiday): String = goals.create(details).getOrThrow()

    private fun balance(id: String) = store.balanceOf(id)

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as? DomainException)?.error

    /** Every balance still follows from what is written about it. */
    private suspend fun assertBalancesAddUp() = assertThat(check().getOrThrow()).isEmpty()

    private suspend fun rule(id: String, to: String, from: String = "cash", isPaused: Boolean = false) =
        store.recurringRepository.insert(
            RecurringTransaction(
                id = id, amount = BigDecimal("100"), type = TransactionType.TRANSFER, description = "",
                categoryId = SystemCategories.TRANSFER, fromWalletId = from, toWalletId = to,
                frequency = RecurrenceFrequency.MONTHLY, startDate = 1L, isPaused = isPaused
            )
        )

    @Test
    fun `a new goal starts with what is already there`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("200.00")))

        with(store.wallets.getValue(id)) {
            assertThat(name).isEqualTo("🏖️ Holiday")
            assertThat(kind).isEqualTo(WalletKind.SAVINGS)
            assertThat(goalAmount).isEqualTo(BigDecimal("1200.00"))
            assertThat(goalDate).isEqualTo(99L)
            assertThat(balance).isEqualTo(BigDecimal("200.00"))
            assertThat(openingBalance).isEqualTo(BigDecimal("200.00"))
            assertThat(isInTotal).isTrue()
        }
        assertThat(store.transactions).isEmpty()
        assertBalancesAddUp()
        assertThat(goals.create(holiday.copy(target = BigDecimal.ZERO)).isFailure).isTrue()
    }

    @Test
    fun `money put aside is a transfer in the history of both`() = runTest {
        val id = newGoal()
        goals.putAside(id, "cash", BigDecimal("100.00")).getOrThrow()

        with(store.transactions.values.single()) {
            assertThat(type).isEqualTo(TransactionType.TRANSFER)
            assertThat(categoryId).isEqualTo(SystemCategories.TRANSFER)
            assertThat(fromWalletId).isEqualTo("cash")
            assertThat(toWalletId).isEqualTo(id)
            assertThat(destinationAmount).isEqualTo(BigDecimal("100.00"))
            assertThat(isDebt).isFalse()
        }
        assertThat(balance("cash")).isEqualTo(BigDecimal("900.00"))
        assertThat(balance(id).compareTo(BigDecimal("100"))).isEqualTo(0)

        goals.takeOut(id, "cash", BigDecimal("30.00")).getOrThrow()
        assertThat(balance("cash")).isEqualTo(BigDecimal("930.00"))
        assertThat(balance(id).compareTo(BigDecimal("70"))).isEqualTo(0)
        assertBalancesAddUp()
    }

    @Test
    fun `between currencies the saved rate counts, or what the user typed`() = runTest {
        val id = newGoal()
        goals.putAside(id, "euros", BigDecimal("50.00")).getOrThrow()
        assertThat(balance("euros")).isEqualTo(BigDecimal("950.00"))
        assertThat(balance(id).compareTo(BigDecimal("100"))).isEqualTo(0)

        goals.putAside(id, "euros", BigDecimal("50.00"), received = BigDecimal("98.00")).getOrThrow()
        assertThat(balance(id).compareTo(BigDecimal("198"))).isEqualTo(0)

        goals.takeOut(id, "euros", BigDecimal("98.00"), received = BigDecimal("48.50")).getOrThrow()
        assertThat(balance(id).compareTo(BigDecimal("100"))).isEqualTo(0)
        assertThat(balance("euros")).isEqualTo(BigDecimal("948.50"))

        // Within one currency there is only one amount
        goals.putAside(id, "cash", BigDecimal("10.00"), received = BigDecimal("999.00")).getOrThrow()
        assertThat(balance(id).compareTo(BigDecimal("110"))).isEqualTo(0)
        assertBalancesAddUp()
    }

    @Test
    fun `no more can be taken out than there is`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("50.00")))

        assertThat(errorOf(goals.takeOut(id, "cash", BigDecimal("50.01")))).isEqualTo(DomainError.MORE_THAN_IN_GOAL)
        assertThat(goals.takeOut(id, "cash", BigDecimal.ZERO).isFailure).isTrue()
        assertThat(goals.putAside(id, "cash", BigDecimal("-5")).isFailure).isTrue()
        assertThat(errorOf(goals.putAside(id, "nowhere", BigDecimal.ONE))).isEqualTo(DomainError.WALLET_NOT_FOUND)
        assertThat(errorOf(goals.putAside("nothing", "cash", BigDecimal.ONE))).isEqualTo(DomainError.GOAL_NOT_FOUND)
        // An everyday wallet is no goal
        assertThat(errorOf(goals.putAside("cash", "euros", BigDecimal.ONE))).isEqualTo(DomainError.GOAL_NOT_FOUND)
        assertThat(store.transactions).isEmpty()

        goals.takeOut(id, "cash", BigDecimal("50.00")).getOrThrow()
        assertThat(balance(id).signum()).isEqualTo(0)
    }

    @Test
    fun `income and spending never reach a goal`() = runTest {
        val id = newGoal()
        fun transaction(type: TransactionType, from: String?, to: String?) = Transaction(
            id = "t", amount = BigDecimal.TEN, type = type, description = "", categoryId = "expense_food", fromWalletId = from, toWalletId = to
        )
        assertThat(errorOf(add(transaction(TransactionType.EXPENSE, id, null)))).isEqualTo(DomainError.GOAL_TAKES_ONLY_TRANSFERS)
        assertThat(errorOf(add(transaction(TransactionType.INCOME, null, id)))).isEqualTo(DomainError.GOAL_TAKES_ONLY_TRANSFERS)

        // Nor by turning a transfer into something else
        goals.putAside(id, "cash", BigDecimal("10.00")).getOrThrow()
        goals.takeOut(id, "cash", BigDecimal("4.00")).getOrThrow()
        val out = store.transactions.values.last()
        val asExpense = out.copy(type = TransactionType.EXPENSE, toWalletId = null, categoryId = "expense_food", destinationAmount = null)
        assertThat(errorOf(update(out, asExpense))).isEqualTo(DomainError.GOAL_TAKES_ONLY_TRANSFERS)
        assertThat(balance(id).compareTo(BigDecimal("6"))).isEqualTo(0)
        assertBalancesAddUp()
    }

    @Test
    fun `finishing moves everything into the wallet and keeps the history`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("200.00")))
        goals.putAside(id, "cash", BigDecimal("1000.00")).getOrThrow()
        rule("into", to = id)
        rule("other", to = "euros")

        goals.finish(id, "cash").getOrThrow()

        assertThat(balance("cash").compareTo(BigDecimal("1200"))).isEqualTo(0)
        with(store.wallets.getValue(id)) {
            assertThat(balance.signum()).isEqualTo(0)
            assertThat(kind).isEqualTo(WalletKind.FINISHED_GOAL)
            assertThat(isFinishedGoal).isTrue()
            assertThat(isDeleted).isFalse()
            assertThat(goalAmount).isEqualTo(BigDecimal("1200.00"))
        }
        assertThat(store.transactions.values.count { it.fromWalletId == id || it.toWalletId == id }).isEqualTo(2)
        assertThat(store.recurring.getValue("into").isPaused).isTrue()
        assertThat(store.recurring.getValue("other").isPaused).isFalse()
        assertBalancesAddUp()
        // Closed is closed
        assertThat(errorOf(goals.putAside(id, "cash", BigDecimal.ONE))).isEqualTo(DomainError.GOAL_NOT_FOUND)
        assertThat(errorOf(goals.finish(id, "cash"))).isEqualTo(DomainError.GOAL_NOT_FOUND)
    }

    @Test
    fun `an empty goal is finished without a wallet`() = runTest {
        val id = newGoal()
        goals.finish(id, walletId = null).getOrThrow()
        assertThat(store.wallets.getValue(id).isFinishedGoal).isTrue()
        assertThat(store.transactions).isEmpty()
    }

    @Test
    fun `a finished goal can be opened again`() = runTest {
        val id = newGoal()
        goals.finish(id, walletId = null).getOrThrow()
        goals.reopen(id).getOrThrow()
        assertThat(store.wallets.getValue(id).kind).isEqualTo(WalletKind.SAVINGS)
        goals.putAside(id, "cash", BigDecimal.TEN).getOrThrow()
        assertBalancesAddUp()
    }

    @Test
    fun `money that comes back into a finished goal opens it`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("200.00")))
        goals.finish(id, "cash").getOrThrow()
        // The user deletes the last transfer in the history of the wallet
        deleteTransaction(store.transactions.values.single()).getOrThrow()

        assertThat(balance(id).compareTo(BigDecimal("200"))).isEqualTo(0)
        assertThat(store.wallets.getValue(id).isFinishedGoal).isFalse()
        goals.takeOut(id, "cash", BigDecimal("200.00")).getOrThrow()
        // Emptying it once more does not close it: nobody asked for that
        assertThat(store.wallets.getValue(id).isFinishedGoal).isFalse()
        assertBalancesAddUp()
    }

    @Test
    fun `money never disappears with a goal`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("340.00")))

        assertThat(errorOf(goals.delete(id, walletId = null))).isEqualTo(DomainError.GOAL_HOLDS_MONEY)
        assertThat(errorOf(goals.finish(id, walletId = null))).isEqualTo(DomainError.GOAL_HOLDS_MONEY)
        assertThat(errorOf(goals.delete(id, walletId = id))).isEqualTo(DomainError.GOAL_HOLDS_MONEY)
        assertThat(errorOf(deleteWallet(id))).isEqualTo(DomainError.GOAL_HOLDS_MONEY)
        assertThat(store.wallets.getValue(id).isDeleted).isFalse()
        assertThat(store.transactions).isEmpty()

        rule("into", to = id)
        rule("out", to = "cash", from = id)
        goals.delete(id, "euros").getOrThrow()

        assertThat(store.wallets.getValue(id).isDeleted).isTrue()
        assertThat(balance("euros")).isEqualTo(BigDecimal("1170.00"))
        assertThat(store.recurring.values.all { it.isPaused }).isTrue()
        assertBalancesAddUp()
    }

    @Test
    fun `an empty or a finished goal is deleted without a question`() = runTest {
        val empty = newGoal()
        val finished = newGoal(holiday.copy(alreadySaved = BigDecimal("10.00")))
        goals.finish(finished, "cash").getOrThrow()

        goals.delete(empty, walletId = null).getOrThrow()
        goals.delete(finished, walletId = null).getOrThrow()

        assertThat(store.wallets.getValue(empty).isDeleted).isTrue()
        assertThat(store.wallets.getValue(finished).isDeleted).isTrue()
        // What the wallet got stays in its history
        assertThat(store.transactions.values.single().isDeleted).isFalse()
        assertBalancesAddUp()
    }

    /** The app lets no goal go below zero, but a backup of an earlier version can have one. */
    private fun comesFromBackup(goalId: String, balance: String) {
        store.wallets[goalId] = store.wallets.getValue(goalId).copy(balance = BigDecimal(balance), openingBalance = BigDecimal(balance))
    }

    @Test
    fun `no change takes a goal below zero`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("10.00")))
        val into = goals.putAside(id, "cash", BigDecimal("100.00")).getOrThrow()
        val out = goals.takeOut(id, "cash", BigDecimal("40.00")).getOrThrow()
        suspend fun change(transaction: Transaction, amount: String) = update(transaction, transaction.copy(amount = BigDecimal(amount)))

        assertThat(errorOf(change(out, "110.01"))).isEqualTo(DomainError.MORE_THAN_IN_GOAL)
        assertThat(errorOf(change(into, "29.99"))).isEqualTo(DomainError.MORE_THAN_IN_GOAL)
        assertThat(errorOf(update(into, into.copy(toWalletId = "euros")))).isEqualTo(DomainError.MORE_THAN_IN_GOAL)
        assertThat(errorOf(deleteTransaction(into))).isEqualTo(DomainError.MORE_THAN_IN_GOAL)
        assertThat(errorOf(add(out.copy(id = "another", amount = BigDecimal("70.01"))))).isEqualTo(DomainError.MORE_THAN_IN_GOAL)
        goals.takeOut(id, "cash", BigDecimal("65.00")).getOrThrow()
        assertThat(errorOf(goals.edit(id, holiday.copy(alreadySaved = BigDecimal("4.99"))))).isEqualTo(DomainError.MORE_THAN_IN_GOAL)
        assertThat(balance(id).compareTo(BigDecimal("5"))).isEqualTo(0)

        // Down to nothing is fine
        change(out, "45.00").getOrThrow()
        assertThat(balance(id).signum()).isEqualTo(0)
        assertBalancesAddUp()
    }

    @Test
    fun `putting money aside changes nothing else about a goal that got its money back`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("50.00")))
        goals.finish(id, "cash").getOrThrow()
        deleteTransaction(store.transactions.values.single()).getOrThrow()
        val before = store.wallets.getValue(id)

        val transfer = goals.putAside(id, "cash", BigDecimal("20.00")).getOrThrow()
        deleteTransaction(transfer).getOrThrow()
        val after = store.wallets.getValue(id)
        assertThat(after.kind).isEqualTo(before.kind)
        assertThat(after.balance.compareTo(before.balance)).isEqualTo(0)
    }

    @Test
    fun `a goal below zero is made up for by the wallet`() = runTest {
        suspend fun belowZero(): String {
            val id = newGoal()
            comesFromBackup(id, "-80.00")
            return id
        }

        val same = belowZero()
        assertThat(errorOf(goals.delete(same, walletId = null))).isEqualTo(DomainError.GOAL_HOLDS_MONEY)
        goals.delete(same, "cash").getOrThrow()
        assertThat(balance("cash").compareTo(BigDecimal("920"))).isEqualTo(0)

        val other = belowZero()
        goals.finish(other, "euros").getOrThrow()
        assertThat(balance("euros").compareTo(BigDecimal("960"))).isEqualTo(0)
        assertThat(balance(other).signum()).isEqualTo(0)
        assertBalancesAddUp()
    }

    @Test
    fun `a goal that lacks less than a cent can still be closed`() = runTest {
        store.addCurrency("LBP", "89500")
        val pounds = holiday.copy(currency = "LBP", target = BigDecimal("5000000"), alreadySaved = BigDecimal("400"))
        for (close in listOf(goals::finish, goals::delete)) {
            val id = newGoal(pounds)
            comesFromBackup(id, "-400")

            close(id, "cash", null).getOrThrow()

            assertThat(balance(id).signum()).isEqualTo(0)
            assertThat(balance("cash").compareTo(BigDecimal("1000"))).isEqualTo(0)
        }
        assertBalancesAddUp()
    }

    @Test
    fun `nothing changes when a step fails half way`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("340.00")))
        rule("into", to = id)
        store.failWalletUpdateAfter = 3

        // The money has arrived by then, but the goal can't be marked as finished
        assertThat(goals.finish(id, "cash").isFailure).isTrue()

        assertThat(balance("cash")).isEqualTo(BigDecimal("1000.00"))
        assertThat(balance(id)).isEqualTo(BigDecimal("340.00"))
        assertThat(store.wallets.getValue(id).kind).isEqualTo(WalletKind.SAVINGS)
        assertThat(store.transactions).isEmpty()
        assertThat(store.recurring.getValue("into").isPaused).isFalse()
    }

    @Test
    fun `editing keeps the money and what was moved`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("100.00")))
        goals.putAside(id, "cash", BigDecimal("50.00")).getOrThrow()
        store.wallets[id] = store.wallets.getValue(id).copy(createdAt = 7L)

        goals.edit(id, holiday.copy(label = GoalLabel("🚗", "Car"))).getOrThrow()
        with(store.wallets.getValue(id)) {
            assertThat(name).isEqualTo("🚗 Car")
            assertThat(balance.compareTo(BigDecimal("150"))).isEqualTo(0)
            // The plan is the same, so it goes on counting from its start
            assertThat(createdAt).isEqualTo(7L)
        }

        // The amount at the start was wrong
        goals.edit(id, holiday.copy(alreadySaved = BigDecimal("80.00"))).getOrThrow()
        assertThat(balance(id).compareTo(BigDecimal("130"))).isEqualTo(0)
        assertThat(store.wallets.getValue(id).createdAt).isEqualTo(7L)
        assertBalancesAddUp()
    }

    @Test
    fun `another date or amount starts a new plan`() = runTest {
        for (change in listOf(holiday.copy(date = 100L), holiday.copy(date = null), holiday.copy(target = BigDecimal("900")))) {
            val id = newGoal()
            store.wallets[id] = store.wallets.getValue(id).copy(createdAt = 7L)
            goals.edit(id, change).getOrThrow()
            assertThat(store.wallets.getValue(id).createdAt).isGreaterThan(7L)
        }
        // 1200 and 1200.00 are the same amount
        val id = newGoal()
        store.wallets[id] = store.wallets.getValue(id).copy(createdAt = 7L)
        goals.edit(id, holiday.copy(target = BigDecimal("1200"))).getOrThrow()
        assertThat(store.wallets.getValue(id).createdAt).isEqualTo(7L)
    }

    @Test
    fun `the currency stays once something was moved`() = runTest {
        val id = newGoal(holiday.copy(alreadySaved = BigDecimal("5.00")))
        goals.edit(id, holiday.copy(currency = "EUR")).getOrThrow()
        assertThat(store.wallets.getValue(id).currency).isEqualTo("EUR")

        goals.putAside(id, "cash", BigDecimal("10.00")).getOrThrow()
        assertThat(errorOf(goals.edit(id, holiday))).isEqualTo(DomainError.WALLET_CURRENCY_LOCKED)
        assertThat(store.wallets.getValue(id).currency).isEqualTo("EUR")
    }
}
