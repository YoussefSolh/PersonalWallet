package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.OwnerChange
import com.youssefsolh.personalwallet.data.local.dao.OwnerDao
import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.data.local.entity.CategoryEntity
import com.youssefsolh.personalwallet.data.local.entity.CurrencyEntity
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.WalletEntity
import com.youssefsolh.personalwallet.data.local.entity.WalletWithCurrencySymbol
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveFiles
import com.youssefsolh.personalwallet.data.remote.drive.GoogleAuthorization
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.BackupNames
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/**
 * Unit tests for BackupRepositoryImpl: backup creation, copies in a connected Google Drive,
 * and a transactional restore that leaves the data of others alone.
 */
class BackupRepositoryImplTest {

    private lateinit var repository: BackupRepositoryImpl
    private val walletDao: WalletDao = mockk(relaxed = true)
    private val transactionDao: TransactionDao = mockk(relaxed = true)
    private val categoryDao: CategoryDao = mockk(relaxed = true)
    private val budgetDao: BudgetDao = mockk(relaxed = true)
    private val recurringTransactionDao: RecurringTransactionDao = mockk(relaxed = true)
    private val personDebtDao: PersonDebtDao = mockk(relaxed = true)
    private val attachmentDao: AttachmentDao = mockk(relaxed = true)
    private val ownerDao: OwnerDao = mockk(relaxed = true)
    private val driveFiles: DriveFiles = mockk()
    private val currencyDao: CurrencyDao = mockk(relaxed = true)
    private val lastBackupTime = MutableStateFlow<Long?>(null)
    private var autoBackupReleased = false
    private val restoreTimes = mutableMapOf<String, MutableStateFlow<Long?>>()
    private val restoreTime get() = backupTimeStore.restoreTime(USER_ID)
    private val backupTimeStore = object : BackupTimeStore {
        override fun lastBackupTime(userId: String) = lastBackupTime
        override suspend fun setLastBackupTime(userId: String, time: Long?) { lastBackupTime.value = time }
        override fun restoreTime(userId: String) = restoreTimes.getOrPut(userId) { MutableStateFlow(null) }
        override suspend fun setRestoreTime(userId: String, time: Long?) { restoreTime(userId).value = time }
        override suspend fun releaseAutoBackup() { autoBackupReleased = true }
    }
    private val google: GoogleAuthorization = mockk()
    private val driveAccount = MutableStateFlow<String?>(EMAIL)
    private val userPreferences: UserPreferences = mockk()
    private val owner: DataOwner = mockk()

    /** Records whether DAO writes happened inside the transaction runner. */
    private var inTransaction = false
    private var transactionCount = 0
    private val transactionRunner = object : TransactionRunner {
        override suspend fun <R> runInTransaction(block: suspend () -> R): R {
            transactionCount++
            inTransaction = true
            try {
                return block()
            } finally {
                inTransaction = false
            }
        }
    }

    private val walletRow = WalletWithCurrencySymbol(
        id = "wallet1",
        userId = USER_ID,
        name = "Test Wallet",
        balance = "1000.00",
        currency = "USD",
        currencySymbol = "$",
        currencyDecimals = 2,
        createdAt = 1L,
        updatedAt = 1L,
        isDeleted = false,
        openingBalance = "1000.00",
        kind = "NORMAL",
        goalAmount = null,
        goalDate = null,
        isInTotal = true
    )

    private val transactionEntity = TransactionEntity(
        id = "tx1",
        userId = USER_ID,
        amount = "50.00",
        type = "EXPENSE",
        description = "Lunch",
        categoryId = "custom1",
        fromWalletId = "wallet1",
        toWalletId = null
    )

    private val customCategoryEntity = CategoryEntity(
        id = "custom1",
        userId = USER_ID,
        name = "Coffee",
        icon = "coffee",
        color = "#6F4E37",
        type = "EXPENSE",
        isCustom = true
    )

    private val wallet = Wallet(id = "wallet1", name = "Test Wallet", balance = BigDecimal("1000.00"))
    private val transaction = Transaction(
        id = "tx1",
        amount = BigDecimal("50.00"),
        type = TransactionType.EXPENSE,
        description = "Lunch",
        categoryId = "custom1",
        fromWalletId = "wallet1",
        toWalletId = null
    )
    private val customCategory = Category(
        id = "custom1", name = "Coffee", icon = "coffee", color = "#6F4E37",
        type = TransactionType.EXPENSE, isCustom = true
    )
    private val defaultCategory = Category(
        id = "food", name = "Food", icon = "food", color = "#FF0000",
        type = TransactionType.EXPENSE, isDefault = true
    )
    private val backupData = BackupData(
        wallets = listOf(wallet),
        transactions = listOf(transaction),
        categories = listOf(defaultCategory, customCategory)
    )

    @Before
    fun setup() {
        coEvery { owner.id() } returns USER_ID
        coEvery { owner.installationId() } returns DEVICE
        every { userPreferences.driveAccount } returns driveAccount
        coEvery { google.authorize(EMAIL) } returns GoogleAuthorization.Answer.Granted(TOKEN)
        every { currencyDao.getAllCurrencies() } returns flowOf(emptyList())
        coEvery { currencyDao.getCurrencyByCode(any()) } returns Currency("USD", "US Dollar", "$", isDefault = true).toEntity()
        every { budgetDao.getBudgets(any()) } returns flowOf(emptyList())
        every { recurringTransactionDao.getAll(any()) } returns flowOf(emptyList())
        every { personDebtDao.getDebts(any()) } returns flowOf(emptyList())
        every { personDebtDao.getPayments(any()) } returns flowOf(emptyList())
        every { attachmentDao.getAll(any()) } returns flowOf(emptyList())
        coEvery { walletDao.countWallets(any()) } returns 0
        repository = BackupRepositoryImpl(
            walletDao,
            transactionDao,
            categoryDao,
            currencyDao,
            budgetDao,
            recurringTransactionDao,
            personDebtDao,
            attachmentDao,
            UserDataRepositoryImpl(
                walletDao, transactionDao, categoryDao, currencyDao, budgetDao, recurringTransactionDao, personDebtDao, attachmentDao, ownerDao
            ),
            driveFiles,
            DriveConnection(google, driveFiles, owner, userPreferences),
            owner,
            transactionRunner,
            backupTimeStore
        )
    }

    // ========== createBackup ==========

    @Test
    fun `createBackup collects the owner's data`() = runTest {
        coEvery { walletDao.getAllWalletsSync(USER_ID) } returns listOf(walletRow)
        every { transactionDao.getAllTransactions(USER_ID) } returns flowOf(listOf(transactionEntity))
        every { categoryDao.getAllCategoriesIncludingDeleted(USER_ID) } returns flowOf(listOf(customCategoryEntity))

        val result = repository.createBackup()

        assertThat(result.isSuccess).isTrue()
        val data = result.getOrThrow()
        assertThat(data.wallets.map { it.id }).containsExactly("wallet1")
        assertThat(data.transactions.map { it.id }).containsExactly("tx1")
        assertThat(data.categories.map { it.id }).containsExactly("custom1")
    }

    @Test
    fun `createBackup returns failure when the dao throws`() = runTest {
        coEvery { walletDao.getAllWalletsSync(USER_ID) } throws IllegalStateException("Database error")

        val result = repository.createBackup()

        assertThat(result.isFailure).isTrue()
    }

    // ========== Drive access ==========

    @Test
    fun `upload puts the backup into the connected Drive and records the time`() = runTest {
        val name = slot<String>()
        val content = slot<ByteArray>()
        coEvery { driveFiles.upload(TOKEN, capture(name), capture(content)) } returns "file123"
        coEvery { driveFiles.list(TOKEN) } returns emptyList()

        val result = repository.uploadBackupToDrive(backupData)

        assertThat(result.getOrNull()).isEqualTo("file123")
        assertThat(name.captured).startsWith("wallet_backup_")
        assertThat(BackupNames.mayBeFrom(name.captured, DEVICE)).isTrue()
        assertThat(BackupNames.mayBeFrom(name.captured, "guest_2")).isFalse()
        assertThat(BackupFormat.decode(content.captured.toString(Charsets.UTF_8)).transactions).isEqualTo(backupData.transactions)
        assertThat(repository.getLastBackupTimestamp()).isNotNull()
        assertThat(autoBackupReleased).isTrue()
    }

    @Test
    fun `upload keeps only the newest backups`() = runTest {
        coEvery { driveFiles.upload(TOKEN, any(), any()) } returns "new"
        val listing = (1..7).map { DriveBackupInfo(id = "b$it", name = "wallet_backup_$it", timestamp = it.toLong(), size = 1) }
        coEvery { driveFiles.list(TOKEN) } returns listing
        coEvery { driveFiles.delete(TOKEN, any()) } returns Unit

        repository.uploadBackupToDrive(backupData).getOrThrow()

        coVerify(exactly = 1) { driveFiles.delete(TOKEN, "b1") }
        coVerify(exactly = 1) { driveFiles.delete(TOKEN, "b2") }
        coVerify(exactly = 2) { driveFiles.delete(TOKEN, any()) }
    }

    @Test
    fun `a new backup counts although the old ones could not be cleared away`() = runTest {
        coEvery { driveFiles.upload(TOKEN, any(), any()) } returns "new"
        coEvery { driveFiles.list(TOKEN) } throws DomainException(DomainError.NO_INTERNET)

        assertThat(repository.uploadBackupToDrive(backupData).getOrNull()).isEqualTo("new")
        assertThat(repository.getLastBackupTimestamp()).isNotNull()
    }

    @Test
    fun `createBackup includes currencies`() = runTest {
        coEvery { walletDao.getAllWalletsSync(USER_ID) } returns emptyList()
        every { transactionDao.getAllTransactions(USER_ID) } returns flowOf(emptyList())
        every { categoryDao.getAllCategoriesIncludingDeleted(USER_ID) } returns flowOf(emptyList())
        every { currencyDao.getAllCurrencies() } returns flowOf(
            listOf(CurrencyEntity(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = "0.9"))
        )

        val data = repository.createBackup().getOrThrow()

        assertThat(data.currencies.map { it.code }).containsExactly("EUR")
        assertThat(data.version).isEqualTo(BackupData.CURRENT_VERSION)
    }

    @Test
    fun `restore adds missing currencies re-based on the local default and keeps local rates`() = runTest {
        coEvery { currencyDao.getDefaultCurrencySync() } returns
            CurrencyEntity(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = "1", isDefault = true)
        coEvery { currencyDao.getCurrencyByCode("EUR") } returns
            CurrencyEntity(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = "1", isDefault = true)
        coEvery { currencyDao.getCurrencyByCode("GBP") } returns null
        val inserted = mutableListOf<CurrencyEntity>()
        coEvery { currencyDao.insertCurrency(capture(inserted)) } returns Unit

        // Backup made on a USD-default device: 1 USD = 0.5 EUR = 0.4 GBP
        val backup = BackupData(
            wallets = emptyList(), transactions = emptyList(), categories = emptyList(),
            currencies = listOf(
                Currency(code = "USD", name = "US Dollar", symbol = "$", exchangeRateToDefault = BigDecimal.ONE, isDefault = true),
                Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.5")),
                Currency(code = "GBP", name = "Pound", symbol = "£", exchangeRateToDefault = BigDecimal("0.4"))
            )
        )
        coEvery { currencyDao.getCurrencyByCode("USD") } returns null

        repository.restoreBackup(backup).getOrThrow()

        val byCode = inserted.associateBy { it.code }
        assertThat(byCode.keys).containsExactly("USD", "GBP")
        // 1 EUR = 2 USD and 1 EUR = 0.8 GBP
        assertThat(BigDecimal(byCode.getValue("USD").exchangeRateToDefault)).isEquivalentAccordingToCompareTo(BigDecimal("2"))
        assertThat(BigDecimal(byCode.getValue("GBP").exchangeRateToDefault)).isEquivalentAccordingToCompareTo(BigDecimal("0.8"))
        assertThat(byCode.getValue("USD").isDefault).isFalse()
    }

    @Test
    fun `restore refuses a backup from a newer format`() = runTest {
        val result = repository.restoreBackup(BackupData(emptyList(), emptyList(), emptyList(), version = "99"))

        assertThat(result.isFailure).isTrue()
        coVerify(exactly = 0) { walletDao.deleteAllWalletsForUser(any()) }
    }

    @Test
    fun `without a connected Drive nothing is sent, and the reason is told`() = runTest {
        driveAccount.value = null

        val results = listOf(
            repository.uploadBackupToDrive(backupData),
            repository.downloadBackupFromDrive("file123"),
            repository.listDriveBackups(),
            repository.deleteAllDriveBackups()
        )

        results.forEach { result ->
            assertThat((result.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.DRIVE_NOT_CONNECTED)
        }
        assertThat(repository.getLastBackupTimestamp()).isNull()
        coVerify(exactly = 0) { google.authorize(any()) }
    }

    @Test
    fun `a backup comes back from Drive as it was`() = runTest {
        coEvery { driveFiles.download(TOKEN, "file123") } returns BackupFormat.encode(backupData).toByteArray()

        assertThat(repository.downloadBackupFromDrive("file123").getOrThrow()).isEqualTo(backupData)
    }

    @Test
    fun `the list from Drive also tells when this phone made its last backup`() = runTest {
        val mine = DriveBackupInfo(id = "m", name = BackupNames.create(5L, DEVICE), timestamp = 5L, size = 10L)
        val theirs = DriveBackupInfo(id = "t", name = BackupNames.create(9L, "guest_2"), timestamp = 9L, size = 10L)
        coEvery { driveFiles.list(TOKEN) } returns listOf(theirs, mine)

        assertThat(repository.listDriveBackups().getOrThrow()).containsExactly(theirs, mine)
        assertThat(lastBackupTime.value).isEqualTo(5L)

        coEvery { driveFiles.list(TOKEN) } returns listOf(theirs)
        repository.listDriveBackups().getOrThrow()
        assertThat(lastBackupTime.value).isNull()
    }

    @Test
    fun `deleting all backups includes those of other phones`() = runTest {
        lastBackupTime.value = 5L
        coEvery { driveFiles.list(TOKEN) } returns listOf(
            DriveBackupInfo("m", BackupNames.create(5L, DEVICE), timestamp = 5L, size = 1),
            DriveBackupInfo("t", BackupNames.create(9L, "guest_2"), timestamp = 9L, size = 1)
        )
        coEvery { driveFiles.delete(TOKEN, any()) } returns Unit

        repository.deleteAllDriveBackups().getOrThrow()

        coVerify(exactly = 1) { driveFiles.delete(TOKEN, "m") }
        coVerify(exactly = 1) { driveFiles.delete(TOKEN, "t") }
        assertThat(lastBackupTime.value).isNull()
    }

    // ========== restoreBackup ==========

    @Test
    fun `a restore sets the replaced data aside and brings the backup in under new ids`() = runTest {
        coEvery { walletDao.countWallets(USER_ID) } returns 1
        val wallets = mutableListOf<WalletEntity>()
        coEvery { walletDao.insertWallet(capture(wallets)) } returns Unit

        repository.restoreBackup(backupData).getOrThrow()

        coVerify(exactly = 1) { walletDao.reassignUser(listOf(USER_ID), REPLACED_ID) }
        coVerify(exactly = 1) { transactionDao.reassignUser(listOf(USER_ID), REPLACED_ID) }
        coVerify(exactly = 0) { walletDao.deleteAllWalletsForUser(USER_ID) }
        assertThat(wallets.single().id).isNotEqualTo("wallet1")
        assertThat(repository.observeUndoableRestore().first()).isNotNull()
    }

    @Test
    fun `undoing a restore puts the replaced data back`() = runTest {
        restoreTime.value = 5L
        coEvery { walletDao.countWallets(REPLACED_ID) } returns 1

        repository.undoRestore().getOrThrow()

        coVerifyOrder {
            walletDao.deleteAllWalletsForUser(USER_ID)
            walletDao.reassignUser(listOf(REPLACED_ID), USER_ID)
        }
        assertThat(restoreTime.value).isNull()
    }

    @Test
    fun `with nothing kept, undoing a restore changes nothing`() = runTest {
        val error = repository.undoRestore().exceptionOrNull() as DomainException

        assertThat(error.error).isEqualTo(DomainError.NOTHING_TO_UNDO)
        coVerify(exactly = 0) { walletDao.deleteAllWalletsForUser(any()) }
    }

    @Test
    fun `replaced data is deleted after a week, not before`() = runTest {
        val day = 24L * 60 * 60 * 1000
        coEvery { ownerDao.lastChanges() } returns listOf(OwnerChange(USER_ID, 9L), OwnerChange(REPLACED_ID, 1L))
        restoreTime.value = 1_000L

        repository.deleteExpiredReplacedData(now = 1_000L + 7 * day - 1)
        coVerify(exactly = 0) { walletDao.deleteAllWalletsForUser(any()) }

        repository.deleteExpiredReplacedData(now = 1_000L + 7 * day)
        coVerify(exactly = 1) { walletDao.deleteAllWalletsForUser(REPLACED_ID) }
        coVerify(exactly = 0) { walletDao.deleteAllWalletsForUser(USER_ID) }
        assertThat(restoreTime.value).isNull()
    }

    @Test
    fun `restore clears only the owner's data inside one transaction`() = runTest {
        val deletesInTransaction = mutableListOf<Boolean>()
        coEvery { walletDao.deleteAllWalletsForUser(USER_ID) } answers { deletesInTransaction += inTransaction }
        coEvery { transactionDao.deleteAllTransactionsForUser(USER_ID) } answers { deletesInTransaction += inTransaction }
        coEvery { categoryDao.deleteAllCategoriesForUser(USER_ID) } answers { deletesInTransaction += inTransaction }

        val result = repository.restoreBackup(backupData)

        assertThat(result.isSuccess).isTrue()
        assertThat(transactionCount).isEqualTo(1)
        assertThat(deletesInTransaction).containsExactly(true, true, true)
    }

    @Test
    fun `restore inserts rows under the owner and skips built-in categories`() = runTest {
        val walletSlot = slot<WalletEntity>()
        val transactionSlot = slot<TransactionEntity>()
        val categories = mutableListOf<CategoryEntity>()
        coEvery { walletDao.insertWallet(capture(walletSlot)) } returns Unit
        coEvery { transactionDao.insertTransaction(capture(transactionSlot)) } returns Unit
        coEvery { categoryDao.insertCategory(capture(categories)) } returns Unit

        repository.restoreBackup(backupData).getOrThrow()

        assertThat(walletSlot.captured.userId).isEqualTo(USER_ID)
        assertThat(transactionSlot.captured.userId).isEqualTo(USER_ID)
        assertThat(categories.map { it.name }).containsExactly("Coffee")
        assertThat(categories.single().userId).isEqualTo(USER_ID)
        // Both under new ids, and still tied together
        assertThat(transactionSlot.captured.categoryId).isEqualTo(categories.single().id)
        assertThat(transactionSlot.captured.fromWalletId).isEqualTo(walletSlot.captured.id)
    }

    @Test
    fun `restore failure is reported and happens inside the transaction`() = runTest {
        coEvery { walletDao.insertWallet(any()) } throws IllegalStateException("Insert failed")

        val result = repository.restoreBackup(backupData)

        assertThat(result.isFailure).isTrue()
        assertThat(transactionCount).isEqualTo(1)
        // Nothing was replaced, so there is nothing to offer to bring back
        assertThat(restoreTime.value).isNull()
    }

    @Test
    fun `restore always uses new ids, also when there is nothing to replace`() = runTest {
        // Another account on the device may have the old ones. And a file can hold any id, such as
        // the name of something else in the same list on a screen
        val wallets = mutableListOf<WalletEntity>()
        val transactions = mutableListOf<TransactionEntity>()
        coEvery { walletDao.insertWallet(capture(wallets)) } returns Unit
        coEvery { transactionDao.insertTransaction(capture(transactions)) } returns Unit
        val prepared = backupData.copy(
            wallets = listOf(wallet.copy(id = "header")),
            transactions = listOf(transaction.copy(fromWalletId = "header"))
        )

        repository.restoreBackup(prepared).getOrThrow()

        assertThat(transactionCount).isEqualTo(1)
        assertThat(wallets.single().id).isNotEqualTo("header")
        assertThat(transactions.single().id).isNotEqualTo("tx1")
        assertThat(transactions.single().fromWalletId).isEqualTo(wallets.single().id)
    }

    @Test
    fun `running out of memory is a failure that can be shown, and changes nothing`() = runTest {
        fun error(result: Result<*>) = (result.exceptionOrNull() as DomainException).error

        coEvery { driveFiles.download(TOKEN, "file") } throws OutOfMemoryError()
        assertThat(error(repository.downloadBackupFromDrive("file"))).isEqualTo(DomainError.BACKUP_TOO_LARGE)

        coEvery { driveFiles.upload(TOKEN, any(), any()) } throws OutOfMemoryError()
        assertThat(error(repository.uploadBackupToDrive(backupData))).isEqualTo(DomainError.BACKUP_TOO_LARGE)
        assertThat(lastBackupTime.value).isNull()

        restoreTime.value = 5L
        coEvery { walletDao.insertWallet(any()) } throws OutOfMemoryError()
        assertThat(error(repository.restoreBackup(backupData))).isEqualTo(DomainError.BACKUP_TOO_LARGE)
        assertThat(restoreTime.value).isEqualTo(5L)

        coEvery { walletDao.getAllWalletsSync(USER_ID) } throws OutOfMemoryError()
        assertThat(error(repository.createBackup())).isEqualTo(DomainError.BACKUP_TOO_LARGE)
    }

    @Test
    fun `numbers that only get too large when they are converted are refused as well`() = runTest {
        val tiny = Currency(code = "AAA", name = "", symbol = "", exchangeRateToDefault = BigDecimal("1E-30"))
        val huge = Currency(code = "BBB", name = "", symbol = "", exchangeRateToDefault = BigDecimal("1E+15"))
        val backup = BackupData(
            wallets = listOf(wallet.copy(id = "a", currency = "AAA"), wallet.copy(id = "b", currency = "BBB")),
            transactions = listOf(transaction.copy(type = TransactionType.TRANSFER, fromWalletId = "a", toWalletId = "b")),
            categories = emptyList(),
            currencies = listOf(tiny, huge)
        )
        coEvery { currencyDao.getDefaultCurrencySync() } returns null
        coEvery { currencyDao.getCurrencyByCode(any()) } returns null

        assertThat(repository.restoreBackup(backup).isFailure).isTrue()
        coVerify(exactly = 0) { walletDao.insertWallet(any()) }

        // The device knows one of the two at another rate, so the other one is counted from there
        val known = CurrencyEntity(code = "AAA", name = "", symbol = "", exchangeRateToDefault = "1", isDefault = true)
        coEvery { currencyDao.getDefaultCurrencySync() } returns known
        coEvery { currencyDao.getCurrencyByCode("AAA") } returns known
        assertThat(repository.restoreBackup(backup.copy(transactions = emptyList())).isFailure).isTrue()
        coVerify(exactly = 0) { walletDao.insertWallet(any()) }
    }

    @Test
    fun `restore re-bases through any shared currency when the backup lacks the local default`() = runTest {
        // This device: 1 GBP = 1.25 USD. The backup: 1 USD = 0.8 EUR
        val usd = CurrencyEntity(code = "USD", name = "US Dollar", symbol = "$", exchangeRateToDefault = "1.25")
        coEvery { currencyDao.getDefaultCurrencySync() } returns
            CurrencyEntity(code = "GBP", name = "Pound", symbol = "£", exchangeRateToDefault = "1", isDefault = true)
        coEvery { currencyDao.getCurrencyByCode("USD") } returns usd
        coEvery { currencyDao.getCurrencyByCode("EUR") } returns null
        val inserted = slot<CurrencyEntity>()
        coEvery { currencyDao.insertCurrency(capture(inserted)) } returns Unit

        repository.restoreBackup(
            BackupData(
                wallets = emptyList(), transactions = emptyList(), categories = emptyList(),
                currencies = listOf(
                    Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true),
                    Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.8"))
                )
            )
        ).getOrThrow()

        // 1 GBP = 1.25 USD = 1 EUR
        assertThat(BigDecimal(inserted.captured.exchangeRateToDefault)).isEquivalentAccordingToCompareTo(BigDecimal.ONE)
    }

    @Test
    fun `without a common currency a restored one has no rate rather than a wrong one`() = runTest {
        coEvery { currencyDao.getDefaultCurrencySync() } returns
            CurrencyEntity(code = "EGP", name = "Egyptian Pound", symbol = "E£", exchangeRateToDefault = "1", isDefault = true)
        coEvery { currencyDao.getCurrencyByCode(any()) } returns null
        val inserted = mutableListOf<CurrencyEntity>()
        coEvery { currencyDao.insertCurrency(capture(inserted)) } returns Unit

        repository.restoreBackup(
            BackupData(
                wallets = emptyList(), transactions = emptyList(), categories = emptyList(),
                currencies = listOf(
                    Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true),
                    Currency(
                        code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.8"), isManualRate = true
                    )
                )
            )
        ).getOrThrow()

        assertThat(inserted.map { it.code }).containsExactly("USD", "EUR")
        for (currency in inserted.map { it.toDomain() }) {
            assertThat(currency.hasRate).isFalse()
            assertThat(currency.isDefault).isFalse()
            // The next update from the internet may bring one
            assertThat(currency.isManualRate).isFalse()
        }
    }

    @Test
    fun `backups made before currencies had decimals get the usual ones`() = runTest {
        coEvery { currencyDao.getCurrencyByCode(any()) } returns null
        val inserted = mutableListOf<CurrencyEntity>()
        coEvery { currencyDao.insertCurrency(capture(inserted)) } returns Unit
        val yen = Currency(code = "JPY", name = "Yen", symbol = "¥", isDefault = true)
        val dinar = Currency(code = "KWD", name = "Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal("0.002"))
        val backup = BackupData(
            wallets = emptyList(), transactions = emptyList(), categories = emptyList(), currencies = listOf(yen, dinar)
        )

        repository.restoreBackup(backup.copy(version = "3")).getOrThrow()
        assertThat(inserted.associate { it.code to it.decimals }).containsExactly("JPY", 0, "KWD", 3)

        // From then on they are as the user has set them
        inserted.clear()
        repository.restoreBackup(backup.copy(version = "4", currencies = listOf(yen.copy(decimals = 2), dinar))).getOrThrow()
        assertThat(inserted.associate { it.code to it.decimals }).containsExactly("JPY", 2, "KWD", 2)
    }

    @Test
    fun `restore of empty backup only clears user data`() = runTest {
        repository.restoreBackup(BackupData(emptyList(), emptyList(), emptyList())).getOrThrow()

        coVerify { walletDao.deleteAllWalletsForUser(USER_ID) }
        coVerify(exactly = 0) { walletDao.insertWallet(any()) }
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
        coVerify(exactly = 0) { categoryDao.insertCategory(any()) }
    }

    @Test
    fun `replaced data whose time is not known is deleted too`() = runTest {
        coEvery { ownerDao.lastChanges() } returns listOf(OwnerChange("replaced_by_restore:someone-else", 1L))

        repository.deleteExpiredReplacedData(now = 5L)

        coVerify(exactly = 1) { walletDao.deleteAllWalletsForUser("replaced_by_restore:someone-else") }
    }

    @Test
    fun `backups of another phone are not cleared away`() = runTest {
        coEvery { driveFiles.upload(TOKEN, any(), any()) } returns "new"
        val mine = (11..16).map { DriveBackupInfo("m$it", BackupNames.create(it.toLong(), DEVICE), timestamp = it.toLong(), size = 1) }
        val theirs = (1..6).map { DriveBackupInfo("t$it", BackupNames.create(it.toLong(), "guest_2"), timestamp = it.toLong(), size = 1) }
        coEvery { driveFiles.list(TOKEN) } returns mine + theirs
        coEvery { driveFiles.delete(TOKEN, any()) } returns Unit

        repository.uploadBackupToDrive(backupData).getOrThrow()

        coVerify(exactly = 1) { driveFiles.delete(TOKEN, any()) }
        coVerify(exactly = 1) { driveFiles.delete(TOKEN, "m11") }
    }

    @Test
    fun `a backup is one look at the database`() = runTest {
        var inside = false
        coEvery { walletDao.getAllWalletsSync(USER_ID) } answers { inside = inTransaction; emptyList() }
        every { transactionDao.getAllTransactions(USER_ID) } returns flowOf(emptyList())
        every { categoryDao.getAllCategoriesIncludingDeleted(USER_ID) } returns flowOf(emptyList())

        repository.createBackup().getOrThrow()

        assertThat(inside).isTrue()
    }

    companion object {
        private const val USER_ID = "user1"
        const val REPLACED_ID = "replaced_by_restore:$USER_ID"
        private const val DEVICE = "guest_1"
        private const val EMAIL = "test@example.com"
        private const val TOKEN = "token-1"
    }
}
