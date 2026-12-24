package com.youssefsolh.personalwallet.data.repository

import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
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
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.data.remote.drive.DriveService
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
 * Unit tests for BackupRepositoryImpl: backup creation, Drive access gating on a signed-in
 * Google account, and user-scoped, transactional restore.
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
    private val driveService: DriveService = mockk()
    private val currencyDao: CurrencyDao = mockk(relaxed = true)
    private val lastBackupTime = MutableStateFlow<Long?>(null)
    private var autoBackupReleased = false
    private val restoreTime = MutableStateFlow<Long?>(null)
    private val backupTimeStore = object : BackupTimeStore {
        override fun lastBackupTime(userId: String) = lastBackupTime
        override suspend fun setLastBackupTime(userId: String, time: Long?) { lastBackupTime.value = time }
        override fun restoreTime(userId: String) = restoreTime
        override suspend fun setRestoreTime(userId: String, time: Long?) { restoreTime.value = time }
        override suspend fun releaseAutoBackup() { autoBackupReleased = true }
    }
    private val authService: AuthService = mockk()
    private val currentUserProvider: CurrentUserProvider = mockk()
    private val googleSignInAccount: GoogleSignInAccount = mockk()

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
        coEvery { currentUserProvider.getCurrentUserId() } returns USER_ID
        coEvery { currentUserProvider.isGuest() } returns false
        coEvery { currentUserProvider.getDeviceId() } returns DEVICE
        every { currencyDao.getAllCurrencies() } returns flowOf(emptyList())
        every { budgetDao.getBudgets(any()) } returns flowOf(emptyList())
        every { recurringTransactionDao.getAll(any()) } returns flowOf(emptyList())
        every { personDebtDao.getDebts(any()) } returns flowOf(emptyList())
        every { personDebtDao.getPayments(any()) } returns flowOf(emptyList())
        every { attachmentDao.getAll(any()) } returns flowOf(emptyList())
        coEvery { walletDao.countWalletsForUsers(any()) } returns 0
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
                walletDao, transactionDao, categoryDao, budgetDao, recurringTransactionDao, personDebtDao, attachmentDao
            ),
            driveService,
            authService,
            currentUserProvider,
            transactionRunner,
            backupTimeStore
        )
    }

    // ========== createBackup ==========

    @Test
    fun `createBackup collects the current user's data`() = runTest {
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
    fun `upload succeeds for a signed-in Google account and records the timestamp`() = runTest {
        every { googleSignInAccount.email } returns EMAIL
        every { authService.getCurrentGoogleAccount() } returns googleSignInAccount
        coEvery { driveService.uploadBackup(EMAIL, backupData, DEVICE) } returns Result.success("file123")
        coEvery { driveService.listBackups(EMAIL) } returns Result.success(emptyList())

        val result = repository.uploadBackupToDrive(backupData)

        assertThat(result.getOrNull()).isEqualTo("file123")
        assertThat(repository.getLastBackupTimestamp()).isNotNull()
        assertThat(autoBackupReleased).isTrue()
    }

    @Test
    fun `upload keeps only the newest backups`() = runTest {
        every { googleSignInAccount.email } returns EMAIL
        every { authService.getCurrentGoogleAccount() } returns googleSignInAccount
        coEvery { driveService.uploadBackup(EMAIL, backupData, DEVICE) } returns Result.success("new")
        val listing = (1..7).map { DriveBackupInfo(id = "b$it", name = "wallet_backup_$it", timestamp = it.toLong(), size = 1) }
        coEvery { driveService.listBackups(EMAIL) } returns Result.success(listing)
        coEvery { driveService.deleteBackup(EMAIL, any()) } returns Result.success(Unit)

        repository.uploadBackupToDrive(backupData).getOrThrow()

        coVerify(exactly = 1) { driveService.deleteBackup(EMAIL, "b1") }
        coVerify(exactly = 1) { driveService.deleteBackup(EMAIL, "b2") }
        coVerify(exactly = 2) { driveService.deleteBackup(EMAIL, any()) }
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
    fun `upload fails without a Google account`() = runTest {
        every { authService.getCurrentGoogleAccount() } returns null

        val result = repository.uploadBackupToDrive(backupData)

        assertThat(result.isFailure).isTrue()
        assertThat(repository.getLastBackupTimestamp()).isNull()
        coVerify(exactly = 0) { driveService.uploadBackup(any(), any(), any()) }
    }

    @Test
    fun `upload fails when the account email is blank`() = runTest {
        every { googleSignInAccount.email } returns "  "
        every { authService.getCurrentGoogleAccount() } returns googleSignInAccount

        assertThat(repository.uploadBackupToDrive(backupData).isFailure).isTrue()
        coVerify(exactly = 0) { driveService.uploadBackup(any(), any(), any()) }
    }

    @Test
    fun `download and list fail without a Google account`() = runTest {
        every { authService.getCurrentGoogleAccount() } returns null

        assertThat(repository.downloadBackupFromDrive("file123").isFailure).isTrue()
        assertThat(repository.listDriveBackups().isFailure).isTrue()
    }

    @Test
    fun `listDriveBackups returns the Drive listing`() = runTest {
        val info = DriveBackupInfo(id = "file123", name = "backup.json", timestamp = 1L, size = 10L)
        every { googleSignInAccount.email } returns EMAIL
        every { authService.getCurrentGoogleAccount() } returns googleSignInAccount
        coEvery { driveService.listBackups(EMAIL) } returns Result.success(listOf(info))

        assertThat(repository.listDriveBackups().getOrThrow()).containsExactly(info)
    }

    // ========== restoreBackup ==========

    @Test
    fun `a restore sets the replaced data aside and brings the backup in under new ids`() = runTest {
        coEvery { walletDao.countWalletsForUsers(listOf(USER_ID)) } returns 1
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
        coEvery { walletDao.countWalletsForUsers(listOf(REPLACED_ID)) } returns 1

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
        coEvery { personDebtDao.ownersStartingWith("replaced_by_restore:") } returns listOf(REPLACED_ID)
        restoreTime.value = 1_000L

        repository.deleteExpiredReplacedData(now = 1_000L + 7 * day - 1)
        coVerify(exactly = 0) { walletDao.deleteAllWalletsForUser(any()) }

        repository.deleteExpiredReplacedData(now = 1_000L + 7 * day)
        coVerify(exactly = 1) { walletDao.deleteAllWalletsForUser(REPLACED_ID) }
        coVerify(exactly = 0) { walletDao.deleteAllWalletsForUser(USER_ID) }
        assertThat(restoreTime.value).isNull()
    }

    @Test
    fun `restore clears only the current user's data inside one transaction`() = runTest {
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
    fun `restore inserts rows under the current user and skips shared default categories`() = runTest {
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
        every { googleSignInAccount.email } returns EMAIL
        every { authService.getCurrentGoogleAccount() } returns googleSignInAccount
        fun error(result: Result<*>) = (result.exceptionOrNull() as DomainException).error

        coEvery { driveService.downloadBackup(EMAIL, "file") } throws OutOfMemoryError()
        assertThat(error(repository.downloadBackupFromDrive("file"))).isEqualTo(DomainError.BACKUP_TOO_LARGE)

        coEvery { driveService.uploadBackup(EMAIL, backupData, DEVICE) } throws OutOfMemoryError()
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
        coEvery { currencyDao.getCurrencyByCode("AAA") } returns
            CurrencyEntity(code = "AAA", name = "", symbol = "", exchangeRateToDefault = "1")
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
        coEvery { personDebtDao.ownersStartingWith(any()) } returns listOf("replaced_by_restore:someone-else")

        repository.deleteExpiredReplacedData(now = 5L)

        coVerify(exactly = 1) { walletDao.deleteAllWalletsForUser("replaced_by_restore:someone-else") }
    }

    @Test
    fun `backups of another phone are not cleared away`() = runTest {
        every { googleSignInAccount.email } returns EMAIL
        every { authService.getCurrentGoogleAccount() } returns googleSignInAccount
        coEvery { driveService.uploadBackup(EMAIL, backupData, DEVICE) } returns Result.success("new")
        val mine = (11..16).map { DriveBackupInfo("m$it", BackupNames.create(it.toLong(), DEVICE), timestamp = it.toLong(), size = 1) }
        val theirs = (1..6).map { DriveBackupInfo("t$it", BackupNames.create(it.toLong(), "guest_2"), timestamp = it.toLong(), size = 1) }
        coEvery { driveService.listBackups(EMAIL) } returns Result.success(mine + theirs)
        coEvery { driveService.deleteBackup(EMAIL, any()) } returns Result.success(Unit)

        repository.uploadBackupToDrive(backupData).getOrThrow()

        coVerify(exactly = 1) { driveService.deleteBackup(EMAIL, any()) }
        coVerify(exactly = 1) { driveService.deleteBackup(EMAIL, "m11") }
    }

    @Test
    fun `a guest never reaches the Drive of an account the phone still knows`() = runTest {
        coEvery { currentUserProvider.isGuest() } returns true
        every { googleSignInAccount.email } returns EMAIL
        every { authService.getCurrentGoogleAccount() } returns googleSignInAccount

        assertThat(repository.uploadBackupToDrive(backupData).isFailure).isTrue()
        coVerify(exactly = 0) { driveService.uploadBackup(any(), any(), any()) }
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
    }
}
