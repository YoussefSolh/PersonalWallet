package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.data.remote.drive.DriveService
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** The repositories on a real database in memory, for what only its SQL can get wrong. */
@RunWith(RobolectricTestRunner::class)
class RoomDataTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WalletDatabase::class.java
    ).allowMainThreadQueries().build()

    private val session = MutableStateFlow<User?>(user("alex"))
    private val auth: AuthRepository = mockk()
    private val users = CurrentUserProvider(auth)
    private val runner = RoomTransactionRunner(database, users)
    private val times = object : BackupTimeStore {
        val restoredAt = MutableStateFlow<Long?>(null)
        override fun lastBackupTime(userId: String) = MutableStateFlow<Long?>(null)
        override suspend fun setLastBackupTime(userId: String, time: Long?) = Unit
        override fun restoreTime(userId: String) = restoredAt
        override suspend fun setRestoreTime(userId: String, time: Long?) { restoredAt.value = time }
        override suspend fun releaseAutoBackup() = Unit
    }

    private val wallets = WalletRepositoryImpl(database.walletDao(), users)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), users)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val budgets = BudgetRepositoryImpl(database.budgetDao(), users, runner)
    private val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), users)
    private val debts = PersonDebtRepositoryImpl(database.personDebtDao(), users, runner)
    private val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao()
    )
    private val backups = BackupRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(),
        userData, mockk<DriveService>(), mockk<AuthService>(), users, runner, times
    )

    private fun user(id: String) = User(id = id, email = "", displayName = null, photoUrl = null)

    private fun expense(id: String, description: String, time: Long) = Transaction(
        id = id, amount = BigDecimal("1.00"), type = TransactionType.EXPENSE, description = description,
        categoryId = "food", fromWalletId = "w", toWalletId = null, timestamp = time
    )

    @Before
    fun setup() = runBlocking {
        every { auth.getCurrentUser() } returns session
        coEvery { auth.getDeviceGuestId() } returns "guest_1"
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        currencies.insertCurrency(Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.9")))
        wallets.insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal("10.00"), currency = "USD"))
        Unit
    }

    @After
    fun close() = database.close()

    private suspend fun search(text: String, limit: Int? = null) =
        transactions.search(type = null, startDate = null, searchQuery = text, limit = limit).first().map { it.id }

    @Test
    fun `search takes the text as it is`() = runBlocking {
        listOf("50% off", "500 off", "a_b", "aXb", "C:\\temp", "Кофе", "Épicerie", "кофе с собой")
            .forEachIndexed { index, text -> transactions.insertTransaction(expense("t$index", text, 100L - index)) }

        assertThat(search("50%")).containsExactly("t0")
        assertThat(search("a_B")).containsExactly("t2")
        assertThat(search("\\")).containsExactly("t4")
        assertThat(search("OFF")).containsExactly("t0", "t1").inOrder()
        // Letters beyond A to Z: any case, newest first, and the limit counts matches
        assertThat(search("КОФЕ")).containsExactly("t5", "t7").inOrder()
        assertThat(search("кофе", limit = 1)).containsExactly("t5")
        assertThat(search("épi")).containsExactly("t6")
        val inWallet = transactions.getTransactionsByWalletFiltered("w", null, null, null, null, "КОФЕ", null).first()
        assertThat(inWallet.map { it.id }).containsExactly("t5", "t7")
        Unit
    }

    @Test
    fun `a currency stays while a budget or a debt is in it`() = runBlocking {
        budgets.setBudget(Budget(id = "b", categoryId = "food", amount = BigDecimal("5"), currency = "EUR"))
        assertThat(currencies.deleteCurrency("EUR").isFailure).isTrue()
        budgets.deleteBudget("b")
        debts.insertDebt(PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal("5"), "EUR", date = 1L))
        assertThat(currencies.deleteCurrency("EUR").isFailure).isTrue()
        debts.deleteDebt("d")
        assertThat(currencies.deleteCurrency("EUR").isSuccess).isTrue()
        assertThat(currencies.deleteCurrency("USD").isFailure).isTrue()
    }

    @Test
    fun `a restore can be undone, with everything that was there`() = runBlocking {
        transactions.insertTransaction(expense("t", "Lunch", 1L))
        budgets.setBudget(Budget(id = "b", categoryId = "food", amount = BigDecimal("5"), currency = "USD"))
        recurring.insert(
            RecurringTransaction(
                id = "r", amount = BigDecimal("2"), type = TransactionType.EXPENSE, description = "Bus", categoryId = "food",
                fromWalletId = "w", toWalletId = null, frequency = RecurrenceFrequency.DAILY, startDate = 1L
            )
        )
        debts.insertDebt(PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal("5"), "USD", date = 1L))
        debts.insertPayment(DebtPayment("p", "d", BigDecimal("2"), date = 2L))
        val before = backups.createBackup().getOrThrow()
        wallets.insertWallet(Wallet(id = "later", name = "Later", balance = BigDecimal.ONE, currency = "USD"))

        backups.restoreBackup(before).getOrThrow()

        val restored = backups.createBackup().getOrThrow()
        assertThat(restored.wallets.map { it.name }).containsExactly("Pocket")
        assertThat(restored.transactions.single().fromWalletId).isEqualTo(restored.wallets.single().id)
        assertThat(restored.budgets).hasSize(1)
        assertThat(restored.recurring.single().fromWalletId).isEqualTo(restored.wallets.single().id)
        assertThat(restored.debtPayments.single().debtId).isEqualTo(restored.personDebts.single().id)

        backups.undoRestore().getOrThrow()

        val undone = backups.createBackup().getOrThrow()
        assertThat(undone.wallets.map { it.id }).containsExactly("w", "later")
        assertThat(undone.transactions).isEqualTo(before.transactions)
        assertThat(undone.budgets).isEqualTo(before.budgets)
        assertThat(undone.recurring).isEqualTo(before.recurring)
        assertThat(undone.personDebts).isEqualTo(before.personDebts)
        assertThat(undone.debtPayments).isEqualTo(before.debtPayments)
        assertThat(times.restoredAt.value).isNull()
    }

    @Test
    fun `replaced data goes after a week, also without its account`() = runBlocking {
        val backup = backups.createBackup().getOrThrow()
        backups.restoreBackup(backup).getOrThrow()
        session.value = user("sam")

        backups.deleteExpiredReplacedData(System.currentTimeMillis())
        assertThat(userData.ownersStartingWith("replaced_by_restore:")).containsExactly("replaced_by_restore:alex")

        backups.deleteExpiredReplacedData(System.currentTimeMillis() + 8L * 24 * 60 * 60 * 1000)
        assertThat(userData.ownersStartingWith("replaced_by_restore:")).isEmpty()
        session.value = user("alex")
        assertThat(backups.createBackup().getOrThrow().wallets).hasSize(1)
    }

    @Test
    fun `a change belongs to whoever began it`() = runBlocking {
        runner.runInTransaction {
            session.value = null
            wallets.insertWallet(Wallet(id = "w2", name = "Second", balance = BigDecimal.ONE, currency = "USD"))
        }
        session.value = user("alex")
        assertThat(wallets.getWalletById("w2")).isNotNull()
        Unit
    }
}
