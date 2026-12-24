package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.RoomDataMaintenance
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.data.remote.drive.DriveService
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GoalDetails
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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

    private val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), users)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), users)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val budgets = BudgetRepositoryImpl(database.budgetDao(), users, runner)
    private val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), users)
    private val debts = PersonDebtRepositoryImpl(database.personDebtDao(), users, runner)
    private val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao()
    )
    private val backups = BackupRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(),
        userData, mockk<DriveService>(), mockk<AuthService>(), users, runner, times
    )

    private fun user(id: String) = User(id = id, email = "", displayName = null)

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
        transactions.search(TransactionFilter(text = text), limit).first().map { it.id }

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
        val inWallet = transactions.search(TransactionFilter(text = "КОФЕ", walletId = "w")).first()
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
    fun `a restore keeps goals, subcategories, periods and photos`() = runBlocking {
        val goal = Wallet(
            id = "g", name = "Holiday", balance = BigDecimal("40.00"), currency = "EUR", openingBalance = BigDecimal("40.00"),
            kind = WalletKind.SAVINGS, goalAmount = BigDecimal("900"), goalDate = 5L, isInTotal = false
        )
        wallets.insertWallet(goal)
        val categories = CategoryRepositoryImpl(database.categoryDao(), users)
        categories.insertCategory(Category("food", "Food", "🍎", "#FFFFFF", TransactionType.EXPENSE, isCustom = true))
        categories.insertCategory(Category("fruit", "Fruit", "🍐", "#FFFFFF", TransactionType.EXPENSE, isCustom = true, parentId = "food"))
        transactions.insertTransaction(expense("t", "Pears", 1L).copy(importId = "i", isChecked = true))
        budgets.setBudget(
            Budget("b", "food", BigDecimal("5"), "USD", period = BudgetPeriod.TWO_WEEKS, startDate = 3L, carriesOver = true)
        )
        recurring.insert(
            RecurringTransaction(
                id = "r", amount = BigDecimal("2"), type = TransactionType.EXPENSE, description = "Bus", categoryId = "food",
                fromWalletId = "w", toWalletId = null, frequency = RecurrenceFrequency.DAILY, startDate = 1L,
                endDate = 9L, asksFirst = true
            )
        )
        database.attachmentDao().insert(Attachment("a", "t", "photo.enc", "key", "sum", 7L, createdAt = 1L).toEntity("alex"))

        // Through the text of a file, as a real backup goes
        val backup = BackupFormat.decode(BackupFormat.encode(backups.createBackup().getOrThrow()))
        backups.restoreBackup(backup).getOrThrow()

        val restored = backups.createBackup().getOrThrow()
        val restoredGoal = restored.wallets.single { it.name == "Holiday" }
        assertThat(restoredGoal.copy(id = "g", currencySymbol = goal.currencySymbol, createdAt = goal.createdAt, updatedAt = goal.updatedAt))
            .isEqualTo(goal)
        val byName = restored.categories.filter { it.isCustom }.associateBy { it.name }
        assertThat(byName.getValue("Fruit").parentId).isEqualTo(byName.getValue("Food").id)
        val transaction = restored.transactions.single()
        assertThat(transaction.importId).isEqualTo("i")
        assertThat(transaction.isChecked).isTrue()
        with(restored.budgets.single()) {
            assertThat(listOf(period, startDate, carriesOver)).containsExactly(BudgetPeriod.TWO_WEEKS, 3L, true).inOrder()
        }
        with(restored.recurring.single()) { assertThat(listOf(endDate, asksFirst)).containsExactly(9L, true).inOrder() }
        with(restored.attachments.single()) {
            assertThat(recordId).isEqualTo(transaction.id)
            // The data that was replaced refers to the same file
            assertThat(fileName).isEqualTo("photo.enc")
        }
    }

    @Test
    fun `savings goals come back from a backup with their money, history and transfers`() = runBlocking {
        val updater = WalletBalanceUpdater(wallets, currencies)
        val add = AddTransactionUseCase(transactions, updater, runner)
        val goals = SavingsGoalUseCase(
            wallets, transactions, recurring, add, DeleteWalletUseCase(wallets, transactions, runner), updater, runner
        )
        val observe = ObserveGoalsUseCase(wallets, transactions, currencies)
        val check = CheckBalancesUseCase(wallets, transactions, runner)
        wallets.deleteWallet("w")
        CreateWalletUseCase(wallets)("Cash", BigDecimal("500.00"), "USD")
        val cash = wallets.getAllWallets().first().single().id
        val holiday = GoalDetails(
            GoalLabel("🏖️", "Holiday"), "EUR", BigDecimal("900.00"), date = System.currentTimeMillis() + 400L * 24 * 60 * 60 * 1000
        )
        val trip = goals.create(holiday.copy(alreadySaved = BigDecimal("25.50"))).getOrThrow()
        goals.putAside(trip, cash, BigDecimal("100.00")).getOrThrow()
        goals.takeOut(trip, cash, BigDecimal("9.00")).getOrThrow()
        val done = goals.create(GoalDetails(GoalLabel("🚲", "Bicycle"), "USD", BigDecimal("50.00"))).getOrThrow()
        goals.putAside(done, cash, BigDecimal("50.00")).getOrThrow()
        recurring.insert(
            RecurringTransaction(
                id = "r", amount = BigDecimal("10"), type = TransactionType.TRANSFER, description = "",
                categoryId = SystemCategories.TRANSFER, fromWalletId = cash, toWalletId = trip,
                frequency = RecurrenceFrequency.MONTHLY, startDate = 1L
            )
        )
        goals.finish(done, cash).getOrThrow()
        val before = observe().first()
        // Goals are data like wallets: an app that has only goals is not empty
        assertThat(wallets.getAllWallets().first()).hasSize(3)

        backups.restoreBackup(BackupFormat.decode(BackupFormat.encode(backups.createBackup().getOrThrow()))).getOrThrow()

        val after = observe().first()
        val open = after.open.single()
        assertThat(open.id).isNotEqualTo(trip)
        assertThat(open.symbol + open.name).isEqualTo("🏖️Holiday")
        assertThat(open.saved.compareTo(BigDecimal("106.50"))).isEqualTo(0)
        assertThat(open.target.compareTo(BigDecimal("900"))).isEqualTo(0)
        assertThat(open.plan).isEqualTo(before.open.single().plan)
        assertThat(after.putAside.compareTo(before.putAside)).isEqualTo(0)
        assertThat(after.finished.single().name).isEqualTo("Bicycle")
        assertThat(transactions.getTransactionsByWallet(after.finished.single().id).first()).hasSize(2)
        assertThat(recurring.getAll().first().single().toWalletId).isEqualTo(open.id)
        assertThat(check().getOrThrow()).isEmpty()
    }

    @Test
    fun `a wallet from an older backup gets its starting balance`() = runBlocking {
        val old = BackupData(
            wallets = listOf(Wallet(id = "x", name = "Old", balance = BigDecimal("7.50"), currency = "USD")),
            transactions = listOf(
                expense("t1", "Tea", 1L).copy(fromWalletId = "x", amount = BigDecimal("2.50")),
                expense("t2", "Gone", 2L).copy(fromWalletId = "x", amount = BigDecimal("4"), isDeleted = true)
            ),
            categories = emptyList(),
            version = "3"
        )

        backups.restoreBackup(old).getOrThrow()

        assertThat(wallets.getAllWallets().first().single().openingBalance).isEqualTo(BigDecimal("10.00"))
        assertThat(CheckBalancesUseCase(wallets, transactions, runner)().getOrThrow()).isEmpty()
    }

    @Test
    fun `tidying up removes what was deleted long ago, with its photos`() = runBlocking {
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        transactions.insertTransaction(expense("old", "x", 1L).copy(isDeleted = true, updatedAt = now - 31 * day))
        transactions.insertTransaction(expense("new", "x", 1L).copy(isDeleted = true, updatedAt = now - 29 * day))
        transactions.insertTransaction(expense("kept", "x", 1L).copy(updatedAt = now - 99 * day))
        listOf("old", "new", "kept").forEach {
            database.attachmentDao().insert(Attachment("photo of $it", it, it, "key", "sum", 1L, createdAt = now - 31 * day).toEntity("alex"))
        }

        assertThat(RoomDataMaintenance(database).tidyUp(now)).isTrue()

        assertThat(database.attachmentDao().getAllFileNames()).containsExactly("new", "kept")
        assertThat(transactions.getAllTransactions().first().map { it.id }).containsExactly("kept")
        Unit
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
