package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.testutil.noDebts
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomDataMaintenance
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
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
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GoalDetails
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import io.mockk.coEvery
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

    private val owner: DataOwner = mockk()
    private val runner = RoomTransactionRunner(database, owner)
    private val times = object : BackupTimeStore {
        private val restoredAtOf = mutableMapOf<String, MutableStateFlow<Long?>>()
        val restoredAt get() = restoreTime("alex")
        override fun lastBackupTime(userId: String) = MutableStateFlow<Long?>(null)
        override suspend fun setLastBackupTime(userId: String, time: Long?) = Unit
        override fun restoreTime(userId: String) = restoredAtOf.getOrPut(userId) { MutableStateFlow(null) }
        override suspend fun setRestoreTime(userId: String, time: Long?) { restoreTime(userId).value = time }
        override suspend fun releaseAutoBackup() = Unit
    }

    private val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val budgets = BudgetRepositoryImpl(database.budgetDao(), owner, runner)
    private val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), owner)
    private val debts = PersonDebtRepositoryImpl(database.personDebtDao(), owner, runner)
    private val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), database.ownerDao()
    )
    private val backups = BackupRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(),
        userData, mockk(), mockk(), owner, runner, times, FakeReminderStore()
    )

    private fun expense(id: String, description: String, time: Long) = Transaction(
        id = id, amount = BigDecimal("1.00"), type = TransactionType.EXPENSE, description = description,
        categoryId = "food", fromWalletId = "w", toWalletId = null, timestamp = time
    )

    @Before
    fun setup() = runBlocking {
        coEvery { owner.id() } returns "alex"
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
    fun `a transaction that was deleted counts nowhere`() = runBlocking {
        val kept = expense("kept", "", 10L)
        transactions.insertTransaction(kept)
        transactions.insertTransaction(expense("gone", "", 20L).copy(isDeleted = true))
        assertThat(transactions.getTransactionById("gone")).isNull()
        // For the check of the balances, the goals, the reports and the budgets
        assertThat(transactions.getAllTransactions().first().map { it.id }).containsExactly("kept")
        assertThat(transactions.getTransactionsByWallet("w").first().map { it.id }).containsExactly("kept")
        assertThat(transactions.getIncomeAndExpensesBetween(0L, 30L).map { it.timestamp }).containsExactly(10L)

        // A wallet without any can get another currency
        assertThat(transactions.hasTransactions("w")).isTrue()
        transactions.updateTransaction(kept.copy(isDeleted = true))
        assertThat(transactions.hasTransactions("w")).isFalse()
    }

    @Test
    fun `a currency stays while a wallet, a budget or a debt is in it`() = runBlocking {
        budgets.setBudget(Budget(id = "b", categoryId = "food", amount = BigDecimal("5"), currency = "EUR"))
        assertThat(currencies.deleteCurrency("EUR").isFailure).isTrue()
        budgets.deleteBudget("b")
        debts.insertDebt(PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal("5"), "EUR", date = 1L))
        assertThat(currencies.deleteCurrency("EUR").isFailure).isTrue()
        debts.deleteDebt("d")
        wallets.insertWallet(Wallet(id = "trip", name = "Trip", balance = BigDecimal("3.00"), currency = "EUR"))
        assertThat(currencies.deleteCurrency("EUR").isFailure).isTrue()
        wallets.deleteWallet("trip")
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

    private fun backupWith(wallet: String) = BackupData(
        wallets = listOf(Wallet(id = "x", name = wallet, balance = BigDecimal.ONE, currency = "USD", openingBalance = BigDecimal.ONE)),
        transactions = emptyList(),
        categories = emptyList()
    )

    private suspend fun walletNames() = wallets.getAllWallets().first().map { it.name }

    @Test
    fun `several restores are undone one after the other, back to what was there at first`() = runBlocking {
        transactions.insertTransaction(expense("t", "Lunch", 1L))
        budgets.setBudget(Budget(id = "b", categoryId = "food", amount = BigDecimal("5"), currency = "USD"))
        val before = backups.createBackup().getOrThrow()

        backups.restoreBackup(backupWith("The wrong backup")).getOrThrow()
        backups.restoreBackup(backupWith("Another wrong backup")).getOrThrow()
        assertThat(walletNames()).containsExactly("Another wrong backup")

        backups.undoRestore().getOrThrow()
        assertThat(walletNames()).containsExactly("The wrong backup")
        assertThat(times.restoredAt.value).isNotNull()

        backups.undoRestore().getOrThrow()
        assertThat(backups.createBackup().getOrThrow().copy(timestamp = before.timestamp)).isEqualTo(before)
        assertThat(times.restoredAt.value).isNull()
        assertThat((backups.undoRestore().exceptionOrNull() as DomainException).error).isEqualTo(DomainError.NOTHING_TO_UNDO)
        assertThat(walletNames()).containsExactly("Pocket")
        Unit
    }

    @Test
    fun `what was deleted before a restore does not come back into the restored data`() = runBlocking {
        val balances = WalletBalanceUpdater(wallets, currencies)
        transactions.insertTransaction(expense("t", "Lunch", 1L))
        val deleted = DeleteTransactionUseCase(transactions, balances, runner)(expense("t", "Lunch", 1L)).getOrThrow()!!
        backups.restoreBackup(backupWith("Restored")).getOrThrow()

        val undone = UndoDeleteTransactionUseCase(transactions, balances, runner)(deleted)

        assertThat((undone.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertThat(transactions.getAllTransactions().first()).isEmpty()
    }

    @Test
    fun `a restore into an app that was emptied by hand can bring back what the one before has replaced`() = runBlocking {
        backups.restoreBackup(backupWith("The wrong backup")).getOrThrow()
        val restoredAt = times.restoredAt.value
        wallets.deleteWallet(wallets.getAllWallets().first().single().id)
        backups.restoreBackup(backupWith("The right backup")).getOrThrow()

        assertThat(times.restoredAt.value).isEqualTo(restoredAt)
        backups.undoRestore().getOrThrow()
        assertThat(walletNames()).containsExactly("Pocket")
        Unit
    }

    @Test
    fun `a restore that was cut off has nothing to undo, and does not undo the one before it`() = runBlocking {
        backups.restoreBackup(backupWith("Restored")).getOrThrow()
        val restoredAt = times.restoredAt.value
        // The process ended after the time of the next one was noted, and before it has replaced anything
        times.setRestoreTime("alex", restoredAt!! + 1_000)
        times.setRestoreTime(UserDataRepository.REPLACED_PREFIX + "alex", restoredAt)

        val undone = backups.undoRestore()

        assertThat((undone.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.NOTHING_TO_UNDO)
        assertThat(walletNames()).containsExactly("Restored")
        // From now on it is the one before that is offered, with its own time
        assertThat(times.restoredAt.value).isEqualTo(restoredAt)
        backups.undoRestore().getOrThrow()
        assertThat(walletNames()).containsExactly("Pocket")
        assertThat(times.restoredAt.value).isNull()
    }

    @Test
    fun `what several restores have replaced goes after a week each`() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        backups.restoreBackup(backupWith("First")).getOrThrow()
        times.setRestoreTime("alex", 100 * day)
        backups.restoreBackup(backupWith("Second")).getOrThrow()
        times.setRestoreTime("alex", 105 * day)

        // Of the two only the first one is older than a week
        backups.deleteExpiredReplacedData(now = 108 * day)
        backups.undoRestore().getOrThrow()
        assertThat(walletNames()).containsExactly("First")
        assertThat(times.restoredAt.value).isNull()
        assertThat(userData.lastChanges().keys).containsExactly("alex")

        // The clock was wrong for the last one. What is older stays with it, or nobody could get at it
        times.setRestoreTime("alex", null)
        backups.restoreBackup(backupWith("Third")).getOrThrow()
        times.setRestoreTime("alex", 200 * day)
        backups.restoreBackup(backupWith("Fourth")).getOrThrow()
        times.setRestoreTime("alex", 10 * day)
        backups.deleteExpiredReplacedData(now = 201 * day)
        backups.undoRestore().getOrThrow()
        backups.undoRestore().getOrThrow()
        assertThat(walletNames()).containsExactly("First")
        Unit
    }

    @Test
    fun `a restore keeps goals, subcategories, periods and photos`() = runBlocking {
        val goal = Wallet(
            id = "g", name = "Holiday", balance = BigDecimal("40.00"), currency = "EUR", openingBalance = BigDecimal("40.00"),
            kind = WalletKind.SAVINGS, goalAmount = BigDecimal("900"), goalDate = 5L, isInTotal = false
        )
        wallets.insertWallet(goal)
        val categories = CategoryRepositoryImpl(database.categoryDao(), owner)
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
        val add = AddTransactionUseCase(transactions, updater, runner, FakeDebitCards())
        val goals = SavingsGoalUseCase(
            wallets, transactions, recurring, add, DeleteWalletUseCase(wallets, transactions, DebitCardRepositoryImpl(database.debitCardDao(), owner), runner, noDebts()), updater, runner
        )
        val observe = ObserveGoalsUseCase(wallets, transactions, currencies, GetPeriodsUseCase(FakePeriodSettings()))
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
    fun `tidying up keeps no name and no amount of wallets and categories that were deleted long ago`() = runBlocking {
        val now = System.currentTimeMillis()
        fun daysAgo(days: Int) = now - days * 24L * 60 * 60 * 1000
        val categories = CategoryRepositoryImpl(database.categoryDao(), owner)
        for ((id, days) in listOf("old" to 31, "new" to 29)) {
            wallets.insertWallet(Wallet(id = id, name = "Wallet $id", balance = BigDecimal("12.00"), openingBalance = BigDecimal("5"), currency = "USD"))
            database.walletDao().deleteWallet(id, "alex", timestamp = daysAgo(days))
        }
        for ((id, days) in listOf("unused" to 31, "used" to 31, "just deleted" to 29)) {
            categories.insertCategory(Category(id, "Category $id", "🍎", "#FFFFFF", TransactionType.EXPENSE, isCustom = true))
            database.categoryDao().deleteCategory(id, "alex", timestamp = daysAgo(days))
        }
        transactions.insertTransaction(expense("t", "Tea", 1L).copy(categoryId = "used"))

        // This is done at every start of the app, not only when the data is checked
        RoomDataMaintenance(database).clearDeleted(now)

        val left = database.openHelper.writableDatabase.query("SELECT id, name, balance, openingBalance FROM wallets WHERE isDeleted = 1 ORDER BY id")
            .use { rows -> buildList { while (rows.moveToNext()) add(List(4) { rows.getString(it) }) } }
        assertThat(left).containsExactly(listOf("new", "Wallet new", "12.00", "5"), listOf("old", "", "0", "0")).inOrder()
        assertThat(wallets.getAllWallets().first().map { it.name }).containsExactly("Pocket")
        // The history still needs the name of one of them
        assertThat(categories.getAllCategoriesIncludingDeleted().first().map { it.id }).containsExactly("used", "just deleted")
        // An import that brought both wallets can still be undone
        assertThat(database.importDao().countWallets("alex", listOf("old", "new"))).isEqualTo(2)
    }

    /** Goes by the columns that the table has, so that one that is new is not forgotten. */
    @Test
    fun `nothing about a wallet stays that was deleted long ago, also where a part was emptied before`() = runBlocking {
        val now = System.currentTimeMillis()
        val db = database.openHelper.writableDatabase
        class Column(val name: String, val isNumber: Boolean, val mayBeNull: Boolean)
        val columns = db.query("PRAGMA table_info(wallets)").use { rows ->
            buildList { while (rows.moveToNext()) add(Column(rows.getString(1), rows.getString(2) == "INTEGER", rows.getInt(3) == 0)) }
        }.filter { it.name !in setOf("id", "userId", "currency", "createdAt", "updatedAt", "isDeleted") }
        assertThat(columns.map { it.name }).containsAtLeast("name", "creditLimit", "openingOnBill")

        // One with something in every column, and for every column one that has only this left
        val ids = columns.map { it.name } + "everything"
        for (id in ids + "alive" + "just deleted") {
            wallets.insertWallet(Wallet(id = id, name = "", balance = BigDecimal.ZERO, currency = "USD"))
            columns.filter { id !in ids || id == "everything" || id == it.name }
                .forEach { db.execSQL("UPDATE wallets SET ${it.name} = ${if (it.isNumber) "0" else "'MINE'"} WHERE id = '$id'") }
        }
        val month = 31L * 24 * 60 * 60 * 1000
        db.execSQL("UPDATE wallets SET isDeleted = 1, updatedAt = ${now - month} WHERE id NOT IN ('alive', 'just deleted', 'w')")
        db.execSQL("UPDATE wallets SET isDeleted = 1, updatedAt = $now WHERE id = 'just deleted'")
        fun contents(id: String): Map<String, String?> = db.query("SELECT ${columns.joinToString { it.name }} FROM wallets WHERE id = '$id'")
            .use { row -> row.moveToFirst(); columns.indices.associate { columns[it].name to row.getString(it) } }
        val before = listOf("alive", "just deleted").map(::contents)
        fun whatStays() = db.query("SELECT currency, createdAt, updatedAt FROM wallets WHERE id = 'everything'")
            .use { row -> row.moveToFirst(); List(3) { row.getString(it) } }
        val stays = whatStays()

        RoomDataMaintenance(database).clearDeleted(now)

        // What a wallet has that nobody has said anything about
        val empty = columns.associate {
            it.name to when {
                it.mayBeNull -> null
                it.name in setOf("balance", "openingBalance") -> "0"
                it.name == "kind" -> WalletKind.NORMAL.name
                it.isNumber -> "1"
                else -> ""
            }
        }
        for (id in ids) assertWithMessage("Only $id was left").that(contents(id)).isEqualTo(empty)
        assertThat(listOf("alive", "just deleted").map(::contents)).isEqualTo(before)
        // The export, the reminder to make a backup and the search for the last change need these, and the privacy texts name them
        assertThat(whatStays()).isEqualTo(stays)
    }

    @Test
    fun `replaced data goes after a week, and only that`() = runBlocking {
        val backup = backups.createBackup().getOrThrow()
        backups.restoreBackup(backup).getOrThrow()

        backups.deleteExpiredReplacedData(System.currentTimeMillis())
        assertThat(userData.lastChanges().keys).containsExactly("alex", "replaced_by_restore:alex")

        backups.deleteExpiredReplacedData(System.currentTimeMillis() + 8L * 24 * 60 * 60 * 1000)
        assertThat(userData.lastChanges().keys).containsExactly("alex")
        assertThat(backups.createBackup().getOrThrow().wallets).hasSize(1)
    }

    @Test
    fun `data of another account can be saved and deleted without touching the owner's`() = runBlocking {
        database.walletDao().insertWallet(Wallet(id = "s", name = "Sam's", balance = BigDecimal("3"), currency = "EUR", updatedAt = 7L).toEntity("sam"))
        database.transactionDao().insertTransaction(expense("st", "Tea", 1L).copy(fromWalletId = "s", updatedAt = 8L).toEntity("sam"))
        // Not an account: what a restore replaced
        database.walletDao().insertWallet(Wallet(id = "r", name = "Old", balance = BigDecimal.ONE, currency = "USD").toEntity("replaced_by_restore:sam"))

        val other = backups.otherAccounts().single()
        assertThat(listOf(other.owner, other.walletCount, other.lastChange)).containsExactly("sam", 1, 8L).inOrder()
        val saved = backups.createBackupOf("sam").getOrThrow()
        assertThat(saved.wallets.map { it.id }).containsExactly("s")
        assertThat(saved.transactions.map { it.id }).containsExactly("st")

        backups.deleteDataOf("sam").getOrThrow()

        assertThat(backups.otherAccounts()).isEmpty()
        assertThat(userData.lastChanges().keys).containsExactly("alex")
        assertThat(backups.deleteDataOf("alex").isFailure).isTrue()
        assertThat(wallets.getAllWallets().first()).hasSize(1)
    }

    @Test
    fun `deleting everything leaves nothing of anyone`() = runBlocking {
        transactions.insertTransaction(expense("t", "Lunch", 1L))
        database.walletDao().insertWallet(Wallet(id = "s", name = "Sam's", balance = BigDecimal.ONE, currency = "USD").toEntity("sam"))
        database.attachmentDao().insert(Attachment("a", "gone", "photo.enc", "key", "sum", 7L, createdAt = 1L).toEntity("nobody else"))
        val food = Category("food", "Food", "🍎", "#FFFFFF", TransactionType.EXPENSE, isDefault = true)
        database.categoryDao().insertCategory(food.toEntity("default"))

        runner.runInTransaction { userData.deleteEverything() }

        assertThat(userData.lastChanges()).isEmpty()
        assertThat(currencies.getAllCurrencies().first()).isEmpty()
        // The built-in categories are part of the app
        assertThat(database.categoryDao().getCategoryById("alex", "food")).isNotNull()
        Unit
    }

    @Test
    fun `restoring into an app that was not set up brings the currencies along`() = runBlocking {
        runner.runInTransaction { userData.deleteEverything() }
        val backup = BackupData(
            wallets = listOf(Wallet(id = "x", name = "Cash", balance = BigDecimal("5.000"), currency = "KWD")),
            transactions = emptyList(),
            categories = emptyList(),
            currencies = listOf(
                Currency(code = "USD", name = "US Dollar", symbol = "$", exchangeRateToDefault = BigDecimal("3.25")),
                Currency(code = "KWD", name = "Kuwaiti Dinar", symbol = "KD", isDefault = true)
            ),
            // From before a backup said how many decimals a currency has
            version = "3"
        )

        backups.restoreBackup(backup).getOrThrow()

        val default = currencies.getDefaultCurrencySync()
        assertThat(default?.code).isEqualTo("KWD")
        assertThat(default?.decimals).isEqualTo(3)
        assertThat(currencies.getCurrencyByCode("USD")?.exchangeRateToDefault).isEquivalentAccordingToCompareTo(BigDecimal("3.25"))
        assertThat(wallets.getAllWallets().first().single().currencySymbol).isEqualTo("KD")
        // There was nothing to bring back
        assertThat(times.restoredAt.value).isNull()
    }

    /** As the first version of the app wrote it: without the format, the US dollar and other usual values. */
    private val firstBackup = """
        {
            "wallets": [
                {"id": "x1", "name": "Bank", "balance": "70.00", "createdAt": 1, "updatedAt": 2},
                {"id": "x2", "name": "Cash", "balance": "5", "createdAt": 1, "updatedAt": 2},
                {"id": "x3", "name": "Trip", "balance": "30.00", "currency": "EUR", "createdAt": 1, "updatedAt": 2}
            ],
            "transactions": [
                {"id": "t1", "amount": "20.00", "type": "EXPENSE", "description": "Tea", "categoryId": "tea",
                 "fromWalletId": "x1", "toWalletId": null, "timestamp": 3, "createdAt": 3, "updatedAt": 3},
                {"id": "t2", "amount": "10.00", "type": "TRANSFER", "description": "Trip", "categoryId": "transfer",
                 "fromWalletId": "x1", "toWalletId": "x3", "isDebt": true, "timestamp": 4, "createdAt": 4, "updatedAt": 4}
            ],
            "categories": [
                {"id": "tea", "name": "Tea", "icon": "T", "color": "#000000", "type": "EXPENSE", "isCustom": true, "createdAt": 1, "updatedAt": 1}
            ],
            "timestamp": 5
        }
    """

    @Test
    fun `a backup of the first version brings all it knew into a new app`() = runBlocking {
        runner.runInTransaction { userData.deleteEverything() }

        backups.restoreBackup(BackupFormat.decode(firstBackup)).getOrThrow()

        // It did not store starting balances, but they have to add up
        val restored = wallets.getAllWallets().first().associateBy { it.name }
        assertThat(restored.mapValues { it.value.openingBalance.toPlainString() })
            .containsExactly("Bank", "100.00", "Cash", "5", "Trip", "30.00")
        assertThat(CheckBalancesUseCase(wallets, transactions, runner)().getOrThrow()).isEmpty()
        // Nor currencies. Most wallets are in dollars; at what rate the euro was, nobody knows
        assertThat(currencies.getAllCurrencies().first().associate { it.code to it.exchangeRateToDefault.signum() })
            .containsExactly("USD", 1, "EUR", 0)
        assertThat(currencies.getDefaultCurrencySync()?.code).isEqualTo("USD")
        assertThat(restored.getValue("Trip").currencySymbol).isEqualTo("€")
        // So nobody can say how many euros the ten dollars were. Ten they were not
        val trip = transactions.getAllTransactions().first().single { it.type == TransactionType.TRANSFER }
        assertThat(trip.originalCurrency).isEqualTo("USD")
        assertThat(trip.destinationAmount).isEquivalentAccordingToCompareTo(BigDecimal.ZERO)

        // A wallet can be used without a rate
        val add = AddTransactionUseCase(transactions, WalletBalanceUpdater(wallets, currencies), runner, FakeDebitCards())
        add(expense("new", "Ice cream", 9L).copy(fromWalletId = restored.getValue("Trip").id)).getOrThrow()
        assertThat(wallets.getWalletById(restored.getValue("Trip").id)?.balance).isEqualTo(BigDecimal("29.00"))
    }

    @Test
    fun `a restore brings the rate of a currency that had none here`() = runBlocking {
        currencies.insertCurrency(Currency("LBP", "Lebanese Pound", "LL", exchangeRateToDefault = BigDecimal.ZERO))
        val backup = backupWith("Pounds").copy(
            currencies = listOf(
                Currency("EUR", "Euro", "€", isDefault = true),
                Currency("USD", "US Dollar", "$", exchangeRateToDefault = BigDecimal("1.25")),
                Currency("LBP", "Lebanese Pound", "L.L.", exchangeRateToDefault = BigDecimal("100000"), isManualRate = true)
            )
        )

        backups.restoreBackup(backup).getOrThrow()

        val pound = currencies.getCurrencyByCode("LBP")!!
        assertThat(pound.exchangeRateToDefault).isEquivalentAccordingToCompareTo(BigDecimal("80000"))
        assertThat(pound.isManualRate).isTrue()
        assertThat(pound.symbol).isEqualTo("LL")
        // The euro has a rate here, which stays
        assertThat(currencies.getCurrencyByCode("EUR")!!.exchangeRateToDefault).isEqualTo(BigDecimal("0.9"))
    }

    @Test
    fun `into an app with other currencies it brings its own without a rate`() = runBlocking {
        runner.runInTransaction { userData.deleteEverything() }
        currencies.insertCurrency(Currency(code = "KWD", name = "Kuwaiti Dinar", symbol = "KD", isDefault = true, decimals = 3))
        currencies.insertCurrency(Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("3")))

        backups.restoreBackup(BackupFormat.decode(firstBackup)).getOrThrow()

        val byCode = currencies.getAllCurrencies().first().associateBy { it.code }
        assertThat(byCode.keys).containsExactly("KWD", "EUR", "USD")
        assertThat(byCode.getValue("KWD").isDefault).isTrue()
        assertThat(byCode.getValue("EUR").exchangeRateToDefault).isEqualTo(BigDecimal("3"))
        assertThat(byCode.getValue("USD").exchangeRateToDefault.signum()).isEqualTo(0)
    }

    @Test
    fun `a new database has the built-in categories and waits for a currency`() = runBlocking {
        val fresh = WalletDatabase.buildDatabase(ApplicationProvider.getApplicationContext(), name = "new")
        try {
            assertThat(fresh.categoryDao().getAllCategoriesIncludingDeleted("anyone").first()).isNotEmpty()
            assertThat(fresh.currencyDao().getAllCurrencies().first()).isEmpty()
        } finally {
            fresh.close()
        }
    }
}
