package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.backup.folder.Patience
import com.youssefsolh.personalwallet.data.backup.lock.BackupLockImpl
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.reminders.ReminderSettingsStore
import com.youssefsolh.personalwallet.data.repository.AttachmentRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.UserDataRepositoryImpl
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.DeletionNote
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UnfinishedDeletion
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import com.youssefsolh.personalwallet.testutil.MemorySettings
import com.youssefsolh.personalwallet.testutil.put
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.spyk
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate

/**
 * "Delete all my data", when the app is closed in the middle of it: by the user, by Android, or because the phone was
 * switched off. It ends after each step in turn, and is then opened again. Everything that it keeps is really there.
 */
@RunWith(RobolectricTestRunner::class)
class UnfinishedDeletionTest {

    @get:Rule
    val space = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val card by lazy { FakeDocuments.install(File(space.root, "card")) }
    private val phones = mutableListOf<Phone>()

    @Before
    fun setUp() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        phones.forEach { it.database.close() }
        unmockkObject(WorkManager.Companion)
    }

    /** What stays when the app ends, besides its files. */
    private inner class Phone {
        val database = Room.inMemoryDatabaseBuilder(context, WalletDatabase::class.java).allowMainThreadQueries().build()
        val settings = MemorySettings()
        val vault = FakeKeyVault()

        /** For Google Drive. */
        var hasPermission = true

        init {
            phones += this
        }
    }

    private class AppHasEnded : Error()

    /** The app from one start to the next. [before] is called with the number of each step of a deletion that is to come. */
    private inner class App(private val phone: Phone, private val before: (step: Int) -> Unit = {}) {
        private val database = phone.database
        private val settings = phone.settings
        private var steps = 0

        private fun step() = before(steps++)

        private val userData = UserDataRepositoryImpl(
            database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
            database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), database.ownerDao()
        )
        private val owner = DataOwner(settings, context, FormerAccounts(context, settings, userData, database))
        private val runner = RoomTransactionRunner(database, owner)
        private val preferences = UserPreferences(context, settings)
        private val photoStore = PhotoStore(context)
        private val inbox = PictureInbox(context)
        private val photos = AttachmentRepositoryImpl(context, database.attachmentDao(), photoStore, inbox, owner, runner)
        private val folder = BackupFolder(context.contentResolver, settings, BackupRecords(settings), owner, Patience(5_000))
        private val lock = BackupLockImpl(context.noBackupFilesDir, phone.vault, settings, rounds = 3, pausesMs = emptyList())
        private val traffic = BackupTraffic()
        private val photoReturn =
            PhotoReturn(context, settings, database.attachmentDao(), owner, PhotoFilesImpl(photoStore), mockk(), folder, preferences, traffic)
        private val note = DeletionNoteFile(context)
        private val reminders = ReminderSettingsStore(settings, phone.vault)

        // The real parts do the work. Only calling them through a mock lets the app end in between
        private val cleaner = DeviceDataCleanerImpl(
            context,
            crashNotes = spyk(CrashNotes.of(context)) { every { deleteAll() } answers { step(); callOriginal() } },
            userPreferences = mockk { coEvery { forgetEverything() } coAnswers { step(); preferences.forgetEverything() } },
            owner = mockk { coEvery { startOver() } coAnswers { step(); owner.startOver() } },
            autoBackupScheduler = mockk { every { cancelAll() } answers { step() } },
            photoReturn = mockk { coEvery { cancel() } coAnswers { step(); photoReturn.cancel() } },
            backupFolder = mockk { coEvery { forget() } coAnswers { step(); folder.forget() } },
            csvExporter = mockk { every { deleteAll() } answers { step(); ExportFolder(context).deleteAll() } },
            reminderNotifier = mockk { every { removeAll() } answers { step() } },
            reminderPlanner = mockk { every { forgetLater() } answers { step() } },
            reminderSettings = mockk { coEvery { forgetNoteKey() } coAnswers { step(); reminders.forgetNoteKey() } },
            pictureInbox = spyk(inbox) { every { clear(any()) } answers { step(); callOriginal() } },
            attachmentRepository = object : AttachmentRepository by photos {
                override suspend fun clearAway(now: Long) = step().also { photos.clearAway(now) }
            },
            backupLock = object : BackupLockControl by lock {
                override suspend fun turnOff() = step().also { lock.turnOff() }
            },
            maintenance = mockk { coEvery { forgetSizes() } coAnswers { step() } }
        )

        private val deleteAll = DeleteAllUserDataUseCase(
            userData,
            backupRepository = mockk { coEvery { deleteAllDriveBackups() } coAnswers { step(); Result.success(Unit) } },
            driveAccount = object : DriveAccount {
                override val address = preferences.driveAccount
                override suspend fun disconnect() = preferences.setDriveAccount(null)
                override suspend fun giveBackPermission(): Boolean {
                    step()
                    // As in Google's own answer, it takes the address
                    if (address.first() != null) phone.hasPermission = false
                    disconnect()
                    return true
                }
            },
            deviceDataCleaner = cleaner,
            transactionRunner = object : TransactionRunner {
                override suspend fun <R> runInTransaction(block: suspend () -> R): R = step().let { runner.runInTransaction(block) }
            },
            backupTraffic = traffic,
            note = object : DeletionNote by note {
                override suspend fun write(deletion: UnfinishedDeletion) = step().also { note.write(deletion) }
                override suspend fun remove() = step().also { note.remove() }
            }
        )

        /** Whoever has used the app for a while has a bit of everything. */
        suspend fun use() {
            // Of a database that could not be opened, and that made way for this one
            val files = DatabaseFiles(context)
            files.database.apply { parentFile?.mkdirs() }.writeText("encrypted")
            files.key.writeText("the key for it")
            DatabaseRecovery(context, files).setAside()

            addWallet("Pocket")
            val receipt = photoStore.put(ByteArray(100), recordId = "t")
            database.attachmentDao().insert(receipt.toEntity(owner.id()))
            preferences.setThemeMode(ThemeMode.DARK)
            preferences.setDriveAccount("alex@example.com")
            preferences.setAutoBackup(FolderStorage.RECORD_ID, AutoBackupSettings(AutoBackupInterval.DAILY))
            folder.choose(card.tree)
            lock.turnOn("my dog eats blue socks".toCharArray())
            CrashNotes.of(context).record(IllegalStateException())
            ExportFolder(context).create("Everything.csv") { it.write(1) }
            inbox.prepareShot()
            reminders.setToldOn(LocalDate.now().toEpochDay(), setOf("a checksum"))
            assertThat(phone.vault.keys).containsKey("told_reminders")
        }

        suspend fun addWallet(name: String) {
            database.currencyDao().insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true).toEntity())
            database.walletDao().insertWallet(Wallet(id = name, name = name, balance = BigDecimal.TEN).toEntity(owner.id()))
        }

        suspend fun countWallets(): Int = userData.countWallets(owner.id())

        /** What the user asks for in the settings. Returns null when the app has ended in the middle of it. */
        suspend fun deleteEverything(): Result<Boolean>? = try {
            deleteAll(alsoDeleteDriveBackups = true)
        } catch (e: AppHasEnded) {
            null
        }

        /** What the app does before it shows anything. Returns null when it has ended in the middle of it. */
        suspend fun start(): Result<Unit>? = try {
            deleteAll.finish()
        } catch (e: AppHasEnded) {
            null
        }
    }

    /** One that has ended does nothing any more, whatever it was about to do. */
    private fun appThatEndsBefore(step: Int, phone: Phone) = App(phone) { if (it >= step) throw AppHasEnded() }

    private fun File.names(): List<String> = walk().filter { it.isFile }.map { it.name }.toList()

    /** As if the app had just been installed, except for how it looks. */
    private suspend fun assertNothingIsLeft(phone: Phone, case: String) {
        assertWithMessage(case).that(phone.database.ownerDao().lastChanges()).isEmpty()
        assertWithMessage(case).that(phone.database.currencyDao().getAllCurrencies().first()).isEmpty()
        assertWithMessage(case).that(phone.settings.data.value.asMap().keys.map { it.name })
            .containsExactly("theme_mode", "guest_user_id", "data_owner")
        assertWithMessage(case).that(context.noBackupFilesDir.names()).containsExactly("guest_id", "data_owner")
        assertWithMessage(case).that(context.cacheDir.names()).isEmpty()
        assertWithMessage(case).that(context.getDatabasePath("any").parentFile!!.names()).isEmpty()
        assertWithMessage(case).that(phone.vault.keys).isEmpty()
        assertWithMessage(case).that(phone.hasPermission).isFalse()
        assertWithMessage(case).that(context.contentResolver.persistedUriPermissions).isEmpty()
        assertWithMessage(case).that(DatabaseRecovery.isAutoBackupHeld(context)).isFalse()
    }

    /** Once the first record is gone, all the rest goes too. Before that everything is as it was. */
    @Test
    fun `after whatever step the app ends, the next start does the rest`() = runBlocking {
        var step = 0
        do {
            val phone = Phone()
            App(phone).use()
            val isDone = appThatEndsBefore(step, phone).deleteEverything() != null
            val case = "The app has ended before step $step"
            val hasBegun = isDone || DeletionNoteFile(context).read() != null

            val next = App(phone)
            assertWithMessage(case).that(next.start()!!.isSuccess).isTrue()
            if (!hasBegun) {
                assertWithMessage(case).that(next.countWallets()).isEqualTo(1)
                assertWithMessage(case).that(next.deleteEverything()!!.getOrThrow()).isTrue()
            }
            assertNothingIsLeft(phone, case)
            step++
        } while (!isDone)
        assertThat(step).isAtLeast(18)
    }

    @Test
    fun `the start that does the rest can be cut short as well`() = runBlocking {
        var step = 0
        do {
            val phone = Phone()
            App(phone).use()
            // The records are gone by then
            assertThat(appThatEndsBefore(3, phone).deleteEverything()).isNull()
            assertThat(phone.database.ownerDao().lastChanges()).isEmpty()
            val isDone = appThatEndsBefore(step, phone).start() != null
            assertThat(App(phone).start()!!.isSuccess).isTrue()
            assertNothingIsLeft(phone, "The second start has ended before step $step")
            step++
        } while (!isDone)
        assertThat(step).isAtLeast(17)
    }

    /** The first two are the backups in Google Drive and the note, the last two the size of the file and the note again. */
    @Test
    fun `a step that fails keeps no other from being done`() = runBlocking {
        suspend fun stepsWhen(failing: Int?): Triple<Int, Result<Boolean>, Phone> {
            val phone = Phone()
            App(phone).use()
            var count = 0
            val result = App(phone) { count++; if (it == failing) throw IOException("No space left on device") }.deleteEverything()!!
            return Triple(count, result, phone)
        }
        val (all, result, _) = stepsWhen(failing = null)
        assertThat(result.isSuccess).isTrue()
        for (failing in RECORDS until all - 2) {
            val (count, failure, phone) = stepsWhen(failing)
            // The records that are left keep their owner, and the app goes on showing them
            assertWithMessage("$failing").that(count).isEqualTo(if (failing == RECORDS) all - 1 else all)
            assertWithMessage("$failing").that(failure.exceptionOrNull()).hasMessageThat().isEqualTo("No space left on device")
            assertWithMessage("$failing").that(App(phone).countWallets()).isEqualTo(if (failing == RECORDS) 1 else 0)
        }
    }

    @Test
    fun `what is entered afterwards stays, also when something could not be deleted`() = runBlocking {
        for (failing in listOf(null, 1, 3, 9, 15)) {
            val phone = Phone()
            App(phone).use()
            val result = App(phone) { if (it == failing) throw IOException("No space left on device") }.deleteEverything()!!
            // Without a note it goes on. Nothing is left that could be found at the next start
            assertWithMessage("$failing").that(result.isSuccess).isEqualTo(failing == null || failing == 1)

            App(phone).addWallet("New")
            val next = App(phone)
            assertThat(next.start()!!.isSuccess).isTrue()
            assertWithMessage("$failing").that(next.countWallets()).isEqualTo(1)
            assertThat(next.deleteEverything()!!.getOrThrow()).isTrue()
        }
    }

    private companion object {
        /** The step that deletes the records. */
        const val RECORDS = 2
    }
}
