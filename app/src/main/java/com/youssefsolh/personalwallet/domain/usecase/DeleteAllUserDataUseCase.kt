package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/**
 * Deletes everything the app has on this phone for good. If asked, it also deletes the backups in
 * Google Drive and then gives the permission for it back. Afterwards the app is as if it had just
 * been installed.
 *
 * The backups in Drive go first: if that fails nothing has been lost yet and the user can try
 * again. When they are to stay the permission stays too, because Google may delete them without
 * it. The settings go last: they hold the address the permission is given back for.
 */
class DeleteAllUserDataUseCase @Inject constructor(
    private val userDataRepository: UserDataRepository,
    private val backupRepository: BackupRepository,
    private val driveAccount: DriveAccount,
    private val deviceDataCleaner: DeviceDataCleaner,
    private val transactionRunner: TransactionRunner
) {
    /** Returns false when the permission was to be given back and Google could not be told. */
    suspend operator fun invoke(alsoDeleteDriveBackups: Boolean): Result<Boolean> = resultOf {
        if (alsoDeleteDriveBackups) backupRepository.deleteAllDriveBackups().getOrThrow()
        transactionRunner.runInTransaction { userDataRepository.deleteEverything() }
        val isDone = if (alsoDeleteDriveBackups) driveAccount.giveBackPermission() else true
        deviceDataCleaner.forgetEverything()
        isDone
    }
}
