package com.youssefsolh.personalwallet.data.repository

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
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.resultWithinMemory
import com.youssefsolh.personalwallet.domain.util.withCurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.withDestinationAmounts
import com.youssefsolh.personalwallet.domain.util.withFreshIds
import com.youssefsolh.personalwallet.domain.util.withOpeningBalances
import java.math.BigDecimal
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
        return resultWithinMemory { transactionRunner.runInTransaction {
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

        return resultWithinMemory {
            driveService.uploadBackup(email, backupData, currentUserProvider.getDeviceId()).getOrThrow()
        }.onSuccess {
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
        return resultWithinMemory { driveService.downloadBackup(email, fileId).getOrThrow() }
    }

    override suspend fun restoreBackup(backupData: BackupData): Result<Unit> = resultWithinMemory {
        BackupFormat.requireReadable(backupData.version)
        replaceUserData(currentUserProvider.getCurrentUserId(), backupData)
        backupTimeStore.releaseAutoBackup()
    }

    /**
     * All-or-nothing: a failure part way through leaves the existing data intact.
     *
     * The data that is there is not deleted but set aside under an owner of its own, where
     * no screen finds it, so that the restore can be undone.
     *
     * The backup goes in under new ids. The data that is set aside often has the same ones, and
     * so can another account on this device. And in a file they can be anything, while the lists
     * on the screens rely on ids that are not used for something else.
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
        data: BackupData,
        onKept: (Boolean) -> Unit
    ) {
        val backupData = data.withCurrencyDecimals()
        transactionRunner.runInTransaction {
            addMissingCurrencies(backupData.currencies)
            val keptReplacedData = userDataRepository.hasRecords(userId)
            onKept(keptReplacedData)
            val backup = backupData.withFreshIds()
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
            val rate = when {
                shared != null -> {
                    val (localRate, backupRate) = shared
                    currency.exchangeRateToDefault.multiply(localRate).divide(backupRate, Currency.RATE_PRECISION)
                }
                // Counted from a currency this app has no rate for, so there is none for this one either
                localDefaultCode != null -> BigDecimal.ZERO
                else -> currency.exchangeRateToDefault
            }
            currencyDao.insertCurrency(
                currency.copy(
                    exchangeRateToDefault = rate.stripTrailingZeros().requireStorable(),
                    isDefault = false,
                    isSystemCurrency = false,
                    // Without a rate the next update from the internet may bring one
                    isManualRate = currency.isManualRate && rate.signum() > 0,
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
