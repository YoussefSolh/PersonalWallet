package com.youssefsolh.personalwallet.testutil

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.youssefsolh.personalwallet.data.exporting.ExportRepositoryImpl
import com.youssefsolh.personalwallet.data.importing.ImportRepositoryImpl
import com.youssefsolh.personalwallet.data.importing.LastImportStoreImpl
import com.youssefsolh.personalwallet.data.local.DailyWorkSettings
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.ForecastSettingsStore
import com.youssefsolh.personalwallet.data.local.FormerAccounts
import com.youssefsolh.personalwallet.data.local.RoomDataMaintenance
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.reminders.ReminderSettingsStore
import com.youssefsolh.personalwallet.data.repository.AttachmentRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.BackupRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.BudgetRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CategoryRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CurrencyRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.DebitCardRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.BelongingRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CircleRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.LoanRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.PersonDebtRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.RecurringTransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TagRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.UserDataRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.WalletRepositoryImpl
import com.youssefsolh.personalwallet.domain.exporting.ExportEverythingUseCase
import com.youssefsolh.personalwallet.domain.importing.GetImportSurroundingsUseCase
import com.youssefsolh.personalwallet.domain.importing.SaveImportUseCase
import com.youssefsolh.personalwallet.domain.importing.UndoImportUseCase
import com.youssefsolh.personalwallet.domain.left.ObserveLeftUseCase
import com.youssefsolh.personalwallet.domain.loans.LoanUseCase
import com.youssefsolh.personalwallet.domain.loans.ObserveLoansUseCase
import com.youssefsolh.personalwallet.domain.pdf.WritePdfReportUseCase
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.shortfall.ObserveShortfallsUseCase
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.subscriptions.ChangeSubscriptionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBacklogUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.ChangeTagUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.CompareBalanceUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.CreateWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.DebitCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteBudgetUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.EditWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.InstalmentsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveAccountCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveForecastUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveInterestUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveLowBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.RecentlyDeletedUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.SaveBudgetUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetDefaultCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.SettleDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.SharedExpenseUseCase
import com.youssefsolh.personalwallet.domain.usecase.StoredTransactionOwners
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoAddedBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.worth.BelongingUseCase
import com.youssefsolh.personalwallet.domain.worth.ObserveWorthUseCase
import com.youssefsolh.personalwallet.presentation.exporting.TranslatedExportWords
import io.mockk.mockk
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel

/**
 * Everything of the app that is below its screens, put together as Hilt does it: a real database in a
 * file called [name], real settings and real photo files in [folder]. Only the internet is missing.
 */
class AppWithoutScreens(private val folder: File, val name: String = "app") : Closeable {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settingsScope = CoroutineScope(Dispatchers.IO + Job())
    private val settings: DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = settingsScope) { File(folder, "$name.preferences_pb") }

    val database: WalletDatabase = WalletDatabase.buildDatabase(context, name = name).also {
        // Nobody switches this phone off, and waiting for the disk would take most of the time
        it.openHelper.writableDatabase.query("PRAGMA synchronous = OFF").close()
    }

    /** What the rates service would answer: units of each currency for one of a common one. */
    var onlineRates: Map<String, BigDecimal> = emptyMap()

    val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(), database.budgetDao(),
        database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), database.ownerDao()
    )
    val owner = DataOwner(
        settings, File(folder, name).apply { mkdirs() }, FormerAccounts(context, settings, userData, database)
    )
    val preferences = UserPreferences(context, settings)
    val reminders = ReminderSettingsStore(settings, FakeKeyVault())
    val runner = RoomTransactionRunner(database, owner)

    val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    val categories = CategoryRepositoryImpl(database.categoryDao(), owner)
    val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    val budgets = BudgetRepositoryImpl(database.budgetDao(), owner, runner)
    val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), owner)
    val debts = PersonDebtRepositoryImpl(database.personDebtDao(), owner, runner)
    val photoFiles = PhotoStore(File(folder, "$name-photos")) { FileOutputStream(it) }
    val photos = AttachmentRepositoryImpl(context, database.attachmentDao(), photoFiles, PictureInbox(context), owner, runner)
    val imports = ImportRepositoryImpl(database.importDao(), owner)
    val tags = TagRepositoryImpl(database.tagDao(), owner)
    val lastImport = LastImportStoreImpl(settings, owner, FakeKeyVault())
    val backups = BackupRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(), database.budgetDao(),
        database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), userData, mockk(), mockk(), owner,
        runner, preferences, reminders
    )
    val debitCardRepository = DebitCardRepositoryImpl(database.debitCardDao(), owner)
    val circles = CircleRepositoryImpl(database.savingsCircleDao(), owner, runner)
    val loans = LoanRepositoryImpl(database.loanDao(), owner, runner)
    val belongings = BelongingRepositoryImpl(database.belongingDao(), owner, runner)
    val maintenance = RoomDataMaintenance(database)

    val balances = WalletBalanceUpdater(wallets, currencies)
    val addTransaction = AddTransactionUseCase(transactions, balances, runner, debitCardRepository)
    val updateTransaction = UpdateTransactionUseCase(transactions, balances, runner)
    val deleteTransaction = DeleteTransactionUseCase(transactions, balances, runner)
    val undoDelete = UndoDeleteTransactionUseCase(transactions, balances, runner)
    val undoSaved = UndoSavedEntryUseCase(transactions, deleteTransaction, balances, runner)
    val settleDebt = SettleDebtUseCase(transactions, wallets, addTransaction, runner)

    val createWallet = CreateWalletUseCase(wallets)
    val editWallet = EditWalletUseCase(wallets, transactions, addTransaction, runner)
    val deleteWallet = DeleteWalletUseCase(wallets, transactions, debitCardRepository, runner, debts)
    val goals = SavingsGoalUseCase(wallets, transactions, recurring, addTransaction, deleteWallet, balances, runner)
    val personDebts = PersonDebtUseCase(debts, transactions, wallets, addTransaction, deleteTransaction, undoDelete, runner)
    val sharedExpense = SharedExpenseUseCase(
        debts, transactions, currencies, categories, balances, addTransaction, updateTransaction, deleteTransaction, undoDelete, runner
    )

    val changeTag = ChangeTagUseCase(tags, runner)
    val addCurrency = AddCurrencyUseCase(currencies, runner)
    val setDefaultCurrency = SetDefaultCurrencyUseCase(currencies, runner)
    val updateRates = UpdateExchangeRatesUseCase(
        object : ExchangeRateSource { override suspend fun latestRates() = Result.success(onlineRates) }, currencies, runner
    )
    val createCategory = CreateCategoryUseCase(categories, runner)
    val updateCategory = UpdateCategoryUseCase(categories, runner)
    val deleteCategory = DeleteCategoryUseCase(categories, runner)
    val deleteCurrency = DeleteCurrencyUseCase(currencies, runner)

    val saveRule = SaveRecurringTransactionUseCase(recurring, runner, balances)
    val dailyWork = DailyWorkSettings(settings)
    val addDue = AddDueTransactionsUseCase(recurring, wallets, addTransaction, runner, dailyWork)
    val answerBacklog = AnswerBacklogUseCase(recurring, addDue, runner, dailyWork)
    val loanUseCase = LoanUseCase(loans, recurring, wallets, currencies, transactions, addTransaction, deleteTransaction, undoDelete, runner)
    val observeLoans = ObserveLoansUseCase(loans, recurring, currencies, wallets)
    val belongingUseCase = BelongingUseCase(belongings, runner)
    val circleUseCase = SavingsCircleUseCase(circles, transactions, wallets, addTransaction, deleteTransaction, undoDelete, runner)
    val changeSubscription = ChangeSubscriptionUseCase(recurring, runner)
    val observeWorth = ObserveWorthUseCase(wallets, currencies, transactions, debts, loans, belongings, circles)
    val answerBill = AnswerBillUseCase(recurring, wallets, addTransaction, runner, loanUseCase)
    val undoAddedBill = UndoAddedBillUseCase(answerBill, undoSaved, runner, recurring, loanUseCase)
    val instalments = InstalmentsUseCase(recurring, transactions, addTransaction, deleteTransaction, runner)
    val observeCard = ObserveCardUseCase(wallets, transactions, recurring, categories)
    val debitCards = DebitCardsUseCase(debitCardRepository, wallets, runner)
    val observeInterest = ObserveInterestUseCase(wallets, transactions)
    val observeLowBalances = ObserveLowBalancesUseCase(wallets)

    val periodSettings = FakePeriodSettings()
    val periods = GetPeriodsUseCase(periodSettings)
    val observeAccountCards = ObserveAccountCardsUseCase(debitCards, transactions, periods)
    val reportAmounts = ReportAmounts(transactions, wallets, currencies)
    val report = GetReportUseCase(reportAmounts, categories)
    val saveBudget = SaveBudgetUseCase(budgets)
    val deleteBudget = DeleteBudgetUseCase(budgets, runner)
    val budgetStatus = GetBudgetStatusUseCase(budgets, categories, currencies, reportAmounts, periods)
    val listTransactions = ListTransactionsUseCase(transactions, categories, wallets, currencies, photos, debts, StoredTransactionOwners(loans, circles))
    val sumTransactions = SumTransactionsUseCase(transactions, wallets, currencies)
    val payDaySettings = FakePayDaySettings()
    val observeLeft = ObserveLeftUseCase(
        wallets, currencies, categories, recurring, debts, budgets, transactions, budgetStatus, periods, periodSettings, payDaySettings,
        ruleOwner = loanUseCase
    )
    val observeForecast =
        ObserveForecastUseCase(wallets, currencies, recurring, debts, transactions, periods, ForecastSettingsStore(settings), ruleOwner = loanUseCase)
    val observeShortfalls =
        ObserveShortfallsUseCase(wallets, currencies, categories, recurring, debts, transactions, dailyWork, ruleOwner = loanUseCase)
    val checkBalances = CheckBalancesUseCase(wallets, transactions, runner)
    val compare = CompareBalanceUseCase(wallets, transactions, listTransactions, sumTransactions, addTransaction, runner, debts)
    val recentlyDeleted = RecentlyDeletedUseCase(transactions, wallets, photos, listTransactions, sharedExpense, runner)

    val importSurroundings = GetImportSurroundingsUseCase(wallets, categories, currencies, imports)
    val saveImport = SaveImportUseCase(wallets, categories, currencies, addCurrency, imports, lastImport, runner)
    val undoImport = UndoImportUseCase(wallets, imports, lastImport, runner)
    val exportWords = TranslatedExportWords(context)
    val exportRepository = ExportRepositoryImpl(database.exportDao(), database.attachmentDao(), owner)
    val exportEverything = ExportEverythingUseCase(
        exportRepository, categories, currencies, budgets, recurring, debts, photos, debitCardRepository, circles, loans, belongings,
        runner
    )

    val writePdfReport = WritePdfReportUseCase(
        report, GetReportComparisonUseCase(reportAmounts, periods), periods, exportRepository, transactions, categories, currencies, runner
    )

    /** The rows a query finds, as they are stored, past everything the app makes of them. */
    fun rows(query: String): List<Map<String, String?>> = database.openHelper.writableDatabase.query(query).use { row ->
        buildList { while (row.moveToNext()) add(row.columnNames.indices.associate { row.getColumnName(it) to row.getString(it) }) }
    }

    fun sql(statement: String, vararg values: Any?) = database.openHelper.writableDatabase.execSQL(statement, values)

    override fun close() {
        database.close()
        settingsScope.cancel()
        context.deleteDatabase(name)
    }
}
