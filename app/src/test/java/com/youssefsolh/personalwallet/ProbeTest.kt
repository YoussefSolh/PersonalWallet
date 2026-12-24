package com.youssefsolh.personalwallet

import android.content.ComponentName
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dataStore
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.photos.PhotoCipher
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.backup.BackupArchive
import com.youssefsolh.personalwallet.data.repository.BackupRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.UserDataRepositoryImpl
import com.youssefsolh.personalwallet.di.DatabaseModule
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.BudgetCarryOver
import com.youssefsolh.personalwallet.domain.util.GoalPlanner
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.testutil.photoStoreIn
import com.youssefsolh.personalwallet.testutil.put
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal fun note(text: String) = synchronized(ProbeTest::class.java) {
    File("build/outputs/roborazzi").mkdirs()
    File("build/outputs/roborazzi/probe_actual.png").appendText(text + "\n")
}

internal inline fun <T> timed(what: String, block: () -> T): T {
    val start = System.nanoTime()
    try {
        return block().also { note("$what: ${(System.nanoTime() - start) / 1_000_000} ms") }
    } catch (e: Throwable) {
        note("$what: ${e.javaClass.name}: ${e.message?.take(300)} after ${(System.nanoTime() - start) / 1_000_000} ms")
        throw e
    }
}

/** Only for measuring. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h1200dp-xhdpi")
class ProbeTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    @get:Rule
    val temporary = TemporaryFolder()

    private val app: WalletApplication = ApplicationProvider.getApplicationContext()
    private val database = WalletDatabase.buildDatabase(app)
    private val started = mutableListOf<ActivityController<MainActivity>>()

    @Before
    fun setUp() {
        mockkObject(DatabaseModule, WorkManager.Companion)
        every { DatabaseModule.provideWalletDatabase(any()) } returns database
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        runBlocking {
            UserPreferences(app, app.dataStore).setAppLockEnabled(false)
            app.dataStore.edit { it[stringPreferencesKey("data_owner")] = OWNER }
        }
    }

    @After
    fun tearDown() {
        started.forEach { it.close() }
        unmockkObject(DatabaseModule, WorkManager.Companion)
    }

    private val now = System.currentTimeMillis()

    private fun name(index: Int, length: Int): String = buildString {
        append("Account number $index ")
        while (this.length < length) append("for daily things and more ")
    }.take(length)

    private fun wallet(index: Int, change: (Wallet) -> Wallet = { it }) = change(
        Wallet(id = "w$index", name = name(index, 30), balance = BigDecimal("10.00"), openingBalance = BigDecimal("10.00"), currency = "USD", createdAt = index.toLong(), updatedAt = 1)
    )

    private fun data(
        wallets: List<Wallet>,
        budgets: List<Budget> = emptyList(),
        categories: List<Category> = emptyList(),
        currencies: List<Currency> = listOf(Currency("USD", "US Dollar", "$", isDefault = true)),
        debts: List<PersonDebt> = emptyList()
    ) = BackupData(
        wallets = wallets,
        transactions = listOf(
            Transaction(
                id = "t", amount = BigDecimal("2.50"), type = TransactionType.EXPENSE, description = "Coffee", categoryId = "expense_food",
                fromWalletId = wallets.first().id, toWalletId = null, timestamp = now
            )
        ),
        categories = categories, currencies = currencies, budgets = budgets, personDebts = debts
    )

    private fun restore(data: BackupData) = runBlocking {
        val owner: DataOwner = mockk()
        coEvery { owner.id() } returns OWNER
        val times = object : BackupTimeStore {
            val restoredAt = MutableStateFlow<Long?>(null)
            override fun lastBackupTime(userId: String) = MutableStateFlow<Long?>(null)
            override suspend fun setLastBackupTime(userId: String, time: Long?) = Unit
            override fun restoreTime(userId: String) = restoredAt
            override suspend fun setRestoreTime(userId: String, time: Long?) { restoredAt.value = time }
            override suspend fun releaseAutoBackup() = Unit
        }
        val userData = UserDataRepositoryImpl(
            database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
            database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.ownerDao()
        )
        val text = BackupFormat.encode(data)
        note("  the file has ${text.length / 1024} kB")
        BackupRepositoryImpl(
            database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
            database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(),
            userData, mockk(), mockk(), owner, RoomTransactionRunner(database, owner), times
        ).restoreBackup(BackupFormat.decode(text)).getOrThrow()
    }

    private fun name(@StringRes id: Int): String = app.getString(id)
    private val latest: SemanticsMatcher get() = hasContentDescription("Coffee", substring = true) and hasClickAction()

    private fun openHome(what: String) {
        val request = Intent.makeMainActivity(ComponentName(app, MainActivity::class.java))
        timed(what) {
            val activity = Robolectric.buildActivity(MainActivity::class.java, request).also { started += it }
            activity.setup()
            rule.waitUntilAtLeastOneExists(latest, 240_000L)
        }
    }

    @Test
    fun home1Usual() {
        restore(data(List(5) { wallet(it) }))
        openHome("Home, usual (first)")
    }

    @Test
    fun home2Usual() {
        restore(data(List(5) { wallet(it) }))
        openHome("Home, usual (again)")
    }

    @Test(timeout = 400_000)
    fun home3Goals() {
        val goals = List(1_000) {
            wallet(it) { w ->
                w.copy(kind = WalletKind.SAVINGS, goalAmount = BigDecimal("100000"), goalDate = 7_289_000_000_000L, createdAt = -2_208_000_000_000L + it)
            }
        }
        restore(data(listOf(wallet(5_000)) + goals))
        openHome("Home with 1000 goals")
    }

    @Test(timeout = 400_000)
    fun home4Names() {
        restore(data(listOf(wallet(0)) + List(3_000) { wallet(it + 1) { w -> w.copy(name = name(it, 200), isInTotal = false) } }))
        openHome("Home with 3000 long names")
    }

    @Test(timeout = 400_000)
    fun home5Budgets() {
        val categories = List(1_000) { Category("c$it", "C $it", "🍎", "#112233", TransactionType.EXPENSE, isCustom = true) }
        val budgets = List(1_000) {
            Budget("b$it", "c$it", BigDecimal("5"), "USD", createdAt = 946_684_800_000L, updatedAt = 946_684_800_000L, period = BudgetPeriod.WEEK, carriesOver = true)
        }
        restore(data(List(5) { wallet(it) }, budgets = budgets, categories = categories))
        openHome("Home with 1000 budgets")
    }

    @Test
    fun singleSteps() {
        val goal = wallet(1) { it.copy(kind = WalletKind.SAVINGS, goalAmount = BigDecimal("100000"), goalDate = 7_289_000_000_000L, createdAt = -2_208_000_000_000L) }
        repeat(200) { GoalPlanner.plan(goal, emptyList(), now) }
        timed("100 plans of a goal") { repeat(100) { GoalPlanner.plan(goal, emptyList(), now) } }
        val budget = Budget("b", "c", BigDecimal("5"), "USD", updatedAt = 946_684_800_000L, period = BudgetPeriod.WEEK, carriesOver = true)
        repeat(50) { BudgetCarryOver.past(budget, Periods(), now) }
        timed("100 budgets with everything carried over") { repeat(100) { BudgetCarryOver.past(budget, Periods(), now) } }
    }

    @Test
    fun photosInAnArchive() {
        val photo = 8 * 1024 * 1024 - PhotoCipher.EXTRA_BYTES
        val made = List(20) { index ->
            val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
            fun cipher() = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(byteArrayOf(1))
            }
            fun other() = Cipher.getInstance("AES/GCM/NoPadding", "SunJCE").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(byteArrayOf(1))
            }
            val picture = cipher().doFinal(ByteArray(photo)).copyOf(photo)
            val file = byteArrayOf(1) + nonce + (runCatching { cipher() }.getOrElse { other() }).doFinal(picture)
            Attachment(
                id = "a$index", recordId = "t", fileName = "%032x.photo".format(index),
                fileKey = android.util.Base64.encodeToString(key, android.util.Base64.NO_WRAP),
                checksum = PhotoStore.checksum(picture), size = picture.size.toLong()
            ) to file
        }
        val archive = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                made.forEach { (attachment, file) ->
                    zip.putNextEntry(ZipEntry("photos/${attachment.fileName}"))
                    zip.write(file)
                    zip.closeEntry()
                }
            }
        }.toByteArray()
        val folder = File(temporary.root, "photos")
        val files = PhotoFilesImpl(photoStoreIn(folder))
        runBlocking {
            files.takeIn(made.map { it.first }) { intake -> BackupArchive(files).readPhotos(ByteArrayInputStream(archive), intake) }
        }
        note("an archive of ${archive.size / 1024} kB with 20 photos leaves ${folder.walk().filter { it.isFile }.sumOf { it.length() } / 1024} kB")
    }

    @Test
    fun deletingEverything() {
        val marker = "Zanzibar"
        runBlocking {
            database.currencyDao().insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true).toEntity())
            database.walletDao().insertWallet(Wallet(id = "w", name = "$marker wallet", balance = BigDecimal.TEN).toEntity(OWNER))
            database.walletDao().insertWallet(Wallet(id = "o", name = "$marker other", balance = BigDecimal.TEN).toEntity("someone else"))
            repeat(300) {
                database.transactionDao().insertTransaction(
                    Transaction(
                        id = "t$it", amount = BigDecimal("2.50"), type = TransactionType.EXPENSE, description = "$marker entry $it", categoryId = "expense_food",
                        fromWalletId = "w", toWalletId = null, timestamp = now - it
                    ).toEntity(OWNER)
                )
            }
            database.personDebtDao().insertDebt(PersonDebt("d", "$marker person", DebtDirection.LENT, BigDecimal.ONE, "USD", date = 1).toEntity(OWNER))
            val photo = PhotoStore(app).put(marker.toByteArray(), recordId = "t1")
            database.attachmentDao().insert(photo.toEntity(OWNER))
            app.dataStore.edit {
                it[stringPreferencesKey("drive_account")] = "$marker@example.org"
                it[stringPreferencesKey("last_import_$OWNER")] = "{\"$marker\":1}"
                it[stringPreferencesKey("theme_mode")] = "DARK"
            }
        }
        val time = 1_766_000_000_000L
        val databases = app.getDatabasePath("wallet_database").parentFile!!
        listOf(
            File(app.cacheDir, "exports/transactions.csv"), File(app.cacheDir, "camera/x.jpg"),
            File(databases, "wallet_database.unreadable-$time"), File(databases, "wallet_database.unreadable-$time-journal"),
            File(databases, "wallet_database.empty-$time"),
            File(app.noBackupFilesDir, "database_key.unreadable-$time"), File(app.noBackupFilesDir, "encrypted_db_prefs.unreadable-$time.xml"),
            File(app.noBackupFilesDir, "crash/$time.new"), File(app.noBackupFilesDir, "photos/${"a".repeat(32)}.photo"),
            File(app.getExternalFilesDir(null), "exports/old.csv")
        ).forEach {
            it.parentFile!!.mkdirs()
            it.writeText("$marker was here")
        }
        fun files() = listOf(app.dataDir, app.getExternalFilesDir(null)!!).flatMap { root -> root.walk().filter { it.isFile }.map { root to it } }
            .joinToString("\n") { (root, file) ->
                val content = String(file.readBytes(), Charsets.ISO_8859_1)
                "    ${file.relativeTo(root)} ${file.length()} bytes" + if (marker in content || marker.map { "$it\u0000" }.joinToString("") in content) "  <-- holds the word" else ""
            }

        val request = Intent.makeMainActivity(ComponentName(app, MainActivity::class.java))
        Robolectric.buildActivity(MainActivity::class.java, request).also { started += it }.setup()
        fun waitFor(matcher: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(matcher, 60_000L)
        val gear = hasContentDescription(name(R.string.nav_settings)) and hasClickAction()
        waitFor(gear)
        note("before:\n${files()}")
        rule.onNode(gear).performClick()
        val row = hasText(name(R.string.settings_delete_data)) and hasClickAction()
        waitFor(row)
        rule.onNode(row).performScrollTo().performClick()
        val word = name(R.string.delete_data_word)
        val field = hasText(app.getString(R.string.delete_data_type_word, word)) and hasSetTextAction()
        waitFor(field)
        rule.onNode(field).performTextInput(word)
        val button = hasText(name(R.string.delete_data_confirm)) and hasClickAction()
        waitFor(button)
        rule.onNode(button).performClick()
        waitFor(hasText(name(R.string.first_start_begin)) and hasClickAction())
        rule.waitForIdle()
        note("after:\n${files()}")
        note("settings left: " + runBlocking { app.dataStore.data.first() }.asMap().keys)
    }

    private companion object {
        const val OWNER = "guest_probe"
    }
}
