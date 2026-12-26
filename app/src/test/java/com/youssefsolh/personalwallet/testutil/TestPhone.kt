package com.youssefsolh.personalwallet.testutil

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupRun
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.BackupKeeper
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.backup.BackupRestorer
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.DriveBackupTarget
import com.youssefsolh.personalwallet.data.backup.FolderBackupTarget
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.backup.folder.Patience
import com.youssefsolh.personalwallet.data.local.CheckRecordStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.DeletionNoteFile
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.data.reminders.ReminderSettingsStore
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveStorage
import com.youssefsolh.personalwallet.data.repository.BackupRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CurrencyRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.UserDataRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.WalletRepositoryImpl
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import java.io.File
import java.math.BigDecimal

/**
 * A phone with the app on it, and everything about backups put together as in the app: a real database, photo files,
 * settings, a folder outside the app and a Google Drive. Its files are in [space]. What it asks WorkManager for is not
 * done; call [backUp], [backUpToDrive] and [PhotoReturn.run] instead.
 */
class TestPhone(private val name: String, private val space: File, startsAt: Long) {

    var now = startsAt

    private val context: Context = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
        override fun getApplicationContext() = this
        override fun getNoBackupFilesDir() = File(space, "no backup").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            super.getSharedPreferences("${this@TestPhone.name} $name", mode)
    }

    val database = Room.inMemoryDatabaseBuilder(context, WalletDatabase::class.java).allowMainThreadQueries().build()
    private val owner: DataOwner = mockk {
        coEvery { id() } returns "owner of $name"
        coEvery { installationId() } returns "guest_$name"
    }
    private val runner = RoomTransactionRunner(database, owner)
    private val settings = MemorySettings()
    val preferences = UserPreferences(context, settings)
    val reminders = ReminderSettingsStore(settings, FakeKeyVault())
    val records = BackupRecords(settings)
    val checkRecord = CheckRecordStore(settings)
    val photoStore = photoStoreIn(File(space, "photos"))
    private val photoFiles = PhotoFilesImpl(photoStore)
    val lock = backupLockIn(File(space, "lock"))

    private val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), database.ownerDao()
    )
    val drive = FakeDrive()
    private val driveConnection = DriveConnection(FakeDrive.OpenDoor, drive, owner, preferences)
    private val driveStorage = DriveStorage(drive, driveConnection, owner)
    private val realRepository = BackupRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(),
        userData, drive, driveConnection, owner, runner, preferences, reminders
    )
    val repository = object : BackupRepository by realRepository {
        // By the clock of this phone
        override suspend fun createBackup() = realRepository.createBackup().map { it.copy(timestamp = now) }
    }

    private val traffic = BackupTraffic()
    val folder = BackupFolder(context.contentResolver, settings, records, owner, Patience())
    val keeper = BackupKeeper(records, preferences, checkRecord, lock, photoFiles).also { it.now = { now } }
    val watch = BackupWatch(records, preferences, owner, userData, checkRecord).also { it.now = { now } }
    val photoReturn = PhotoReturn(context, settings, database.attachmentDao(), owner, photoFiles, driveStorage, folder, preferences, traffic)
    val restorer = BackupRestorer(BackupFiles(context, photoFiles, lock), repository, records, photoReturn, mockk(relaxUnitFun = true)).also { it.now = { now } }
    private val run = AutoBackupRun(owner, userData, repository, preferences, records, keeper, traffic)

    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)

    /** The user goes through the first screen, and a wallet is there. */
    suspend fun begin() {
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        wallets.insertWallet(Wallet(id = "w $name", name = "Pocket", balance = BigDecimal("10.00"), currency = "USD", createdAt = now, updatedAt = now))
    }

    /** One expense, with these pictures of its receipt. */
    suspend fun enter(what: String, vararg pictures: ByteArray): List<Attachment> {
        val id = "$what on $name"
        transactions.insertTransaction(
            Transaction(
                id = id, amount = BigDecimal("1.00"), type = TransactionType.EXPENSE, description = what, categoryId = "food",
                fromWalletId = "w $name", toWalletId = null, timestamp = now, createdAt = now, updatedAt = now
            )
        )
        return pictures.map { picture ->
            photoStore.put(picture, recordId = id).also { database.attachmentDao().insert(it.toEntity(owner.id())) }
        }
    }

    suspend fun entries(): List<String> = transactions.getAllTransactions().first().map { it.description }.sorted()

    /** The pictures that this phone can show. */
    suspend fun pictures(): List<List<Byte>> =
        database.attachmentDao().getAll(owner.id()).first().mapNotNull { photoStore.readPicture(it.toDomain())?.toList() }

    /** The user chooses the folder at [uri] for daily backups. */
    suspend fun chooseFolder(uri: Uri) {
        folder.choose(uri)
        preferences.setAutoBackup(FolderStorage.RECORD_ID, AutoBackupSettings(AutoBackupInterval.DAILY, since = now))
    }

    /** What the phone does every night. */
    suspend fun backUp(isLastTry: Boolean = true): AutoBackupRun.Outcome = run(FolderBackupTarget(folder), now, isLastTry)

    /** The user connects a Google Drive for daily backups. */
    suspend fun connectDrive() {
        assertThat(driveConnection.connect()).isNull()
        preferences.setAutoBackup(owner.id(), AutoBackupSettings(AutoBackupInterval.DAILY, since = now))
    }

    suspend fun backUpToDrive(isLastTry: Boolean = true): AutoBackupRun.Outcome =
        run(DriveBackupTarget(owner, driveStorage), now, isLastTry)

    /** "Delete all my data" in the settings. */
    suspend fun deleteEverything(alsoInDrive: Boolean): Result<Boolean> {
        val cleaner = object : DeviceDataCleaner {
            override suspend fun forgetEverything(areRecordsGone: Boolean) {
                photoReturn.cancel()
                folder.forget()
                preferences.forgetEverything()
            }
        }
        return DeleteAllUserDataUseCase(userData, repository, driveConnection, cleaner, runner, traffic, DeletionNoteFile(context))(alsoInDrive)
    }

    suspend fun folderProblem() = preferences.autoBackup(FolderStorage.RECORD_ID).first().problem
}
