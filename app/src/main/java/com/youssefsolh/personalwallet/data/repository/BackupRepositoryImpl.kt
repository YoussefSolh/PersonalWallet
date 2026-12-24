package com.youssefsolh.personalwallet.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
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
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.data.remote.drive.DriveService
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.BackupNames
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.withDestinationAmounts
import com.youssefsolh.personalwallet.domain.util.withFreshIds
import com.youssefsolh.personalwallet.domain.util.withOpeningBalances
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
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
    private val driveService: DriveService,
    private val authService: AuthService,
    private val currentUserProvider: CurrentUserProvider,
    private val transactionRunner: TransactionRunner,
    private val backupTimeStore: BackupTimeStore
) : BackupRepository {

    companion object {
        private const val REPLACED_PREFIX = "replaced_by_restore:"
        private const val TAG = "BackupRepository"
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }

    private fun notSignedIn() = DomainException(DomainError.GOOGLE_ACCOUNT_REQUIRED, "User not signed in")

    /**
     * Drive is reached through the Google account signed in on the device. Never for a guest:
     * the phone may still know an account that Google could not be told about signing out.
     */
    private suspend fun getCurrentUserEmail(): String? =
        if (currentUserProvider.isGuest()) {
            null
        } else {
            authService.getCurrentGoogleAccount()?.email?.takeIf { it.isNotBlank() }
        }

    override suspend fun createBackup(): Result<BackupData> {
        // One look at the database: a transaction saved half way through would be in the history
        // but not in the balance
        return resultOf { transactionRunner.runInTransaction {
            val userId = currentUserProvider.getCurrentUserId()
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
        } }
    }

    override suspend fun uploadBackupToDrive(backupData: BackupData): Result<String> {
        val email = getCurrentUserEmail()
            ?: return Result.failure(
                DomainException(
                    DomainError.GOOGLE_ACCOUNT_REQUIRED,
                    "User not signed in. Please sign in with a Google account to use backup."
                )
            )

        return driveService.uploadBackup(email, backupData, currentUserProvider.getDeviceId()).onSuccess {
            backupTimeStore.releaseAutoBackup()
            backupTimeStore.setLastBackupTime(currentUserProvider.getCurrentUserId(), System.currentTimeMillis())
            pruneOldBackups(email)
        }
    }

    /** Best effort: a failure here never fails the backup that just succeeded. */
    private suspend fun pruneOldBackups(email: String) {
        driveService.listBackups(email).onSuccess { backups ->
            val deviceId = currentUserProvider.getDeviceId()
            // Each phone clears away its own: one with little on it must not push out the other's
            backups.filter { BackupNames.mayBeFrom(it.name, deviceId) }
                .sortedByDescending { it.timestamp }
                .drop(BackupRepository.KEEP_BACKUPS)
                .forEach { old ->
                    driveService.deleteBackup(email, old.id).onFailure {
                        Log.w(TAG, "Could not delete old backup ${old.id}", it)
                    }
                }
        }
    }

    override suspend fun downloadBackupFromDrive(fileId: String): Result<BackupData> {
        val email = getCurrentUserEmail() ?: return Result.failure(notSignedIn())
        return driveService.downloadBackup(email, fileId)
    }

    override suspend fun restoreBackup(backupData: BackupData): Result<Unit> {
        return try {
            BackupFormat.requireReadable(backupData.version)
            val userId = currentUserProvider.getCurrentUserId()
            try {
                replaceUserData(userId, backupData)
            } catch (e: SQLiteConstraintException) {
                // Another account on this device (often the guest) holds the same rows, and
                // ids are unique across accounts. Nothing was changed; use new ids instead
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
            addMissingCurrencies(backupData.currencies)
            val keptReplacedData = userDataRepository.hasRecords(userId)
            onKept(keptReplacedData)
            val incoming = if (keptReplacedData) backupData.withFreshIds() else backupData
            val backup = incoming
                .withDestinationAmounts(currencyDao.getAllCurrencies().first().map { it.toDomain() })
                .withOpeningBalances()

            // Only the current user's data; other accounts on this device are untouched
            userDataRepository.deleteAllData(replacedId)
            if (keptReplacedData) {
                userDataRepository.moveData(listOf(userId), replacedId)
            } else {
                // Nothing worth keeping: at most some categories
                userDataRepository.deleteAllData(userId)
            }

            backup.wallets.forEach { walletDao.insertWallet(it.toEntity(userId)) }
            backup.transactions.forEach { transactionDao.insertTransaction(it.toEntity(userId)) }

            // Default categories are shared rows (userId = 'default') that already exist;
            // re-inserting them under this user would take them away from everyone else.
            backup.categories.filterNot { it.isDefault }.forEach { categoryDao.insertCategory(it.toEntity(userId)) }
            backup.budgets.forEach { budgetDao.insertBudget(it.toEntity(userId)) }
            backup.recurring.forEach { recurringTransactionDao.insert(it.toEntity(userId)) }
            backup.personDebts.forEach { personDebtDao.insertDebt(it.toEntity(userId)) }
            backup.debtPayments.forEach { personDebtDao.insertPayment(it.toEntity(userId)) }
            backup.attachments.forEach { attachmentDao.insert(it.toEntity(userId)) }
        }
    }

    private fun replacedDataId(userId: String) = REPLACED_PREFIX + userId

    override fun observeUndoableRestore(): Flow<Long?> = flow {
        emitAll(backupTimeStore.restoreTime(currentUserProvider.getCurrentUserId()))
    }

    override suspend fun undoRestore(): Result<Unit> = resultOf {
        val userId = currentUserProvider.getCurrentUserId()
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
        // Of every account that was used on this phone, whether it ever comes back or not
        for (replacedId in userDataRepository.ownersStartingWith(REPLACED_PREFIX)) {
            val userId = replacedId.removePrefix(REPLACED_PREFIX)
            val restoredAt = backupTimeStore.restoreTime(userId).first()
            if (restoredAt != null && now - restoredAt < BackupRepository.KEEP_REPLACED_DATA_DAYS * DAY_MILLIS) continue
            transactionRunner.runInTransaction { userDataRepository.deleteAllData(replacedId) }
            backupTimeStore.setRestoreTime(userId, null)
        }
    }

    override suspend fun discardReplacedData() {
        val userId = currentUserProvider.getCurrentUserId()
        transactionRunner.runInTransaction { userDataRepository.deleteAllData(replacedDataId(userId)) }
        backupTimeStore.setRestoreTime(userId, null)
    }

    /**
     * Currencies are per device. A restore adds the ones this device lacks and never
     * changes a local rate. Rates in the backup are relative to the backup's default
     * currency, so they are re-based on this device's default through a currency that
     * both have: the device's default if possible, any other if not.
     */
    private suspend fun addMissingCurrencies(backupCurrencies: List<Currency>) {
        if (backupCurrencies.isEmpty()) return
        val localDefaultCode = currencyDao.getDefaultCurrencySync()?.code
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
            val rate = shared?.let { (localRate, backupRate) ->
                currency.exchangeRateToDefault.multiply(localRate).divide(backupRate, Currency.RATE_PRECISION)
            } ?: currency.exchangeRateToDefault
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

    override suspend fun getLastBackupTimestamp(): Long? = observeLastBackupTimestamp().first()

    override fun observeLastBackupTimestamp(): Flow<Long?> = flow {
        emitAll(backupTimeStore.lastBackupTime(currentUserProvider.getCurrentUserId()))
    }

    override suspend fun listDriveBackups(): Result<List<DriveBackupInfo>> {
        val email = getCurrentUserEmail() ?: return Result.failure(notSignedIn())
        return driveService.listBackups(email)
    }

    override suspend fun deleteDriveBackup(fileId: String): Result<Unit> {
        val email = getCurrentUserEmail() ?: return Result.failure(notSignedIn())
        return driveService.deleteBackup(email, fileId)
    }

    override suspend fun deleteAllDriveBackups(): Result<Unit> {
        val email = getCurrentUserEmail() ?: return Result.failure(notSignedIn())
        return driveService.listBackups(email).mapCatching { backups ->
            backups.forEach { driveService.deleteBackup(email, it.id).getOrThrow() }
            backupTimeStore.setLastBackupTime(currentUserProvider.getCurrentUserId(), null)
        }
    }
}
