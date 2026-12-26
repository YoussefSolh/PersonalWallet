package com.youssefsolh.personalwallet.data.repository

import android.app.Application
import android.database.sqlite.SQLiteFullException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.DeviceDataCleanerImpl
import com.youssefsolh.personalwallet.data.local.RoomDataMaintenance
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.testutil.FakeBackupLockControl
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.TestPictures
import com.youssefsolh.personalwallet.testutil.photoStoreIn
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.math.BigDecimal

/** Photos from the picture to the file and the database, and their way out again. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachmentRepositoryTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val database = Room.inMemoryDatabaseBuilder(context, WalletDatabase::class.java).allowMainThreadQueries().build()
    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val runner = RoomTransactionRunner(database, owner)
    private val folder = File(context.noBackupFilesDir, "photos")
    private val inbox = PictureInbox(context)
    private val photos = repository(PhotoStore(context))

    private val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    private val debts = PersonDebtRepositoryImpl(database.personDebtDao(), owner, runner)
    private val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), database.ownerDao()
    )
    private val times = object : BackupTimeStore {
        val restoredAt = MutableStateFlow<Long?>(null)
        override fun lastBackupTime(userId: String) = MutableStateFlow<Long?>(null)
        override suspend fun setLastBackupTime(userId: String, time: Long?) = Unit
        override fun restoreTime(userId: String) = restoredAt
        override suspend fun setRestoreTime(userId: String, time: Long?) { restoredAt.value = time }
        override suspend fun releaseAutoBackup() = Unit
    }
    private val backups = BackupRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(),
        userData, mockk(), mockk(), owner, runner, times, FakeReminderStore()
    )
    private val databaseSetAside =
        File(context.getDatabasePath(WalletDatabase.DATABASE_NAME).parentFile, "wallet_database.unreadable-1766000000000")

    private val now = System.currentTimeMillis()
    private val picture by lazy { TestPictures.source(TestPictures.jpeg(TestPictures.corners(300, 200))) }

    private fun repository(store: PhotoStore, runner: TransactionRunner = this.runner) =
        AttachmentRepositoryImpl(context, database.attachmentDao(), store, inbox, owner, runner)

    /** What a new start of the app has: nothing is held any more. */
    private fun afterRestart() = repository(PhotoStore(context))

    private fun files() = folder.list().orEmpty().toList()

    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    private fun entry(id: String) = Transaction(
        id = id, amount = BigDecimal("1.00"), type = TransactionType.EXPENSE, description = "Lunch",
        categoryId = "food", fromWalletId = "w", toWalletId = null, timestamp = 1L
    )

    private suspend fun add(recordId: String = "t") = photos.add(recordId, picture).getOrThrow()

    @Before
    fun setUp() = runBlocking {
        CurrencyRepositoryImpl(database.currencyDao(), runner)
            .insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
            .insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal("10.00"), currency = "USD"))
        transactions.insertTransaction(entry("t"))
    }

    @After
    fun tearDown() {
        database.close()
        folder.deleteRecursively()
        databaseSetAside.delete()
    }

    // ---- Adding and reading

    @Test
    fun `a photo is added to its entry and read again`() = runBlocking {
        val photo = add()

        assertThat(photos.observePhotos("t").first()).containsExactly(photo)
        assertThat(photos.observeRecordsWithPhotos().first()).containsExactly("t")
        val read = photos.read(photo).getOrThrow()
        assertThat(TestPictures.read(read).width).isEqualTo(300)
        // On the phone there is only what nobody can read without the key from the database
        assertThat(files()).containsExactly(photo.fileName)
        val file = File(folder, photo.fileName).readBytes()
        assertThat(file.toList().subList(0, 3)).isNotEqualTo(read.toList().subList(0, 3))
        assertThat(PhotoStore.pictureIn(file, photo.copy(fileKey = add().fileKey))).isNull()
    }

    @Test
    fun `there is room for five, also when they are added at the same time`() = runBlocking {
        val results = List(7) { async(Dispatchers.Default) { photos.add("t", picture) } }.awaitAll()

        assertThat(results.count { it.isSuccess }).isEqualTo(AttachmentRepository.MAX_PER_RECORD)
        assertThat(results.filter { it.isFailure }.map { it.error() }.toSet()).containsExactly(DomainError.TOO_MANY_PHOTOS)
        assertThat(files()).hasSize(AttachmentRepository.MAX_PER_RECORD)
        // Another entry has room of its own
        assertThat(photos.add("another", picture).isSuccess).isTrue()
    }

    @Test
    fun `more than five, which only a strange backup can bring, are not all shown`() = runBlocking {
        val photo = add()
        repeat(50) { database.attachmentDao().insert(photo.copy(id = "$it").toEntity("alex")) }
        assertThat(photos.observePhotos("t").first()).hasSize(AttachmentRepository.MAX_PER_RECORD)
    }

    @Test
    fun `a picture that can not be read adds nothing`() = runBlocking {
        assertThat(photos.add("t", TestPictures.source("Hello".toByteArray())).error()).isEqualTo(DomainError.PHOTO_UNREADABLE)
        assertThat(photos.observePhotos("t").first()).isEmpty()
        assertThat(files()).isEmpty()
    }

    @Test
    fun `on a full phone there is a clear message and nothing half done`() = runBlocking {
        val fullStorage = photoStoreIn(folder) { file ->
            object : FileOutputStream(file) {
                override fun write(content: ByteArray) = throw IOException("write failed: ENOSPC (No space left on device)")
            }
        }
        assertThat(repository(fullStorage).add("t", picture).error()).isEqualTo(DomainError.STORAGE_FULL)

        val fullDatabase = object : TransactionRunner {
            override suspend fun <R> runInTransaction(block: suspend () -> R): R = throw SQLiteFullException("database or disk is full")
        }
        assertThat(repository(PhotoStore(context), fullDatabase).add("t", picture).error()).isEqualTo(DomainError.STORAGE_FULL)

        assertThat(files()).isEmpty()
        assertThat(database.attachmentDao().getAllFileNames()).isEmpty()
        assertThat(transactions.getTransactionById("t")).isNotNull()
        Unit
    }

    @Test
    fun `a damaged or missing file is reported as that`() = runBlocking {
        val (damaged, missing) = add() to add()
        File(folder, damaged.fileName).appendBytes(byteArrayOf(1))
        File(folder, missing.fileName).delete()

        assertThat(photos.read(damaged).error()).isEqualTo(DomainError.PHOTO_DAMAGED)
        assertThat(photos.read(missing).error()).isEqualTo(DomainError.PHOTO_DAMAGED)
        assertThat(photos.countMissing()).isEqualTo(2)
        add()
        assertThat(photos.countMissing()).isEqualTo(2)
    }

    // ---- Deleting

    @Test
    fun `a deleted photo can be brought back until the form is closed`() = runBlocking {
        val (first, second) = add() to add()

        photos.delete(first).getOrThrow()
        photos.clearAway(now)
        assertThat(photos.observePhotos("t").first()).containsExactly(second)

        photos.undoDelete(first).getOrThrow()
        assertThat(photos.observePhotos("t").first()).containsExactly(first, second)
        assertThat(photos.read(first).isSuccess).isTrue()

        photos.delete(first).getOrThrow()
        photos.finishDeleting(listOf(first))
        assertThat(files()).containsExactly(second.fileName)
        Unit
    }

    @Test
    fun `a deleted photo is gone, even if the app is stopped before the form is closed`() = runBlocking {
        val photo = add()
        photos.delete(photo).getOrThrow()

        val restarted = afterRestart()
        restarted.clearAway(now)

        assertThat(restarted.observePhotos("t").first()).isEmpty()
        assertThat(files()).isEmpty()
    }

    @Test
    fun `undoing does not make room for a sixth photo`() = runBlocking {
        val photo = add()
        photos.delete(photo).getOrThrow()
        repeat(5) { add() }
        assertThat(photos.undoDelete(photo).error()).isEqualTo(DomainError.TOO_MANY_PHOTOS)
        assertThat(photos.observePhotos("t").first()).hasSize(5)
    }

    // ---- Following the record

    @Test
    fun `photos of a new entry stay when it is saved, and go when it is not`() = runBlocking {
        val (saved, left) = add("saved") to add("left")
        photos.clearAway(now)
        assertThat(files()).containsExactly(saved.fileName, left.fileName)

        transactions.insertTransaction(entry("saved"))
        photos.discardUnsaved("saved")
        photos.discardUnsaved("left")

        assertThat(photos.observePhotos("saved").first()).containsExactly(saved)
        assertThat(files()).containsExactly(saved.fileName)
        Unit
    }

    @Test
    fun `a form that Android closed can come back with its photos for a week`() = runBlocking {
        val photo = add("waiting")
        val restarted = afterRestart()

        restarted.clearAway(now + 6 * DAY)
        assertThat(restarted.read(photo).isSuccess).isTrue()

        restarted.clearAway(now + 8 * DAY)
        assertThat(files()).isEmpty()
        assertThat(database.attachmentDao().getAllFileNames()).isEmpty()
    }

    @Test
    fun `the photos of a deleted entry stay as long as it can be brought back`() = runBlocking {
        add()
        transactions.updateTransaction(entry("t").copy(isDeleted = true, updatedAt = now))
        val maintenance = RoomDataMaintenance(database)

        maintenance.tidyUp(now + 29 * DAY)
        photos.clearAway(now + 29 * DAY)
        assertThat(files()).hasSize(1)

        maintenance.tidyUp(now + 31 * DAY)
        photos.clearAway(now + 31 * DAY)
        assertThat(files()).isEmpty()
    }

    @Test
    fun `the photos of several entries that are deleted for good go at once, and no others`() = runBlocking {
        listOf("u", "stays").forEach { transactions.insertTransaction(entry(it)) }
        add("t")
        add("u")
        val kept = add("stays")
        listOf("t", "u").forEach { transactions.updateTransaction(entry(it).copy(isDeleted = true)) }

        // They can still be brought back
        photos.discardUnsaved(listOf("t", "u"))
        assertThat(files()).hasSize(3)

        transactions.removeDeleted(listOf("t", "u", "stays"))
        photos.discardUnsaved(listOf("t", "u", "stays"))
        assertThat(files()).containsExactly(kept.fileName)
        Unit
    }

    @Test
    fun `the photos of a debt go with it`() = runBlocking {
        debts.insertDebt(PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal("5"), "USD", date = 1L))
        val (ofDebt, ofEntry) = add("d") to add("t")
        photos.discardUnsaved("d")
        assertThat(files()).containsExactly(ofDebt.fileName, ofEntry.fileName)

        debts.deleteDebt("d")
        photos.discardUnsaved("d")

        assertThat(files()).containsExactly(ofEntry.fileName)
        Unit
    }

    // ---- Backups, restores and starting anew

    @Test
    fun `a backup has the photos of what is in it, and no others`() = runBlocking {
        val photo = add()
        add("a form that is open")
        transactions.insertTransaction(entry("deleted").copy(isDeleted = true))
        add("deleted")

        assertThat(backups.createBackup().getOrThrow().attachments).containsExactly(photo)
        Unit
    }

    @Test
    fun `what a restore replaced keeps its photos until it can not be brought back any more`() = runBlocking {
        val before = backups.createBackup().getOrThrow()
        val photo = add()

        backups.restoreBackup(before).getOrThrow()
        afterRestart().clearAway(now)
        assertThat(backups.createBackup().getOrThrow().attachments).isEmpty()
        assertThat(files()).containsExactly(photo.fileName)

        backups.undoRestore().getOrThrow()
        assertThat(photos.read(photos.observePhotos("t").first().single()).isSuccess).isTrue()

        backups.restoreBackup(before).getOrThrow()
        backups.deleteExpiredReplacedData(now + 8 * DAY)
        afterRestart().clearAway(now)
        assertThat(files()).isEmpty()
    }

    @Test
    fun `a restored photo can share its file with the one that was replaced`() = runBlocking {
        val photo = add()
        backups.restoreBackup(backups.createBackup().getOrThrow()).getOrThrow()

        val restored = backups.createBackup().getOrThrow().attachments.single()
        assertThat(restored.id).isNotEqualTo(photo.id)
        assertThat(restored.fileName).isEqualTo(photo.fileName)

        // Deleting the restored one leaves the file for the replaced one
        photos.delete(restored).getOrThrow()
        photos.finishDeleting(listOf(restored))
        assertThat(files()).containsExactly(photo.fileName)
        backups.undoRestore().getOrThrow()
        assertThat(photos.read(photo).isSuccess).isTrue()
    }

    @Test
    fun `nothing is cleared away while a database that was set aside may come back`() = runBlocking {
        databaseSetAside.parentFile?.mkdirs()
        databaseSetAside.writeText("encrypted")
        val photo = add()
        photos.delete(photo).getOrThrow()
        photos.finishDeleting(listOf(photo))
        afterRestart().clearAway(now)
        assertThat(files()).containsExactly(photo.fileName)

        databaseSetAside.delete()
        afterRestart().clearAway(now)
        assertThat(files()).isEmpty()
    }

    @Test
    fun `deleting all data deletes the photos, wherever they are`() = runBlocking {
        add()
        add("a form that is open")
        coEvery { owner.id() } returns "somebody with nothing but a photo"
        add("another form")
        databaseSetAside.parentFile?.mkdirs()
        databaseSetAside.writeText("encrypted")
        inbox.prepareShot()
        val backupLock = FakeBackupLockControl().apply { turnOn("a password".toCharArray()) }
        val cleaner = DeviceDataCleanerImpl(
            context, crashNotes = mockk(relaxed = true), userPreferences = mockk(relaxed = true), owner = mockk(relaxed = true),
            autoBackupScheduler = mockk(relaxed = true), csvExporter = mockk(relaxed = true), reminderNotifier = mockk(relaxed = true),
            reminderPlanner = mockk(relaxed = true), reminderSettings = mockk(relaxed = true), pictureInbox = inbox,
            attachmentRepository = photos, backupLock = backupLock,
            maintenance = mockk(relaxed = true), photoReturn = mockk(relaxed = true), backupFolder = mockk(relaxed = true)
        )

        userData.deleteEverything()
        cleaner.forgetEverything()

        assertThat(files()).isEmpty()
        assertThat(backupLock.password).isNull()
        assertThat(File(context.cacheDir, "camera").list().orEmpty().toList()).isEmpty()
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
