package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.LastBackupTimeStore
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.data.remote.drive.DriveService
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.withDestinationAmounts
import com.youssefsolh.personalwallet.domain.util.withFreshIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepositoryImpl @Inject constructor(
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val currencyDao: CurrencyDao,
    private val driveService: DriveService,
    private val authService: AuthService,
    private val currentUserProvider: CurrentUserProvider,
    private val transactionRunner: TransactionRunner,
    private val lastBackupTimeStore: LastBackupTimeStore
) : BackupRepository {

    companion object {
        private const val TAG = "BackupRepository"
    }

    private fun notSignedIn() = DomainException(DomainError.GOOGLE_ACCOUNT_REQUIRED, "User not signed in")

    /** Drive is reached through the Google account signed in on the device. */
    private fun getCurrentUserEmail(): String? =
        authService.getCurrentGoogleAccount()?.email?.takeIf { it.isNotBlank() }

    override suspend fun createBackup(): Result<BackupData> {
        return try {
            val userId = currentUserProvider.getCurrentUserId()
            val wallets = walletDao.getAllWalletsSync(userId).map { it.toDomain() }
            val transactions = transactionDao.getAllTransactions(userId).first().map { it.toDomain() }
            val categories = categoryDao.getAllCategoriesIncludingDeleted(userId).first().map { it.toDomain() }
            val currencies = currencyDao.getAllCurrencies().first().map { it.toDomain() }

            Result.success(
                BackupData(
                    wallets = wallets,
                    transactions = transactions,
                    categories = categories,
                    currencies = currencies
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun uploadBackupToDrive(backupData: BackupData): Result<String> {
        val email = getCurrentUserEmail()
            ?: return Result.failure(
                DomainException(
                    DomainError.GOOGLE_ACCOUNT_REQUIRED,
                    "User not signed in. Please sign in with a Google account to use backup."
                )
            )

        return driveService.uploadBackup(email, backupData).onSuccess {
            lastBackupTimeStore.setLastBackupTime(currentUserProvider.getCurrentUserId(), System.currentTimeMillis())
            pruneOldBackups(email)
        }
    }

    /** Best effort: a failure here never fails the backup that just succeeded. */
    private suspend fun pruneOldBackups(email: String) {
        driveService.listBackups(email).onSuccess { backups ->
            backups.sortedByDescending { it.timestamp }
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** All-or-nothing: a failure part way through leaves the existing data intact. */
    private suspend fun replaceUserData(userId: String, backupData: BackupData) {
        transactionRunner.runInTransaction {
            addMissingCurrencies(backupData.currencies)
            val backup = backupData.withDestinationAmounts(currencyDao.getAllCurrencies().first().map { it.toDomain() })

            // Clear only the current user's data; other accounts on this device are untouched
            walletDao.deleteAllWalletsForUser(userId)
            transactionDao.deleteAllTransactionsForUser(userId)
            categoryDao.deleteAllCategoriesForUser(userId)

            backup.wallets.forEach { walletDao.insertWallet(it.toEntity(userId)) }
            backup.transactions.forEach { transactionDao.insertTransaction(it.toEntity(userId)) }

            // Default categories are shared rows (userId = 'default') that already exist;
            // re-inserting them under this user would take them away from everyone else.
            backup.categories.filterNot { it.isDefault }.forEach { categoryDao.insertCategory(it.toEntity(userId)) }
        }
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
                    isManualRate = true
                ).toEntity()
            )
        }
    }

    override suspend fun getLastBackupTimestamp(): Long? = observeLastBackupTimestamp().first()

    override fun observeLastBackupTimestamp(): Flow<Long?> = flow {
        emitAll(lastBackupTimeStore.lastBackupTime(currentUserProvider.getCurrentUserId()))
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
            lastBackupTimeStore.setLastBackupTime(currentUserProvider.getCurrentUserId(), null)
        }
    }
}
