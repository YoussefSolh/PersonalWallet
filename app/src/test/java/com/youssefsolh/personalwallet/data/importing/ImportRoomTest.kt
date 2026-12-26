package com.youssefsolh.personalwallet.data.importing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.repository.BudgetRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CategoryRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CurrencyRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TagRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.WalletRepositoryImpl
import com.youssefsolh.personalwallet.data.util.CsvFormat
import com.youssefsolh.personalwallet.domain.importing.CategoryChoice
import com.youssefsolh.personalwallet.domain.importing.CategoryUse
import com.youssefsolh.personalwallet.domain.importing.FileCategory
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.GetImportSurroundingsUseCase
import com.youssefsolh.personalwallet.domain.importing.ImportChoices
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportPlan
import com.youssefsolh.personalwallet.domain.importing.ImportPlanner
import com.youssefsolh.personalwallet.domain.importing.ImportRepository
import com.youssefsolh.personalwallet.domain.importing.ImportSamples
import com.youssefsolh.personalwallet.domain.importing.LastImport
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.importing.SaveImportUseCase
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.importing.UndoImportUseCase
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Imports of the sample files into a real database in memory, and taking them back. */
@RunWith(RobolectricTestRunner::class)
class ImportRoomTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WalletDatabase::class.java)
        .allowMainThreadQueries().build()
    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val runner = RoomTransactionRunner(database, owner)

    private val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    private val categories = CategoryRepositoryImpl(database.categoryDao(), owner)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val imports = ImportRepositoryImpl(database.importDao(), owner)

    private val settingsScope = CoroutineScope(Dispatchers.IO + Job())
    private val store by lazy {
        LastImportStoreImpl(PreferenceDataStoreFactory.create(scope = settingsScope) { folder.newFile("settings.preferences_pb").also { it.delete() } }, owner, FakeKeyVault())
    }

    private val surroundings = GetImportSurroundingsUseCase(wallets, categories, currencies, imports)
    private val undo by lazy { UndoImportUseCase(wallets, imports, store, runner) }
    private val checkBalances = CheckBalancesUseCase(wallets, transactions, runner)
    private val balances = WalletBalanceUpdater(wallets, currencies)

    private fun save(repository: ImportRepository = imports) =
        SaveImportUseCase(wallets, categories, currencies, AddCurrencyUseCase(currencies, runner), repository, store, runner)

    @Before
    fun setup() = runBlocking {
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        currencies.insertCurrency(Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.8")))
        (DefaultCategories.getDefaultCategories() + SystemCategories.all()).forEach { database.categoryDao().insertCategory(it.toEntity("default")) }
    }

    @After
    fun close() {
        database.close()
        settingsScope.cancel()
    }

    private suspend fun planOf(
        bytes: ByteArray,
        choices: ImportChoices = ImportChoices(),
        fileName: String = "file.csv",
        now: Long = ImportSamples.NOW
    ): Pair<ImportPlan, SourceApp?> {
        val file = OpenedFile.open(bytes, null, currencies.getAllCurrencies().first(), now, ImportSamples.utc, Locale.UK)
        val reading = file.findReading()
        val content = file.read(reading)
        val planner = ImportPlanner(
            content, reading, surroundings(content), ImportSamples.builtInNames, fileName, now, ImportSamples.utc, Locale.US
        )
        return planner.plan(choices) to reading.app
    }

    private suspend fun import(bytes: ByteArray, choices: ImportChoices = ImportChoices()): LastImport {
        val (plan, app) = planOf(bytes, choices)
        return save()(plan, app).getOrThrow()
    }

    private suspend fun import(text: String, choices: ImportChoices = ImportChoices()) = import(text.trimIndent().toByteArray(), choices)

    private suspend fun allWallets() = wallets.getAllWallets().first()
    private suspend fun allTransactions() = transactions.getAllTransactions().first()
    private suspend fun ownCategories() = categories.getAllCategoriesIncludingDeleted().first().filterNot { it.isDefault }
    private suspend fun assertBalancesAddUp() = assertThat(checkBalances().getOrThrow()).isEmpty()
    private fun BigDecimal.plain() = stripTrailingZeros().toPlainString()

    private val list = """
        Date,Wallet,Amount,Currency,Category,Description
        01/03/2026,Cash,-10,USD,Food,Bread
        02/03/2026,Cash,-5,USD,Taxi,Station
        03/03/2026,Bank,1000,USD,Salary,
        25/03/2026,Trip,-20.50,JPY,Food,Tokyo
    """

    @Test
    fun `every sample file goes in and out again without a trace`() = runBlocking {
        val files = listOf(
            "money_lover.csv", "money_lover_2.csv", "monefy.csv", "bluecoins.csv", "bluecoins_template.csv", "money_manager.tsv",
            "money_manager_2.csv", "budgetbakers.csv", "spendee.csv", "one_money.csv", "one_money_ru.csv", "cashew.csv", "ivy_wallet.csv",
            "my_expenses.csv", "my_expenses_fr.csv", "this_app.csv", "bank_ar.csv", "bank_ru.csv", "bank_fr.csv", "bank_us.csv", "bank_zh.csv",
            "spending_list.csv"
        )
        for (name in files) {
            val (plan, app) = planOf(ImportSamples.bytes(name), fileName = name)
            assertWithMessage(name).that(plan.isReady).isTrue()
            val import = save()(plan, app).getOrThrow()

            assertWithMessage(name).that(import.count).isEqualTo(plan.entries.size)
            val saved = allTransactions()
            assertWithMessage(name).that(saved.size).isEqualTo(plan.entries.size)
            assertWithMessage(name).that(saved.map { it.importId }.toSet()).containsExactly(import.id)
            assertWithMessage(name).that(allWallets().map { it.name to it.balance.plain() })
                .isEqualTo(plan.wallets.map { (it.choice as WalletChoice.Create).name to it.balance!!.plain() })
            assertWithMessage(name).that(checkBalances().getOrThrow()).isEmpty()
            // Each has a category the app can show, and is not tied to a debt it knows nothing of
            val known = categories.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
            assertWithMessage(name).that(saved.map { it.categoryId }.filter { it !in known || it in SystemCategories.personDebtIds }).isEmpty()
            assertWithMessage(name).that(saved.filter { it.type != TransactionType.TRANSFER && known.getValue(it.categoryId).type != it.type }).isEmpty()

            val undone = undo(import.id).getOrThrow()
            assertWithMessage(name).that(undone.count).isEqualTo(plan.entries.size)
            assertWithMessage(name).that(undone.stayingWallets).isEmpty()
            assertWithMessage(name).that(allTransactions()).isEmpty()
            assertWithMessage(name).that(allWallets()).isEmpty()
            assertWithMessage(name).that(ownCategories()).isEmpty()
            assertWithMessage(name).that(currencies.getAllCurrencies().first().map { it.code }).containsExactly("USD", "EUR")
            assertWithMessage(name).that(undo.find()).isNull()
        }
    }

    @Test
    fun `the 1Money sample ends with the balances the other app had`() = runBlocking {
        import(ImportSamples.bytes("one_money.csv"))
        assertThat(allWallets().associate { it.name to it.balance.plain() }).containsExactly("Card", "1204.3", "Envelope", "27.49", "Travel", "10")
        // Money went out of the envelope, so it must have held more before
        assertThat(allWallets().first { it.name == "Envelope" }.openingBalance.plain()).isEqualTo("100")
        val transfer = allTransactions().single { it.type == TransactionType.TRANSFER && it.originalCurrency == "PLN" && it.amount.plain() == "43" }
        assertThat(transfer.destinationAmount?.plain()).isEqualTo("10")
        assertBalancesAddUp()
    }

    @Test
    fun `new wallets, categories and currencies are as the plan says`() = runBlocking {
        val import = import(list)
        assertThat(allWallets().map { Triple(it.name, it.currency, it.balance.plain()) })
            .containsExactly(Triple("Cash", "USD", "-15"), Triple("Bank", "USD", "1000"), Triple("Trip", "JPY", "-20.5")).inOrder()
        val taxi = ownCategories().single()
        assertThat(taxi.name).isEqualTo("Taxi")
        assertThat(taxi.isCustom).isTrue()
        val yen = currencies.getCurrencyByCode("JPY")!!
        assertThat(yen.hasRate).isFalse()
        assertThat(yen.decimals).isEqualTo(0)

        val byText = allTransactions().associateBy { it.description }
        assertThat(byText.getValue("Bread").categoryId).isEqualTo("expense_food")
        assertThat(byText.getValue("Bread").exchangeRate.plain()).isEqualTo("1")
        assertThat(byText.getValue("Bread").amountInDefaultCurrency.plain()).isEqualTo("10")
        assertThat(byText.getValue("Station").categoryId).isEqualTo(taxi.id)
        // Nobody knows what yen are worth here
        assertThat(byText.getValue("Tokyo").exchangeRate.signum()).isEqualTo(0)
        assertThat(byText.getValue("Tokyo").amountInDefaultCurrency.signum()).isEqualTo(0)
        assertThat(import.newCurrencyCodes).containsExactly("JPY")
        assertBalancesAddUp()
    }

    @Test
    fun `in an app without any currency the one of the file becomes the default`() = runBlocking {
        database.clearAllTables()
        SystemCategories.all().plus(DefaultCategories.getDefaultCategories()).forEach { database.categoryDao().insertCategory(it.toEntity("default")) }
        val import = import("Date,Wallet,Amount,Currency\n01/03/2026,Bank,1000,CHF\n02/03/2026,Trip,-20,THB\n")
        assertThat(currencies.getDefaultCurrencySync()?.code).isEqualTo("CHF")
        assertThat(currencies.getCurrencyByCode("THB")?.hasRate).isFalse()
        assertThat(allTransactions().map { it.originalCurrency to it.amountInDefaultCurrency.plain() }).containsExactly("CHF" to "1000", "THB" to "0")
        // Every total needs a default, so that one stays
        undo(import.id).getOrThrow()
        assertThat(currencies.getAllCurrencies().first().map { it.code }).containsExactly("CHF")
        assertThat(allWallets()).isEmpty()
    }

    @Test
    fun `the balance of a wallet the user has stays, or takes the entries in`() = runBlocking {
        wallets.insertWallet(Wallet(id = "cash", name = "Cash", balance = BigDecimal("200.00"), openingBalance = BigDecimal("200.00"), currency = "USD"))
        wallets.insertWallet(Wallet(id = "bank", name = "Bank", balance = BigDecimal("50.00"), openingBalance = BigDecimal("50.00"), currency = "USD"))
        val choices = ImportChoices(wallets = mapOf(FileWallet("Bank", "USD") to WalletChoice.Existing("bank", keepsBalance = false)))
        val import = import(list, choices)

        suspend fun state(id: String) = wallets.getWalletById(id)!!.let { it.openingBalance.plain() to it.balance.plain() }
        assertThat(state("cash")).isEqualTo("215" to "200")
        assertThat(state("bank")).isEqualTo("50" to "1050")
        assertBalancesAddUp()

        assertThat(undo(import.id).isSuccess).isTrue()
        assertThat(state("cash")).isEqualTo("200" to "200")
        assertThat(state("bank")).isEqualTo("50" to "50")
        assertThat(allWallets()).hasSize(2)
        assertBalancesAddUp()
    }

    @Test
    fun `undoing also takes back what was dated after today`() = runBlocking {
        wallets.insertWallet(Wallet(id = "cash", name = "Cash", balance = BigDecimal("200.00"), openingBalance = BigDecimal("200.00"), currency = "USD"))
        // The rent of next month is still to come: it changes the balance also where that was right today
        val (past, toCome) = LocalDate.now().let { it.minusDays(9) to it.plusDays(20) }
        val file = "Date,Wallet,Amount,Currency\n$past,Cash,-10,USD\n$toCome,Cash,-50,USD\n$past,New,-1,USD\n$toCome,New,-7,USD\n"
        val choices = ImportChoices(
            wallets = mapOf(
                FileWallet("Cash", "USD") to WalletChoice.Existing("cash", keepsBalance = true),
                FileWallet("New", "USD") to WalletChoice.Create("New", balanceToday = BigDecimal("30"))
            ),
            withFuture = true
        )
        val (plan, app) = planOf(file.toByteArray(), choices, now = System.currentTimeMillis())
        val import = save()(plan, app).getOrThrow()
        suspend fun balances() = allWallets().associate { it.name to it.balance.plain() }
        assertThat(balances()).containsExactly("Cash", "150", "New", "23")

        // One that is used by now stays, and with it what was in it before
        val new = allWallets().first { it.name == "New" }
        AddTransactionUseCase(transactions, balances, runner, FakeDebitCards())(
            Transaction(
                id = "own", amount = BigDecimal("4"), type = TransactionType.EXPENSE, description = "", categoryId = "expense_food",
                fromWalletId = new.id, toWalletId = null
            )
        ).getOrThrow()
        undo(import.id).getOrThrow()

        assertThat(balances()).containsExactly("Cash", "200", "New", "26")
        assertThat(wallets.getWalletById("cash")!!.openingBalance.plain()).isEqualTo("200")
        assertBalancesAddUp()
    }

    @Test
    fun `undoing gives a balance back that the user has kept, also after some of it was deleted`() = runBlocking {
        wallets.insertWallet(Wallet(id = "cash", name = "Cash", balance = BigDecimal("300.00"), openingBalance = BigDecimal("300.00"), currency = "USD"))
        AddTransactionUseCase(transactions, balances, runner, FakeDebitCards())(
            Transaction(
                id = "own", amount = BigDecimal("4"), type = TransactionType.EXPENSE, description = "", categoryId = "expense_food",
                fromWalletId = "cash", toWalletId = null
            )
        ).getOrThrow()
        val file = "Date,Wallet,Amount,Currency,Description\n01/03/2026,Cash,-10,USD,Bread\n02/03/2026,Cash,-25,USD,Station\n"
        val choices = ImportChoices(wallets = mapOf(FileWallet("Cash", "USD") to WalletChoice.Existing("cash", keepsBalance = true)))
        val import = import(file.toByteArray(), choices)
        suspend fun balance() = wallets.getWalletById("cash")!!.balance.plain()
        assertThat(balance()).isEqualTo("296")

        DeleteTransactionUseCase(transactions, balances, runner)(allTransactions().first { it.description == "Station" }).getOrThrow()
        assertThat(balance()).isEqualTo("321")
        undo(import.id).getOrThrow()

        assertThat(balance()).isEqualTo("296")
        assertThat(wallets.getWalletById("cash")!!.openingBalance.plain()).isEqualTo("300")
        assertBalancesAddUp()
    }

    @Test
    fun `it gives back the same start, also after some of it was changed or deleted for good`() = runBlocking {
        wallets.insertWallet(Wallet(id = "cash", name = "Cash", balance = BigDecimal("300.00"), openingBalance = BigDecimal("300.00"), currency = "USD"))
        val file = "Date,Wallet,Amount,Currency,Description\n01/03/2026,Cash,-10,USD,Bread\n02/03/2026,Cash,-25,USD,Station\n03/03/2026,Cash,-7,USD,Bus\n"
        val choices = ImportChoices(wallets = mapOf(FileWallet("Cash", "USD") to WalletChoice.Existing("cash", keepsBalance = true)))
        val import = import(file.toByteArray(), choices)

        val station = allTransactions().first { it.description == "Station" }
        DeleteTransactionUseCase(transactions, balances, runner)(station).getOrThrow()
        transactions.removeDeleted(listOf(station.id))
        val bread = allTransactions().first { it.description == "Bread" }
        UpdateTransactionUseCase(transactions, balances, runner)(bread, bread.copy(amount = BigDecimal("12.00"))).getOrThrow()
        // 25 more, and 2 less
        assertThat(wallets.getWalletById("cash")!!.balance.plain()).isEqualTo("323")
        undo(import.id).getOrThrow()

        val cash = wallets.getWalletById("cash")!!
        assertThat(cash.balance.plain() to cash.openingBalance.plain()).isEqualTo("300" to "300")
        assertBalancesAddUp()
    }

    @Test
    fun `tags are written as they were before, and go with the import`() = runBlocking<Unit> {
        val tags = TagRepositoryImpl(database.tagDao(), owner)
        import("Date,Description,Amount,Wallet,Tags\n2026-01-15,Tea,-3,Cash,Trip\n".toByteArray())
        val second = import("Date,Description,Amount,Wallet,Tags\n2026-01-16,Bus,-4,Cash,\"TRIP, café\"\n2026-01-17,Bus,-5,Cash,Cafe\n".toByteArray())
        suspend fun inUse() = tags.observeTags().first().associate { it.name to it.uses }
        assertThat(inUse()).containsExactly("Trip", 2, "café", 2)
        undo(second.id).getOrThrow()
        assertThat(inUse()).containsExactly("Trip", 1)
    }

    @Test
    fun `the same file a second time has nothing new`() = runBlocking {
        import(list)
        val (again, _) = planOf(list.trimIndent().toByteArray())
        assertThat(again.duplicates).hasSize(4)
        assertThat(again.entries).isEmpty()
        assertThat(again.isReady).isFalse()
        assertThat(again.wallets.map { it.wallet?.name }).containsExactly("Cash", "Bank", "Trip")

        // A month later the file has grown
        val (grown, app) = planOf((list.trimIndent() + "\n02/04/2026,Bank,-7,USD,Food,Lunch\n").toByteArray())
        assertThat(grown.entries.map { it.description }).containsExactly("Lunch")
        assertThat(save()(grown, app).getOrThrow().count).isEqualTo(1)
        assertBalancesAddUp()
    }

    @Test
    fun `when something goes wrong half way, nothing is left of it`() = runBlocking {
        val first = import(list)
        val rows = (1..1_300).joinToString("\n") { "01/04/2026,Shop,-1,CHF,Gadgets,Thing $it" }
        val (plan, app) = planOf("Date,Wallet,Amount,Currency,Category,Description\n$rows".toByteArray())
        var chunks = 0
        val failing = object : ImportRepository by imports {
            override suspend fun insertTransactions(transactions: List<Transaction>) {
                check(++chunks < 3) { "The disk is full" }
                imports.insertTransactions(transactions)
            }
        }
        val steps = ArrayList<Float>()
        assertThat(save(failing)(plan, app, steps::add).isFailure).isTrue()
        assertThat(steps).isInStrictOrder()
        assertThat(allTransactions()).hasSize(4)
        assertThat(allWallets().map { it.name }).containsExactly("Cash", "Bank", "Trip")
        assertThat(ownCategories().map { it.name }).containsExactly("Taxi")
        assertThat(currencies.getCurrencyByCode("CHF")).isNull()
        // The one before can still be undone
        assertThat(undo.find()?.import).isEqualTo(first)

        assertThat(save()(plan, app).getOrThrow().count).isEqualTo(1_300)
        assertBalancesAddUp()
    }

    @Test
    fun `an import that is stopped leaves nothing behind`() = runBlocking {
        val rows = (1..3_000).joinToString("\n") { "01/04/2026,Shop,-1,Thing $it" }
        val (plan, app) = planOf("Date,Wallet,Amount,Description\n$rows".toByteArray())
        lateinit var job: Job
        job = launch(Dispatchers.Default) { save()(plan, app) { step -> if (step > 0.4f) job.cancel() } }
        job.join()
        assertThat(job.isCancelled).isTrue()
        job.cancelAndJoin()
        assertThat(allTransactions()).isEmpty()
        assertThat(allWallets()).isEmpty()
        assertThat(undo.find()).isNull()
    }

    @Test
    fun `undoing after the user went on using what came with the import`() = runBlocking {
        val import = import(list)
        val bank = allWallets().first { it.name == "Bank" }
        val cash = allWallets().first { it.name == "Cash" }
        val taxi = ownCategories().single()

        fun expense(wallet: Wallet, amount: String) = Transaction(
            id = "own", amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = "Mine", categoryId = "expense_food",
            fromWalletId = wallet.id, toWalletId = null
        )
        AddTransactionUseCase(transactions, balances, runner, FakeDebitCards())(expense(bank, "30.00")).getOrThrow()
        val bread = allTransactions().first { it.description == "Bread" }
        UpdateTransactionUseCase(transactions, balances, runner)(bread, bread.copy(amount = BigDecimal("12.00"))).getOrThrow()
        DeleteTransactionUseCase(transactions, balances, runner)(allTransactions().first { it.description == "Station" }).getOrThrow()
        BudgetRepositoryImpl(database.budgetDao(), owner, runner).setBudget(Budget("b", taxi.id, BigDecimal("50"), "USD"))

        val found = undo.find()!!
        assertThat(found.import).isEqualTo(import)
        assertThat(found.state.count).isEqualTo(3)
        assertThat(found.state.changed).isEqualTo(1)

        val undone = undo(import.id).getOrThrow()
        assertThat(undone.stayingWallets).containsExactly("Bank")
        assertThat(allTransactions().map { it.id }).containsExactly("own")
        // It goes on with the balance it had
        assertThat(allWallets().map { it.id to it.balance.plain() }).containsExactly(bank.id to "970")
        assertThat(wallets.getWalletById(cash.id)).isNull()
        // There is a budget for it
        assertThat(ownCategories().map { it.id }).containsExactly(taxi.id)
        assertBalancesAddUp()
        assertThat(undo(import.id).exceptionOrNull()).isInstanceOf(ImportException::class.java)
    }

    @Test
    fun `undoing takes back the fee that an imported transfer got later`() = runBlocking {
        val import = import(list)
        val bank = allWallets().first { it.name == "Bank" }
        val bread = allTransactions().first { it.description == "Bread" }
        // It was taken to the bank, not spent
        val asTransfer = bread.copy(type = TransactionType.TRANSFER, categoryId = SystemCategories.TRANSFER, toWalletId = bank.id)
        UpdateTransactionUseCase(transactions, balances, runner)(bread, asTransfer, fee = BigDecimal("1.50")).getOrThrow()
        assertThat(allTransactions()).hasSize(5)
        assertBalancesAddUp()

        assertThat(undo(import.id).getOrThrow().count).isEqualTo(5)
        assertThat(allTransactions()).isEmpty()
        assertBalancesAddUp()
    }

    @Test
    fun `an import of data that a backup has replaced can't be undone`() = runBlocking {
        val import = import(list)
        // What a restore does: the old wallets are set aside, and the same ones come back under new ids
        allTransactions().first { it.description == "Bread" }.let { transactions.updateTransaction(it.copy(fromWalletId = "restored")) }
        database.walletDao().reassignUser(listOf("alex"), "replaced")
        assertThat(undo.find()).isNull()
        val failure = undo(import.id).exceptionOrNull() as ImportException
        assertThat(failure.failure).isEqualTo(ImportFailure.UNDO_NOT_POSSIBLE)
        assertThat(allTransactions()).hasSize(4)
    }

    @Test
    fun `a wallet that was deleted during the preview stops the import`() = runBlocking {
        wallets.insertWallet(Wallet(id = "cash", name = "Cash", balance = BigDecimal("200.00"), currency = "USD"))
        val (plan, app) = planOf(list.trimIndent().toByteArray())
        wallets.deleteWallet("cash")
        val failure = save()(plan, app).exceptionOrNull() as ImportException
        assertThat(failure.failure).isEqualTo(ImportFailure.CHOICE_OUTDATED)
        assertThat(allTransactions()).isEmpty()
        assertThat(allWallets()).isEmpty()
    }

    @Test
    fun `categories of two levels, emoji and choices`() = runBlocking {
        categories.insertCategory(
            Category(id = "car", name = "Car", icon = "🚙", color = "#123456", type = TransactionType.EXPENSE, isCustom = true)
        )
        val text = """
            Date,Amount,Category,Subcategory
            01/03/2026,-10,🎨 Hobby,Paint
            02/03/2026,-12,Car,Washing
            03/03/2026,-4,Quidditch,
            04/03/2026,-5,Junk,
        """
        fun use(name: String) = CategoryUse(FileCategory(name), isIncome = false)
        import(
            text,
            ImportChoices(categories = mapOf(use("Quidditch") to CategoryChoice.Existing("expense_fitness"), use("Junk") to CategoryChoice.LeaveOut))
        )
        val own = ownCategories().associateBy { it.name }
        assertThat(own.keys).containsExactly("Car", "Hobby", "Paint", "Washing")
        assertThat(own.getValue("Hobby").icon).isEqualTo("🎨")
        assertThat(own.getValue("Paint").parentId).isEqualTo(own.getValue("Hobby").id)
        assertThat(own.getValue("Paint").icon).isEqualTo("🎨")
        assertThat(own.getValue("Washing").parentId).isEqualTo("car")
        assertThat(own.getValue("Washing").color).isEqualTo("#123456")
        assertThat(allTransactions().map { it.amount.plain() to it.categoryId }).containsExactly(
            "10" to own.getValue("Paint").id, "12" to own.getValue("Washing").id, "4" to "expense_fitness"
        )
        assertBalancesAddUp()
    }

    /** The export of a wallet as the first versions of the app wrote it, in English and with a line end of its own. */
    private fun fileOfFirstVersion(entries: List<Transaction>, walletName: String, category: String, detailed: Boolean): String {
        val utc = SimpleDateFormat(if (detailed) "yyyy-MM-dd,HH:mm:ss" else "yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = ImportSamples.utc }
        val header = if (detailed) {
            "Date,Time,Type,Amount,Currency,Category,Category Color,Description,Wallet,Transaction ID"
        } else {
            "Date,Type,Amount,Category,Description,Wallet"
        }
        return CsvFormat.BYTE_ORDER_MARK + header + "\n" + entries.joinToString("") { entry ->
            val texts = listOf(entry.description, walletName, entry.id, category).map(CsvFormat::text)
            val (description, wallet, id, name) = texts
            val start = utc.format(Date(entry.timestamp)) + ",EXPENSE,-" + entry.amount.toPlainString()
            if (detailed) "$start,EUR,$name,#FF5722,$description,$wallet,$id\n" else "$start,$name,$description,$wallet\n"
        }
    }

    // What the app writes now is read back in ExportAndImportTest
    @Test
    fun `an export of the first versions comes back as it was`() = runBlocking {
        val walletName = "=Main, \"old\""
        val food = DefaultCategories.getDefaultCategories().first { it.id == "expense_food" }
        val texts = listOf("Lunch", "=1+1", "a;=b|'c", "two\nlines, and \"quotes\"", "", "-5 off", "🍕 عربي")
        val entries = texts.mapIndexed { index, text ->
            Transaction(
                id = "t$index", amount = BigDecimal("1234.50").add(BigDecimal(index)), type = TransactionType.EXPENSE, description = text,
                categoryId = food.id, fromWalletId = "w", toWalletId = null, timestamp = ImportSamples.NOW - index * 86_400_000L
            )
        }
        for (detailed in listOf(true, false)) {
            val import = import(fileOfFirstVersion(entries, walletName, food.name, detailed).toByteArray())
            assertThat(import.app).isEqualTo(SourceApp.THIS_APP)
            assertThat(allWallets().single().name).isEqualTo(walletName)
            val saved = allTransactions().sortedByDescending { it.timestamp }
            assertThat(saved.map { it.description }).isEqualTo(texts.map { it.replace("\n", " ") })
            assertThat(saved.map { it.amount.plain() }).isEqualTo(entries.map { it.amount.plain() })
            assertThat(saved.map { it.timestamp }).isEqualTo(entries.map { it.timestamp })
            assertThat(saved.map { it.categoryId }.toSet()).containsExactly(food.id)
            undo(import.id).getOrThrow()
        }
    }

    @Test(timeout = 120_000)
    fun `twenty thousand rows do not take long`() = runBlocking {
        val rows = (0 until 20_000).joinToString("\n") { row ->
            val day = "%02d/%02d/%d".format(Locale.ROOT, row % 28 + 1, row % 12 + 1, 2010 + row % 16)
            "$day,Wallet ${row % 7},${if (row % 9 == 0) "" else "-"}${row % 500}.${row % 90 + 10},Thing ${row % 40},Note $row"
        }
        val text = "Date,Wallet,Amount,Category,Description\n$rows"
        val import = import(text.toByteArray())
        assertThat(import.count).isEqualTo(20_000)
        assertBalancesAddUp()
        assertThat(planOf(text.toByteArray()).first.duplicates).hasSize(20_000)
        assertThat(undo(import.id).getOrThrow().count).isEqualTo(20_000)
        assertThat(allWallets()).isEmpty()
    }
}
