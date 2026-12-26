package com.youssefsolh.personalwallet.data.exporting

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.data.importing.ImportRepositoryImpl
import com.youssefsolh.personalwallet.data.importing.LastImportStoreImpl
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.importing.GetImportSurroundingsUseCase
import com.youssefsolh.personalwallet.domain.importing.ImportChoices
import com.youssefsolh.personalwallet.domain.importing.ImportPlan
import com.youssefsolh.personalwallet.domain.importing.ImportPlanner
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.importing.SaveImportUseCase
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.shares
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.presentation.exporting.TranslatedExportWords
import com.youssefsolh.personalwallet.presentation.importing.TranslatedCategoryNames
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.startFileProvider
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigDecimal
import java.util.Locale

/** What one app exports, another one imports: nothing of the transactions may get lost on the way. */
@RunWith(RobolectricTestRunner::class)
class ExportAndImportTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    @get:Rule
    val settings = TemporaryFolder()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val old = ExportExample(context, time)
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private var count = 0

    @Before
    fun setUp() {
        startFileProvider(context)
        runBlocking {
            old.fill()
            old.addBills()
        }
    }

    @After
    fun tearDown() {
        old.close()
        scope.cancel()
        File(context.cacheDir, "exports").deleteRecursively()
    }

    private fun speak(language: AppLanguage, country: String) {
        RuntimeEnvironment.setQualifiers("+${language.tag}")
        Locale.setDefault(language.localeIn(country))
    }

    private suspend fun exportEverything(): ByteArray =
        old.exporter(TranslatedExportWords(context)).export(ExportChoice()) {}.getOrThrow().file.readBytes()

    private suspend fun transactionsTable(): ByteArray = Spreadsheet.unpack(exportEverything()).values.first()

    /** Reads the file in [app] without any help, and saves what is in it. */
    private suspend fun import(app: ExportExample, bytes: ByteArray): ImportPlan {
        val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
        val imports = ImportRepositoryImpl(app.database.importDao(), owner)
        val store = LastImportStoreImpl(
            PreferenceDataStoreFactory.create(scope = scope) { File(settings.root, "settings${count++}.preferences_pb") }, owner, FakeKeyVault()
        )
        val file = OpenedFile.open(bytes, null, app.currencies.getAllCurrencies().first(), System.currentTimeMillis())
        val reading = file.findReading()
        assertThat(reading.app).isEqualTo(SourceApp.THIS_APP)
        // The user is not asked anything
        assertThat(reading.isSure).isTrue()
        val content = file.read(reading)
        assertThat(content.unreadable.map { it.text }).isEmpty()
        val surroundings = GetImportSurroundingsUseCase(app.wallets, app.categories, app.currencies, imports)(content)
        val planner = ImportPlanner(content, reading, surroundings, TranslatedCategoryNames(context).get(), "file.csv", System.currentTimeMillis())
        val plan = planner.plan(ImportChoices(withFuture = true))
        assertThat(plan.isReady).isTrue()
        SaveImportUseCase(
            app.wallets, app.categories, app.currencies, AddCurrencyUseCase(app.currencies, app.runner), imports, store, app.runner
        )(plan, reading.app).getOrThrow()
        return plan
    }

    /**
     * Everything about a transaction that the import can express. Wallets are told by name and
     * currency, because their ids are new, and what the app corrected itself by what it changed.
     */
    private suspend fun ExportExample.describe(names: Map<String, String> = emptyMap()): List<String> {
        val wallets = ExportRepositoryImpl(database.exportDao(), database.attachmentDao(), mockk { coEvery { id() } returns "alex" })
            .getWalletsEvenIfDeleted().associate { it.id to (names[it.id] ?: it.name) + " " + it.currency }
        val categories = categories.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
        fun category(categoryId: String): String {
            val category = categories.getValue(categoryId)
            // The built-in ones are the same in both apps, the others have new ids
            fun name(id: String) = categories.getValue(id).let { if (it.isDefault) it.id else it.name }
            return listOfNotNull(category.parentId?.let(::name), name(category.id)).joinToString(" > ")
        }
        return allTransactions().map { entry ->
            val isCorrection = entry.categoryId in SystemCategories.notInReports
            val kind = if (isCorrection) "balance" else entry.type.name
            val what = if (isCorrection || entry.type == TransactionType.TRANSFER) "" else category(entry.categoryId)
            val arrived = if (entry.type == TransactionType.TRANSFER) entry.destinationAmount else null
            listOf(
                entry.timestamp / 1_000, kind, entry.amount.plain(), wallets[entry.fromWalletId], wallets[entry.toWalletId], arrived?.plain(), what,
                entry.userDescription.replace("\n", " "), entry.tags, entry.originalCurrency,
                // Without the debts of the friends, what the user has paid is an ordinary expense
                entry.sharedTotal?.takeIf { entry.isPaidByOthers }?.plain(),
                entry.parts.map { listOf(category(it.categoryId), it.amount.plain(), it.description.replace("\n", " ")) }
            ).joinToString(" | ")
        }.sorted()
    }

    private fun BigDecimal.plain() = stripTrailingZeros().toPlainString()

    /** The one wallet that has another name in the file: nothing but its currency told it apart. */
    private val renamed = mapOf("cash2" to "Cash (EUR)")

    @Test
    fun `in every language a new app reads back what an old one has written`() = runBlocking<Unit> {
        val expected = old.describe(renamed)
        assertThat(expected.size).isAtLeast(30)
        // The region decides on the signs in the numbers: a point, a comma, and the point with semicolons
        val countries = mapOf(AppLanguage.ARABIC to "EG", AppLanguage.SPANISH to "ES", AppLanguage.INDONESIAN to "ID", AppLanguage.RUSSIAN to "RU")
        for (language in AppLanguage.entries) {
            speak(language, countries[language] ?: "US")
            val table = transactionsTable()
            val new = ExportExample(context, time)
            try {
                new.setUp()
                val plan = import(new, table)
                assertWithMessage(language.name).that(new.describe()).isEqualTo(expected)
                assertWithMessage(language.name).that(CheckBalancesUseCase(new.wallets, new.transactions, new.runner)().getOrThrow()).isEmpty()
                assertWithMessage(language.name).that(plan.duplicates).isEmpty()

                // The table does not say what the wallets started with. Apart from that the balances are the same
                val balances = new.allWallets().associate { it.name to it.balance.plain() }
                for (wallet in old.allWallets()) {
                    val name = renamed[wallet.id] ?: wallet.name
                    assertWithMessage("${language.name} $name").that(balances[name] ?: "0").isEqualTo((wallet.balance - wallet.openingBalance).plain())
                }
            } finally {
                new.close()
            }
        }
    }

    @Test
    fun `an app that has everything already finds nothing new in it`() = runBlocking<Unit> {
        speak(AppLanguage.FRENCH, "FR")
        val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
        val imports = ImportRepositoryImpl(old.database.importDao(), owner)
        val file = OpenedFile.open(transactionsTable(), null, old.currencies.getAllCurrencies().first(), System.currentTimeMillis())
        val reading = file.findReading()
        val content = file.read(reading)
        val surroundings = GetImportSurroundingsUseCase(old.wallets, old.categories, old.currencies, imports)(content)
        val planner = ImportPlanner(content, reading, surroundings, TranslatedCategoryNames(context).get(), "file.csv", System.currentTimeMillis())
        val plan = planner.plan(ImportChoices(withFuture = true))
        // The code in each row tells, also for savings goals and deleted wallets, which the import takes for new ones
        assertThat(plan.entries).isEmpty()
        assertThat(plan.duplicates).hasSize(old.allTransactions().size)
        // Its own categories are found again, also below a built-in one whose name is translated
        val categories = planner.plan(ImportChoices(withFuture = true, withDuplicates = true)).categories.filter { it.count > 0 }
        assertThat(categories.filter { it.isNew }.map { it.use.category?.name }).containsExactly("Cigars")
    }

    /** On a phone nobody has to unpack anything. */
    @Test
    fun `the file with everything can be picked as it is`() = runBlocking<Unit> {
        speak(AppLanguage.CHINESE, "CN")
        val everything = exportEverything()
        val address = Uri.parse("content://files/export.zip")
        shadowOf(context.contentResolver).registerInputStreamSupplier(address) { ByteArrayInputStream(everything) }
        assertThat(ImportFiles(context).read(address).getOrThrow().bytes).isEqualTo(Spreadsheet.unpack(everything).values.first())
    }

    /** The menu of a wallet writes its own table, in a short and in a detailed form. */
    @Test
    fun `the tables of a single wallet come back as well`() = runBlocking<Unit> {
        val categories = old.categories.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
        speak(AppLanguage.PORTUGUESE, "BR")
        for (detailed in listOf(true, false)) {
            val wallet = checkNotNull(old.wallets.getWalletById("bank"))
            val rows = old.transactions.getTransactionsByWallet("bank").first().map { TransactionWithCategory(it, categories[it.categoryId], "bank", wallet.unit) }
            old.walletExporter(TranslatedExportWords(context)).export(rows, wallet.name, detailed).getOrThrow()
            val file = File(context.cacheDir, "exports").walk().single { it.isFile }
            val new = ExportExample(context, time)
            try {
                new.setUp()
                import(new, file.readBytes())
                // Nothing in the short one says which rows are parts of one transaction
                assertThat(new.allTransactions().size).isEqualTo(if (detailed) rows.size else rows.sumOf { it.transaction.shares.size })
                val bank = new.allWallets().single { it.name == wallet.name }
                assertThat(bank.balance.plain()).isEqualTo((wallet.balance - wallet.openingBalance).plain())
                // Only the detailed one knows the other ends of the transfers
                assertThat(new.allWallets().size > 1).isEqualTo(detailed)
                val transfers = new.allTransactions().count { it.type == TransactionType.TRANSFER }
                assertThat(transfers).isEqualTo(if (detailed) rows.count { it.transaction.type == TransactionType.TRANSFER } else 0)
            } finally {
                new.close()
                file.delete()
            }
        }
    }

    @Test
    fun `the same table a second time brings nothing new, also of what somebody else has paid`() = runBlocking<Unit> {
        speak(AppLanguage.ENGLISH, "US")
        val table = transactionsTable()
        val new = ExportExample(context, time)
        try {
            new.setUp()
            assertThat(import(new, table).entries.count { it.isPaidByOthers }).isGreaterThan(0)
            val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
            val file = OpenedFile.open(table, null, new.currencies.getAllCurrencies().first(), System.currentTimeMillis())
            val content = file.read(file.findReading())
            val surroundings = GetImportSurroundingsUseCase(new.wallets, new.categories, new.currencies, ImportRepositoryImpl(new.database.importDao(), owner))(content)
            val again = ImportPlanner(content, file.findReading(), surroundings, TranslatedCategoryNames(context).get(), "file.csv", System.currentTimeMillis())
                .plan(ImportChoices(withFuture = true))
            assertThat(again.duplicates.count { it.isPaidByOthers }).isEqualTo(content.entries.count { it.isPaidByOthers })
            assertThat(again.entries.filter { it.isPaidByOthers }).isEmpty()
        } finally {
            new.close()
        }
    }
}
