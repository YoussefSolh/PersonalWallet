package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DeletionNote
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UnfinishedDeletion
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Deletes everything the app has on this phone for good. If asked, it also deletes the backups in
 * Google Drive and then gives the permission for it back. Afterwards the app is as if it had just
 * been installed.
 *
 * The backups in Drive go first: if that fails nothing has been lost yet and the user can try
 * again. When they are to stay the permission stays too, because Google may delete them without
 * it. The settings go last: they hold the address the permission is given back for.
 *
 * A backup that is on its way is waited for, and none begins meanwhile. Otherwise one could arrive in Google Drive
 * after all that were there have been deleted.
 *
 * On the phone it goes to its end once it has begun, also when the user leaves the screen. When the app is closed
 * meanwhile, [finish] does the rest at the next start. What tells it so is the [DeletionNote], which goes last.
 */
class DeleteAllUserDataUseCase @Inject constructor(
    private val userDataRepository: UserDataRepository,
    private val backupRepository: BackupRepository,
    private val driveAccount: DriveAccount,
    private val deviceDataCleaner: DeviceDataCleaner,
    private val transactionRunner: TransactionRunner,
    private val backupTraffic: BackupTraffic,
    private val note: DeletionNote
) {
    /** Returns false when the permission was to be given back and Google could not be told. */
    suspend operator fun invoke(alsoDeleteDriveBackups: Boolean): Result<Boolean> = resultOf {
        backupTraffic.stop {
            if (alsoDeleteDriveBackups) backupRepository.deleteAllDriveBackups().getOrThrow()
            deleteFromPhone(UnfinishedDeletion(givesBackPermission = alsoDeleteDriveBackups))
        }
    }

    /** Does the rest of a deletion that the app was closed in, if there was one. To be called at the start, before anything is shown. */
    suspend fun finish(): Result<Unit> = resultOf {
        if (note.read() == null) return@resultOf
        // Only the screen may have been closed. Then it is still going on, and there is nothing left when that is over
        backupTraffic.stop { note.read()?.let { deleteFromPhone(it) } }
    }

    private suspend fun deleteFromPhone(deletion: UnfinishedDeletion): Boolean = withContext(NonCancellable) {
        // A phone that is too full for the note needs the deletion all the more
        resultOf { note.write(deletion) }
        try {
            // What fails keeps nothing else from going, and is told when all the rest is gone
            val records = resultOf { transactionRunner.runInTransaction { userDataRepository.deleteEverything() } }.also { it.getOrThrow() }
            val permission = resultOf { !deletion.givesBackPermission || giveBackPermission() }
            val rest = resultOf { deviceDataCleaner.forgetEverything(areRecordsGone = records.isSuccess) }
            records.getOrThrow()
            permission.getOrThrow().also { rest.getOrThrow() }
        } finally {
            // After a failure as well: the user hears of it and can go on with the app, and what is entered then must stay
            note.remove()
        }
    }

    /** Google may not answer for a long time, and at the start of the app there is nothing to look at meanwhile. */
    private suspend fun giveBackPermission(): Boolean =
        withTimeoutOrNull(PATIENCE_MILLIS) { driveAccount.giveBackPermission() } ?: false

    private companion object {
        const val PATIENCE_MILLIS = 15_000L
    }
}
