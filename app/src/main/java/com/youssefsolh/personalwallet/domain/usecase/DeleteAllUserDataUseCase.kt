package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Permanently deletes the signed-in user's data on this device and, if asked, their
 * Google Drive backups, then signs out. Exported files and settings kept under the user's
 * id go as well. Shared rows (built-in categories, currencies)
 * stay because other accounts on the device use them.
 *
 * Drive backups are deleted first: if that fails nothing local has been lost yet and
 * the user can try again.
 */
class DeleteAllUserDataUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val userDataRepository: UserDataRepository,
    private val backupRepository: BackupRepository,
    private val deviceDataCleaner: DeviceDataCleaner,
    private val signOutUseCase: SignOutUseCase,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(alsoDeleteDriveBackups: Boolean): Result<Unit> = resultOf {
        val user = authRepository.getCurrentUser().first() ?: authRepository.restoreSession()
            ?: throw DomainException(DomainError.NOT_SIGNED_IN, "Not signed in")
        val userId = if (user.isGuest) authRepository.getDeviceGuestId() else user.id

        if (alsoDeleteDriveBackups && !user.isGuest) {
            backupRepository.deleteAllDriveBackups().getOrThrow()
        }
        transactionRunner.runInTransaction {
            userDataRepository.deleteAllData(userId)
            // Also what an earlier restore replaced and is still kept for undoing it
            backupRepository.discardReplacedData()
        }
        deviceDataCleaner.forget(userId)
        signOutUseCase().getOrThrow()
    }
}
