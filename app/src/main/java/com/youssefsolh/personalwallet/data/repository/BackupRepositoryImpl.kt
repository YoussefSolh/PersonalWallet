package com.youssefsolh.personalwallet.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveFiles
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.BackupNames
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.withCurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.withDestinationAmounts
import com.youssefsolh.personalwallet.domain.util.withFreshIds
import com.youssefsolh.personalwallet.domain.util.withOpeningBalances
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepositoryImpl @Inject constructor(
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val currencyDao: CurrencyDao,
    private val budgetDao: BudgetDao,
    private val recurringTransactionDao: RecurringTransactionDao,
    private val personDebtDao: PersonDebtDao,
    private val attachmentDao: AttachmentDao,
    private val userDataRepository: UserDataRepository,
    private val driveFiles: DriveFiles,
    private val driveConnection: DriveConnection,
    private val owner: DataOwner,
    private val transactionRunner: TransactionRunner,
    private val backupTimeStore: BackupTimeStore
) : BackupRepository {

    companion object {
        private const val TAG = "BackupRepository"
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000

        /** What everything was in before the app knew currencies. */
        private const val FIRST_CURRENCY = "USD"
    }

    override suspend fun createBackup(): Result<BackupData> = resultOf { backupOf(owner.id()) }

    private suspend fun backupOf(userId: String): BackupData {
        // One look at the database: a transaction saved half way through would be in the history
        // but not in the balance
        return transactionRunner.runInTransaction {
            val wallets = walletDao.getAllWalletsSync(userId).map { it.toDomain() }
            val transactions = transactionDao.getAllTransactions(userId).first().map { it.toDomain() }
            val categories = categoryDao.getAllCategoriesIncludingDeleted(userId).first().map { it.toDomain() }
            val currencies = currencyDao.getAllCurrencies().first().map { it.toDomain() }

            BackupData(
                wallets = wallets,
                transactions = transactions,
                categories = categories,
                currencies = currencies,
                budgets = budgetDao.getBudgets(userId).first().map { it.toDomain() },
                recurring = recurringTransactionDao.getAll(userId).first().map { it.toDomain() },
                personDebts = personDebtDao.getDebts(userId).first().map { it.toDomain() },
                debtPayments = personDebtDao.getPayments(userId).first().map { it.toDomain() },
                attachments = attachmentDao.getAll(userId).first().map { it.toDomain() }
            )
        }
    }

    override suspend fun uploadBackupToDrive(backupData: BackupData): Result<String> = resultOf {
        val name = BackupNames.create(System.currentTimeMillis(), owner.installationId())
        val content = withContext(Dispatchers.Default) { BackupFormat.encode(backupData).toByteArray() }
        val fileId = driveConnection.use { token -> driveFiles.upload(token, name, content) }
        backupTimeStore.releaseAutoBackup()
        backupTimeStore.setLastBackupTime(owner.id(), System.currentTimeMillis())
        // The new backup is safe by now, so a failure here is not one of the backup
        resultOf { deleteOldBackups() }.onFailure { Log.w(TAG, "Could not delete old backups", it) }
        fileId
    }

    /** Each phone clears away its own: one with little on it must not push out the other's. */
    private suspend fun deleteOldBackups() = driveConnection.use { token ->
        ownBackups(driveFiles.list(token))
            .sortedByDescending { it.timestamp }
            .drop(BackupRepository.KEEP_BACKUPS)
            .forEach { driveFiles.delete(token, it.id) }
    }

    private suspend fun ownBackups(backups: List<DriveBackupInfo>): List<DriveBackupInfo> {
        val installationId = owner.installationId()
        return backups.filter { BackupNames.mayBeFrom(it.name, installationId) }
    }

    override suspend fun downloadBackupFromDrive(fileId: String): Result<BackupData> = resultOf {
        val content = driveConnection.use { token -> driveFiles.download(token, fileId) }
        withContext(Dispatchers.Default) { BackupFormat.decode(content.toString(Charsets.UTF_8)) }
    }

    override suspend fun restoreBackup(backupData: BackupData): Result<Unit> {
        return try {
            BackupFormat.requireReadable(backupData.version)
            val userId = owner.id()
            try {
                replaceUserData(userId, backupData)
            } catch (e: SQLiteConstraintException) {
                // Data of another account on this phone holds the same rows, and ids are
                // unique across all owners. Nothing was changed; use new ids instead
                Log.w(TAG, "Backup ids are taken; restoring under new ones", e)
                replaceUserData(userId, backupData.withFreshIds())
            }
            backupTimeStore.releaseAutoBackup()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * All-or-nothing: a failure part way through leaves the existing data intact.
     *
     * The data that is there is not deleted but set aside under an owner of its own, where
     * no screen finds it, so that the restore can be undone. The backup often has the same
     * ids as that data, so it goes in under new ones.
     */
    private suspend fun replaceUserData(userId: String, backupData: BackupData) {
        val replacedId = replacedDataId(userId)
        var keptReplacedData = false
        // Noted before the data is moved: replaced data without a time counts as expired
        val previousTime = backupTimeStore.restoreTime(userId).first()
        backupTimeStore.setRestoreTime(userId, System.currentTimeMillis())
        try {
            replaceInTransaction(userId, replacedId, backupData) { keptReplacedData = it }
        } catch (e: Throwable) {
            withContext(NonCancellable) { backupTimeStore.setRestoreTime(userId, previousTime) }
            throw e
        }
        if (!keptReplacedData) backupTimeStore.setRestoreTime(userId, null)
    }

    private suspend fun replaceInTransaction(
        userId: String,
        replacedId: String,
        backupData: BackupData,
        onKept: (Boolean) -> Unit
    ) {
        transactionRunner.runInTransaction {
            addMissingCurrencies(backupData.withCurrencyDecimals())
            val keptReplacedData = userDataRepository.hasRecords(userId)
            onKept(keptReplacedData)
            val incoming = if (keptReplacedData) backupData.withFreshIds() else backupData
            val backup = incoming
                .withDestinationAmounts(currencyDao.getAllCurrencies().first().map { it.toDomain() })
                .withOpeningBalances()

            // Only the data that is shown; that of another account on this phone is untouched
            userDataRepository.deleteAllData(replacedId)
            if (keptReplacedData) {
                userDataRepository.moveData(listOf(userId), replacedId)
            } else {
                // Nothing worth keeping: at most some categories
                userDataRepository.deleteAllData(userId)
            }

            backup.wallets.forEach { walletDao.insertWallet(it.toEntity(userId)) }
            backup.transactions.forEach { transactionDao.insertTransaction(it.toEntity(userId)) }

            // Built-in categories belong to nobody (userId = 'default') and already exist
            backup.categories.filterNot { it.isDefault }.forEach { categoryDao.insertCategory(it.toEntity(userId)) }
            backup.budgets.forEach { budgetDao.insertBudget(it.toEntity(userId)) }
            backup.recurring.forEach { recurringTransactionDao.insert(it.toEntity(userId)) }
            backup.personDebts.forEach { personDebtDao.insertDebt(it.toEntity(userId)) }
            backup.debtPayments.forEach { personDebtDao.insertPayment(it.toEntity(userId)) }
            backup.attachments.forEach { attachmentDao.insert(it.toEntity(userId)) }
        }
    }

    private fun replacedDataId(userId: String) = UserDataRepository.REPLACED_PREFIX + userId

    override fun observeUndoableRestore(): Flow<Long?> = flow {
        emitAll(backupTimeStore.restoreTime(owner.id()))
    }

    override suspend fun undoRestore(): Result<Unit> = resultOf {
        val userId = owner.id()
        val replacedId = replacedDataId(userId)
        transactionRunner.runInTransaction {
            if (!userDataRepository.hasRecords(replacedId)) {
                throw DomainException(DomainError.NOTHING_TO_UNDO, "No replaced data is kept")
            }
            userDataRepository.deleteAllData(userId)
            userDataRepository.moveData(listOf(replacedId), userId)
        }
        backupTimeStore.setRestoreTime(userId, null)
    }

    override suspend fun deleteExpiredReplacedData(now: Long) {
        // Of every owner: another account on this phone may have left some too
        for (replacedId in userDataRepository.lastChanges().keys) {
            if (!replacedId.startsWith(UserDataRepository.REPLACED_PREFIX)) continue
            val userId = replacedId.removePrefix(UserDataRepository.REPLACED_PREFIX)
            val restoredAt = backupTimeStore.restoreTime(userId).first()
            if (restoredAt != null && now - restoredAt < BackupRepository.KEEP_REPLACED_DATA_DAYS * DAY_MILLIS) continue
            transactionRunner.runInTransaction { userDataRepository.deleteAllData(replacedId) }
            backupTimeStore.setRestoreTime(userId, null)
        }
    }

    /**
     * Currencies are per device. A restore adds the ones this device lacks and never
     * changes a local rate. Rates in the backup are relative to the backup's default
     * currency, so they are re-based on this device's default through a currency that
     * both have: the device's default if possible, any other if not.
     */
    private suspend fun addMissingCurrencies(backup: BackupData) {
        val backupCurrencies = backup.currencies.ifEmpty { currenciesOfWallets(backup) }
        val localDefaultCode = currencyDao.getDefaultCurrencySync()?.code
            ?: return startWith(backupCurrencies.ifEmpty { listOf(withoutRate(FIRST_CURRENCY)) })
        val shared = backupCurrencies
            .filter { it.exchangeRateToDefault.signum() > 0 }
            .sortedByDescending { it.code == localDefaultCode }
            .firstNotNullOfOrNull { inBackup ->
                currencyDao.getCurrencyByCode(inBackup.code)?.toDomain()
                    ?.takeIf { it.exchangeRateToDefault.signum() > 0 }
                    ?.let { local -> local.exchangeRateToDefault to inBackup.exchangeRateToDefault }
            }

        backupCurrencies.forEach { currency ->
            if (currencyDao.getCurrencyByCode(currency.code) != null) return@forEach
            val rate = if (shared == null) {
                // Counted from a currency this app has no rate for, so there is none for this one either
                BigDecimal.ZERO
            } else {
                val (localRate, backupRate) = shared
                currency.exchangeRateToDefault.multiply(localRate).divide(backupRate, Currency.RATE_PRECISION)
            }
            currencyDao.insertCurrency(
                currency.copy(
                    exchangeRateToDefault = rate.stripTrailingZeros(),
                    isDefault = false,
                    isSystemCurrency = false,
                    lastRateUpdate = null
                ).toEntity()
            )
        }
    }

    /**
     * The oldest backups hold no currencies. Their wallets tell which there have to be, the most
     * used one first, but not at what rates.
     */
    private fun currenciesOfWallets(backup: BackupData): List<Currency> =
        backup.wallets.groupingBy { it.currency }.eachCount().entries
            .sortedByDescending { it.value }
            .map { withoutRate(it.key) }

    private fun withoutRate(code: String): Currency {
        val known = CurrencyCatalog.find(code)
        return Currency(
            code = code,
            name = known?.name ?: code,
            symbol = known?.symbol ?: code,
            exchangeRateToDefault = BigDecimal.ZERO,
            decimals = CurrencyDecimals.of(code)
        )
    }

    /** An app that was not set up yet has no currency. It takes over those of a backup, with the same default and rates. */
    private suspend fun startWith(currencies: List<Currency>) {
        val default = currencies.firstOrNull { it.isDefault } ?: currencies.first()
        currencies.distinctBy { it.code }.forEach { currency ->
            val isDefault = currency.code == default.code
            currencyDao.insertCurrency(
                currency.copy(
                    exchangeRateToDefault = if (isDefault) BigDecimal.ONE else currency.exchangeRateToDefault,
                    isDefault = isDefault
                ).toEntity()
            )
        }
    }

    override suspend fun getLastBackupTimestamp(): Long? = observeLastBackupTimestamp().first()

    override fun observeLastBackupTimestamp(): Flow<Long?> = flow {
        emitAll(backupTimeStore.lastBackupTime(owner.id()))
    }

    override suspend fun listDriveBackups(): Result<List<DriveBackupInfo>> = resultOf {
        val backups = driveConnection.use { token -> driveFiles.list(token) }
        // What is really there counts. The newest may have been deleted, or be from before Drive was connected again
        backupTimeStore.setLastBackupTime(owner.id(), ownBackups(backups).maxOfOrNull { it.timestamp })
        backups
    }

    override suspend fun deleteDriveBackup(fileId: String): Result<Unit> = resultOf {
        driveConnection.use { token -> driveFiles.delete(token, fileId) }
    }

    override suspend fun deleteAllDriveBackups(): Result<Unit> = resultOf {
        driveConnection.use { token -> driveFiles.list(token).forEach { driveFiles.delete(token, it.id) } }
        backupTimeStore.setLastBackupTime(owner.id(), null)
    }

    override suspend fun otherAccounts(): List<OtherAccount> {
        val shown = owner.id()
        return userDataRepository.lastChanges()
            .filterKeys { it != shown && !it.startsWith(UserDataRepository.REPLACED_PREFIX) && userDataRepository.hasRecords(it) }
            .map { (id, lastChange) -> OtherAccount(id, userDataRepository.countWallets(id), lastChange) }
            .sortedByDescending { it.lastChange }
    }

    override suspend fun createBackupOf(otherOwner: String): Result<BackupData> = resultOf { backupOf(otherOwner) }

    override suspend fun deleteDataOf(otherOwner: String): Result<Unit> = resultOf {
        require(otherOwner != owner.id()) { "This is the data that is shown" }
        transactionRunner.runInTransaction {
            userDataRepository.deleteAllData(otherOwner)
            userDataRepository.deleteAllData(replacedDataId(otherOwner))
        }
    }
}
