package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.repository.UserDataRepositoryImpl
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.math.BigDecimal

/** Whose data the app goes on with, for every way an earlier version can have been left. */
@RunWith(RobolectricTestRunner::class)
class DataOwnerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val database = Room.inMemoryDatabaseBuilder(context, WalletDatabase::class.java).allowMainThreadQueries().build()
    private val settings: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") }
    }
    private val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(), database.budgetDao(),
        database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), database.ownerDao()
    )
    private val preferences by lazy { UserPreferences(context, settings) }

    /** The app as it is after it was started again. */
    private fun startApp() = DataOwner(
        settings, folder.root, FormerAccounts(context, settings, userData, database)
    )

    @After
    fun close() = database.close()

    private suspend fun stored(vararg values: Pair<String, String>) = settings.edit { all ->
        values.forEach { (name, value) -> all[stringPreferencesKey(name)] = value }
    }

    /** What Google's sign-in library left behind. */
    private fun signedInToGoogle(id: String) = context.getSharedPreferences(GOOGLE_FILE, Context.MODE_PRIVATE).edit()
        .putString("defaultGoogleSignInAccount", "the.account")
        .putString("googleSignInAccount:the.account", """{"id":"$id","email":"$id@example.com","displayName":"Alex","photoUrl":"https://p"}""")
        .commit()

    private suspend fun wallet(owner: String, changed: Long, id: String = "wallet of $owner") =
        database.walletDao().insertWallet(
            Wallet(id = id, name = "Cash", balance = BigDecimal.ONE, currency = "USD", updatedAt = changed).toEntity(owner)
        )

    private suspend fun walletsOf(owner: String) = database.walletDao().getAllWalletsSync(owner).map { it.id }

    @Test
    fun `a new installation gets a random id and keeps it`() = runBlocking {
        val id = startApp().id()

        assertThat(id).matches("guest_[0-9a-f-]{36}")
        assertThat(startApp().id()).isEqualTo(id)
        assertThat(startApp().installationId()).isEqualTo(id)
        assertThat(preferences.driveAccount.first()).isNull()
    }

    @Test
    fun `everyone who asks at the start gets the same id`() = runBlocking {
        val app = startApp()
        val ids = (1..20).map { async(Dispatchers.Default) { app.id() } }.awaitAll()
        assertThat(ids.distinct()).hasSize(1)
    }

    @Test
    fun `who needs the owner in a transaction does not wait for somebody who is looking for it`() = runBlocking {
        val app = startApp()
        val runner = RoomTransactionRunner(database, app)
        val isRunning = CompletableDeferred<Unit>()
        withTimeout(10_000) {
            val inTransaction = async(Dispatchers.IO) {
                runner.runInTransaction {
                    isRunning.complete(Unit)
                    // Time for the other one to begin
                    delay(100)
                    app.id()
                }
            }
            isRunning.await()
            val outside = async(Dispatchers.IO) { app.id() }
            assertThat(outside.await()).isEqualTo(inTransaction.await())
        }
    }

    @Test
    fun `the ids survive a settings file that is damaged and replaced by an empty one`() = runBlocking {
        stored("guest_user_id" to "guest_1", "session_mode" to "signed_out")
        wallet("google-1", changed = 1)
        assertThat(startApp().id()).isEqualTo("google-1")

        settings.edit { it.clear() }

        // Without its copy this would now be the guest, whose data is not that of google-1
        wallet("guest_1", changed = 2)
        assertThat(startApp().id()).isEqualTo("google-1")
        assertThat(startApp().installationId()).isEqualTo("guest_1")
    }

    @Test
    fun `a guest goes on with the guest's data, whatever else is on the phone`() = runBlocking {
        stored("guest_user_id" to "guest_1", "session_mode" to "guest")
        signedInToGoogle("google-1")
        wallet("guest_1", changed = 1)
        wallet("google-1", changed = 2)

        assertThat(startApp().id()).isEqualTo("guest_1")
        // Google's library may still have known an account, but the backups of a guest never went there
        assertThat(preferences.driveAccount.first()).isNull()
        assertThat(walletsOf("google-1")).hasSize(1)
    }

    @Test
    fun `someone signed in to Google goes on with that account's data and its Drive`() = runBlocking {
        stored("guest_user_id" to "guest_1", "session_mode" to "google", "restore_prompted_email" to "google-1@example.com")
        settings.edit { it[stringSetPreferencesKey("move_data_answered")] = setOf("google-1") }
        signedInToGoogle("google-1")
        preferences.setAutoBackup("google-1", AutoBackupSettings(AutoBackupInterval.WEEKLY))
        preferences.setLastBackupTime("google-1", 5L)
        wallet("google-1", changed = 1)
        // Changed later, for example by a restore, but not what was on the screen
        wallet("google-2", changed = 2)
        wallet("guest_1", changed = 3)

        val app = startApp()

        assertThat(app.id()).isEqualTo("google-1")
        assertThat(app.installationId()).isEqualTo("guest_1")
        assertThat(preferences.driveAccount.first()).isEqualTo("google-1@example.com")
        assertThat(preferences.autoBackup(app.id()).first().interval).isEqualTo(AutoBackupInterval.WEEKLY)
        assertThat(preferences.lastBackupTime(app.id()).first()).isEqualTo(5L)
        // The rest of what was stored about the person is gone
        assertThat(context.getSharedPreferences(GOOGLE_FILE, Context.MODE_PRIVATE).all).isEmpty()
        assertThat(settings.data.first().asMap().keys.map { it.name })
            .containsNoneOf("session_mode", "restore_prompted_email", "move_data_answered")
        assertThat(startApp().id()).isEqualTo("google-1")
    }

    @Test
    fun `the first versions stored no session, but Google's file tells`() = runBlocking {
        signedInToGoogle("google-1")
        wallet("google-1", changed = 1)
        wallet("google-2", changed = 2)

        assertThat(startApp().id()).isEqualTo("google-1")
        assertThat(preferences.driveAccount.first()).isEqualTo("google-1@example.com")
    }

    @Test
    fun `without a usable Google file it is whoever changed something last`() = runBlocking {
        stored("session_mode" to "google")
        context.getSharedPreferences(GOOGLE_FILE, Context.MODE_PRIVATE).edit().putString("defaultGoogleSignInAccount", "x").commit()
        wallet("google-1", changed = 1)
        database.personDebtDao().insertDebt(
            PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal.ONE, "USD", date = 1L, updatedAt = 9L).toEntity("google-2")
        )

        assertThat(startApp().id()).isEqualTo("google-2")
        assertThat(preferences.driveAccount.first()).isNull()
    }

    @Test
    fun `an account that was signed in but has no data does not hide the data there is`() = runBlocking {
        stored("session_mode" to "google")
        signedInToGoogle("google-1")
        wallet("google-2", changed = 1)

        assertThat(startApp().id()).isEqualTo("google-2")
    }

    @Test
    fun `an account whose data can not be opened just now is waited for`() = runBlocking {
        stored("guest_user_id" to "guest_1", "session_mode" to "google")
        signedInToGoogle("google-1")
        preferences.setAutoBackup("google-1", AutoBackupSettings(AutoBackupInterval.DAILY))

        val id = startApp().id()

        assertThat(id).isEqualTo("google-1")
        assertThat(preferences.autoBackup(id).first().interval).isEqualTo(AutoBackupInterval.DAILY)
    }

    @Test
    fun `after signing out it is whoever changed something last, but nobody without a face`() = runBlocking {
        stored("guest_user_id" to "guest_1", "session_mode" to "signed_out")
        signedInToGoogle("google-1")
        wallet("google-1", changed = 5)
        wallet("guest_1", changed = 4)
        wallet("replaced_by_restore:google-1", changed = 9)
        wallet("ORPHANED_DATA", changed = 8)
        database.categoryDao().insertCategory(
            Category("food", "Food", "🍎", "#FFFFFF", TransactionType.EXPENSE, isDefault = true, updatedAt = 99).toEntity("default")
        )

        assertThat(startApp().id()).isEqualTo("google-1")
        // They had signed out. Google is asked again when they want backups there
        assertThat(preferences.driveAccount.first()).isNull()
        assertThat(walletsOf("replaced_by_restore:google-1")).hasSize(1)
    }

    @Test
    fun `an installation without any data goes on with its own id`() = runBlocking {
        stored("guest_user_id" to "guest_1", "session_mode" to "signed_out")
        assertThat(startApp().id()).isEqualTo("guest_1")
    }

    @Test
    fun `data from before there were owners joins the owner`() = runBlocking {
        stored("guest_user_id" to "guest_1", "session_mode" to "guest")
        wallet("guest_1", changed = 1, id = "mine")
        wallet("ORPHANED_DATA", changed = 2, id = "found")

        assertThat(walletsOf(startApp().id())).containsExactly("mine", "found")
        Unit
    }

    @Test
    fun `after everything was deleted the next user has new ids`() = runBlocking {
        val app = startApp()
        val before = app.id()

        app.startOver()

        assertThat(app.id()).isNotEqualTo(before)
        assertThat(startApp().id()).isEqualTo(app.id())
        assertThat(startApp().installationId()).isEqualTo(app.id())
    }

    private companion object {
        const val GOOGLE_FILE = "com.google.android.gms.signin"
    }
}
