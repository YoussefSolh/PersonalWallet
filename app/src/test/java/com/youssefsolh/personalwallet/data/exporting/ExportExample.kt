package com.youssefsolh.personalwallet.data.exporting

import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.usecase.SharedExpenseUseCase
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import android.app.Application
import androidx.room.Room
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.repository.AttachmentRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.BelongingRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.BudgetRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CategoryRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CircleRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CurrencyRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.DebitCardRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.LoanRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.PersonDebtRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.RecurringTransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.WalletRepositoryImpl
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.exporting.ExportEverythingUseCase
import com.youssefsolh.personalwallet.domain.exporting.ExportWords
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.pdf.WritePdfReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.EditWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.GoalDetails
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetDefaultCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.SettleDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.flow.first

/**
 * An app with a bit of everything, in a real database. All of it is entered the way the app does it,
 * so the balances are those of the app and not those of a test.
 */
class ExportExample(context: Application, private val time: FixedTime) {

    val database = Room.inMemoryDatabaseBuilder(context, WalletDatabase::class.java).allowMainThreadQueries().build()
    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    val runner = RoomTransactionRunner(database, owner)

    val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    val categories = CategoryRepositoryImpl(database.categoryDao(), owner)
    val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val budgets = BudgetRepositoryImpl(database.budgetDao(), owner, runner)
    private val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), owner)
    private val debts = PersonDebtRepositoryImpl(database.personDebtDao(), owner, runner)

    val photoStore = PhotoStore(context)
    val attachments = AttachmentRepositoryImpl(context, database.attachmentDao(), photoStore, mockk(), owner, runner)

    private val balances = WalletBalanceUpdater(wallets, currencies)
    val add = AddTransactionUseCase(transactions, balances, runner, FakeDebitCards())
    private val delete = DeleteTransactionUseCase(transactions, balances, runner)
    private val debitCards = DebitCardRepositoryImpl(database.debitCardDao(), owner)
    private val deleteWallet = DeleteWalletUseCase(wallets, transactions, debitCards, runner, debts)
    private val goals = SavingsGoalUseCase(wallets, transactions, recurring, add, deleteWallet, balances, runner)

    val folder = ExportFolder(context)
    private val repository = ExportRepositoryImpl(database.exportDao(), database.attachmentDao(), owner)
    private val exportEverything = ExportEverythingUseCase(
        repository, categories, currencies, budgets, recurring, debts, attachments, debitCards,
        CircleRepositoryImpl(database.savingsCircleDao(), owner, runner), LoanRepositoryImpl(database.loanDao(), owner, runner),
        BelongingRepositoryImpl(database.belongingDao(), owner, runner), runner
    )

    private val reportAmounts = ReportAmounts(transactions, wallets, currencies)
    private val periods = GetPeriodsUseCase(FakePeriodSettings())
    val report = GetReportUseCase(reportAmounts, categories)
    val writePdfReport = WritePdfReportUseCase(
        report, GetReportComparisonUseCase(reportAmounts, periods), periods, repository, transactions, categories, currencies, runner
    )

    fun exporter(words: ExportWords) = TablesExporter(folder, exportEverything) { words }

    fun walletExporter(words: ExportWords) = CsvExporter(folder, repository, categories, currencies, debitCards) { words }

    fun close() = database.close()

    /** The built-in categories, as in an app that was just installed. */
    suspend fun setUp() {
        (DefaultCategories.getDefaultCategories() + SystemCategories.all()).forEach { database.categoryDao().insertCategory(it.toEntity("default")) }
    }

    private suspend fun wallet(id: String, name: String, currency: String, opening: String, isInTotal: Boolean = true) = wallets.insertWallet(
        Wallet(
            id = id, name = name, balance = BigDecimal(opening), openingBalance = BigDecimal(opening), currency = currency, isInTotal = isInTotal,
            createdAt = createdAt++, updatedAt = createdAt
        )
    )

    private var createdAt = 1_000L

    private suspend fun enter(
        id: String,
        day: String,
        amount: String,
        category: String,
        from: String? = null,
        to: String? = null,
        description: String = "",
        arrived: String? = null,
        isDebt: Boolean = false,
        tags: List<String> = emptyList(),
        parts: List<TransactionPart> = emptyList()
    ) = add(
        Transaction(
            parts = parts, id = id, amount = BigDecimal(amount), description = description, categoryId = category, fromWalletId = from, toWalletId = to,
            type = if (from == null) TransactionType.INCOME else if (to == null) TransactionType.EXPENSE else TransactionType.TRANSFER,
            timestamp = time.at(day), destinationAmount = arrived?.let { BigDecimal(it) }, isDebt = isDebt, tags = tags
        )
    ).getOrThrow()

    /** Everything a person could have after some years. */
    suspend fun fill() {
        setUp()
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        currencies.insertCurrency(Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.8")))
        currencies.insertCurrency(Currency(code = "JPY", name = "Yen", symbol = "¥", exchangeRateToDefault = BigDecimal("150"), decimals = 0))
        currencies.insertCurrency(Currency(code = "KWD", name = "Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal("0.307"), decimals = 3))
        currencies.insertCurrency(Currency(code = "PTS", name = "Points", symbol = "P", exchangeRateToDefault = BigDecimal.ZERO))

        wallet("cash", "Cash", "USD", "100.00")
        wallet("bank", "Bank; \"old\", main", "EUR", "2500.50")
        // Nothing but the currency tells it from the first one
        wallet("cash2", "Cash", "EUR", "20")
        wallet("osaka", "大阪 Trip", "JPY", "10000")
        wallet("dinar", "=Dinar", "KWD", "5.000")
        wallet("points", "Points", "PTS", "300", isInTotal = false)
        wallet("gone", "Old account", "USD", "50.00")

        fun own(id: String, name: String, parentId: String? = null, type: TransactionType = TransactionType.EXPENSE) =
            Category(id, name, "🍞", "#795548", type, isCustom = true, parentId = parentId)
        listOf(
            own("bakery", "Bakery"), own("rolls", "Bread, rolls", "bakery"), own("chili", "+Chilli", "expense_transport"),
            own("rent", "Rent"), own("sub-other", "Other", "bakery"), own("cigars", "Cigars"),
            own("market", "Flea market", type = TransactionType.INCOME), own("market-out", "Flea market")
        ).forEach { categories.insertCategory(it) }

        enter("t01", "2025-02-28T23:59", "12.50", "expense_groceries", from = "cash", description = "Milk; \"fresh\", and eggs")
        enter("t02", "2025-03-01T00:00", "3.05", "rolls", from = "cash", description = "=SUM(A1:A9)")
        enter("t03", "2025-03-09T12:30", "1800", "income_salary", to = "bank", description = "March\nand a bonus")
        enter("t04", "2025-04-01T08:00", "700.25", "rent", from = "bank", description = "-5 off, +1 free; @home")
        enter("t05", "2025-05-12T10:15", "100", SystemCategories.TRANSFER, from = "cash", to = "bank", description = "Into the bank")
        enter("t06", "2025-06-30T17:45", "250.00", SystemCategories.TRANSFER, from = "bank", to = "osaka", arrived = "41230", description = "旅行 🍜", tags = listOf("Holiday 2027"))
        enter("t07", "2025-07-02T09:00", "1980", "chili", from = "osaka", description = "とんかつ")
        enter("t08", "2025-07-03T09:00", "1.125", "sub-other", from = "dinar", description = "قهوة، شاي", tags = listOf("=now", "+two", "قهوة", "\"quoted\" isn't"))
        enter("t09", "2025-08-20T20:20", "35", "market-out", from = "points")
        enter("t10", "2025-08-21T20:20", "60", "market", to = "points", description = "Old books")
        enter("t11", "2025-09-01T12:00", "9.99", "cigars", from = "cash2", description = "A category that was deleted later", tags = listOf("Holiday 2027", "=1+1"))
        enter("t12", "2025-10-10T10:10", "40", SystemCategories.TRANSFER, from = "gone", to = "cash", description = "Before it was closed")
        enter("t13", "2025-10-11T10:10", "15", "expense_food", from = "gone", description = "Goes with its wallet")
        enter("t14", "2025-11-11T11:11", "80", "income_gift", to = "cash", description = "Deleted again")
        delete(checkNotNull(transactions.getTransactionById("t14"))).getOrThrow()
        DeleteCategoryUseCase(categories, runner)("cigars").getOrThrow()
        deleteWallet("gone").getOrThrow()

        // One's own debts: one is open, one was settled
        enter("t15", "2025-12-01T10:00", "30", SystemCategories.TRANSFER, from = "cash", to = "cash2", description = "Until Friday", isDebt = true)
        enter("t16", "2025-12-02T10:00", "10", SystemCategories.TRANSFER, from = "bank", to = "cash2", isDebt = true)
        SettleDebtUseCase(transactions, wallets, add, runner)(checkNotNull(transactions.getTransactionById("t16"))).getOrThrow()

        // From here on everything is recorded in euros
        SetDefaultCurrencyUseCase(currencies, runner)("EUR").getOrThrow()
        enter("t17", "2026-01-15T07:00:01", "0.40", "expense_coffee", from = "cash", description = "After the default currency has changed")
        EditWalletUseCase(wallets, transactions, add, runner)("cash", "Cash", BigDecimal("12.34"), "USD").getOrThrow()
        EditWalletUseCase(wallets, transactions, add, runner)("osaka", "大阪 Trip", BigDecimal("50000"), "JPY").getOrThrow()

        val people = PersonDebtUseCase(debts, transactions, wallets, add, delete, UndoDeleteTransactionUseCase(transactions, balances, runner), runner)
        people.add(
            PersonDebt("d1", "Sam", DebtDirection.LENT, BigDecimal("50"), "EUR", "Concert, \"front row\"", time.at("2026-02-01T20:00"), time.at("2027-02-01")),
            walletId = "bank"
        ).getOrThrow()
        people.addPayment("d1", BigDecimal("20.50"), time.at("2026-02-14T09:00"), walletId = "cash2").getOrThrow()
        people.addPayment("d1", BigDecimal("4.50"), time.at("2026-02-20T09:00"), walletId = null).getOrThrow()
        people.add(PersonDebt("d2", "Kim", DebtDirection.BORROWED, BigDecimal("7"), "KWD", date = time.at("2026-03-03T12:00")), walletId = "dinar").getOrThrow()
        people.addPayment("d2", BigDecimal("7"), time.at("2026-03-30T12:00"), walletId = "dinar").getOrThrow()
        people.add(PersonDebt("d3", "Alex", DebtDirection.BORROWED, BigDecimal("12"), "USD", date = time.at("2026-04-01T12:00")), walletId = null).getOrThrow()

        val holiday = goals.create(GoalDetails(GoalLabel("🏖️", "Holiday"), "EUR", BigDecimal("900"), time.at("2027-07-01"), BigDecimal("25.50"))).getOrThrow()
        goals.putAside(holiday, "bank", BigDecimal("120.00")).getOrThrow()
        goals.putAside(holiday, "cash", BigDecimal("10.00"), received = BigDecimal("8.11")).getOrThrow()
        goals.takeOut(holiday, "bank", BigDecimal("15.00")).getOrThrow()
        val bicycle = goals.create(GoalDetails(GoalLabel("🚲", "Bicycle"), "EUR", BigDecimal("50"))).getOrThrow()
        goals.putAside(bicycle, "bank", BigDecimal("50.00")).getOrThrow()
        goals.finish(bicycle, "bank").getOrThrow()
        val guitar = goals.create(GoalDetails(GoalLabel("🎸", "Guitar"), "USD", BigDecimal("400"))).getOrThrow()
        goals.putAside(guitar, "cash", BigDecimal("2.00")).getOrThrow()
        goals.delete(guitar, "cash").getOrThrow()

        enter("t18", "2099-12-31T23:59", "5", "expense_other", from = "bank", description = "Still to come")

        fun part(category: String, amount: String, note: String = "") = TransactionPart(category, BigDecimal(amount), note)
        enter(
            "t19", "2026-05-05T18:00", "55.03", "expense_groceries", from = "cash", description = "Market",
            parts = listOf(part("expense_groceries", "40.01"), part("rolls", "10.02", "=Rolls; \"fresh\", two"), part("rolls", "5", "-1 free")),
            tags = listOf("Holiday 2027", "Party")
        )
        enter(
            "t20", "2026-05-06T09:00", "100.10", "income_salary", to = "bank",
            parts = listOf(part("income_salary", "0.10"), part("market", "100", "Chair\nand table"))
        )

        budgets.setBudget(Budget("b1", "expense_groceries", BigDecimal("250"), "EUR"))
        budgets.setBudget(Budget("b2", Budget.ALL_SPENDING, BigDecimal("300"), "EUR", period = BudgetPeriod.WEEK, carriesOver = true))
        budgets.setBudget(Budget("b3", "chili", BigDecimal("40"), "USD", period = BudgetPeriod.TWO_WEEKS, startDate = time.at("2026-11-02")))
        recurring.insert(rule("r1", "Rent", from = "bank", amount = "700.25", category = "rent"))
        recurring.insert(rule("r2", "", to = "bank", amount = "1800", category = "income_salary").copy(asksFirst = true))
        recurring.insert(rule("r3", "Aside", from = "bank", to = holiday, amount = "50", category = SystemCategories.TRANSFER).copy(isPaused = true))

        addDataOfOthers()
        check(CheckBalancesUseCase(wallets, transactions, runner)().getOrThrow().isEmpty()) { "The example does not add up" }
    }

    /** Two bills shared with friends: one that the user has paid, and one that somebody else has paid. */
    suspend fun addBills() {
        val shared = SharedExpenseUseCase(
            debts, transactions, currencies, categories, balances, add, UpdateTransactionUseCase(transactions, balances, runner), delete,
            UndoDeleteTransactionUseCase(transactions, balances, runner), runner
        )
        fun dinner(id: String, day: String, amount: String, total: String) = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = "Dinner $id", categoryId = "expense_food",
            fromWalletId = "bank", toWalletId = null, timestamp = time.at(day), sharedTotal = BigDecimal(total)
        )
        shared.save(
            null, dinner("t21", "2026-05-07T20:00", "20.02", "60.00"),
            Sharing.PaidByMe(listOf(FriendPart("Lena", BigDecimal("19.99")), FriendPart("Omar", BigDecimal("19.99"))))
        ).getOrThrow()
        shared.save(
            null, dinner("t22", "2026-05-08T20:00", "15.00", "45.00").copy(fromWalletId = null, originalCurrency = "USD"), Sharing.PaidBy("Maya")
        ).getOrThrow()
    }

    private fun rule(id: String, description: String, amount: String, category: String, from: String? = null, to: String? = null) = RecurringTransaction(
        id = id, amount = BigDecimal(amount), description = description, categoryId = category, fromWalletId = from, toWalletId = to,
        type = if (from == null) TransactionType.INCOME else if (to == null) TransactionType.EXPENSE else TransactionType.TRANSFER,
        frequency = RecurrenceFrequency.MONTHLY, startDate = time.at("2026-01-31T09:00"), nextIndex = 11
    )

    /** Of an account from an earlier version, and what a restore has replaced. Nobody may ever find it in a file. */
    private suspend fun addDataOfOthers() {
        for (other in listOf("sam", "replaced_by_restore:alex")) {
            database.walletDao().insertWallet(Wallet(id = "$other w", name = "$SECRET wallet", balance = BigDecimal.TEN, currency = "USD").toEntity(other))
            database.categoryDao().insertCategory(Category("$other c", "$SECRET category", "x", "#000000", TransactionType.EXPENSE, isCustom = true).toEntity(other))
            database.transactionDao().insertTransaction(
                Transaction(
                    id = "$other t", amount = BigDecimal("666"), type = TransactionType.EXPENSE, description = "$SECRET entry", categoryId = "$other c",
                    fromWalletId = "$other w", toWalletId = null, timestamp = time.at("2025-06-01")
                ).toEntity(other)
            )
            database.budgetDao().insertBudget(Budget("$other b", "$other c", BigDecimal("666"), "USD").toEntity(other))
            database.recurringTransactionDao().insert(rule("$other r", "$SECRET rule", "666", "$other c", from = "$other w").toEntity(other))
            database.personDebtDao().insertDebt(
                PersonDebt("$other d", "$SECRET person", DebtDirection.LENT, BigDecimal("666"), "USD", date = 1L).toEntity(other)
            )
        }
    }

    suspend fun allWallets(): List<Wallet> = wallets.getAllWallets().first()
    suspend fun allTransactions(): List<Transaction> = transactions.getAllTransactions().first()

    companion object {
        /** Is in the names of everything that must not be in a file. */
        const val SECRET = "Secret"
    }
}
