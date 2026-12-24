package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class DeleteAllUserDataUseCaseTest {

    private val userDataRepository: UserDataRepository = mockk(relaxed = true)
    private val backupRepository: BackupRepository = mockk()
    private val driveAccount: DriveAccount = mockk()
    private val deviceDataCleaner: DeviceDataCleaner = mockk(relaxed = true)
    private var isInTransaction = false
    private val transactionRunner = object : TransactionRunner {
        override suspend fun <R> runInTransaction(block: suspend () -> R): R {
            isInTransaction = true
            return try { block() } finally { isInTransaction = false }
        }
    }

    private val deleteAll =
        DeleteAllUserDataUseCase(userDataRepository, backupRepository, driveAccount, deviceDataCleaner, transactionRunner)

    @Before
    fun setup() {
        coEvery { backupRepository.deleteAllDriveBackups() } returns Result.success(Unit)
        coEvery { driveAccount.giveBackPermission() } returns true
    }

    @Test
    fun `everything goes, the backups in Drive first and the settings last`() = runTest {
        var deletedInTransaction = false
        coEvery { userDataRepository.deleteEverything() } answers { deletedInTransaction = isInTransaction }

        assertThat(deleteAll(alsoDeleteDriveBackups = true).getOrThrow()).isTrue()

        coVerifyOrder {
            backupRepository.deleteAllDriveBackups()
            userDataRepository.deleteEverything()
            driveAccount.giveBackPermission()
            deviceDataCleaner.forgetEverything()
        }
        assertThat(deletedInTransaction).isTrue()
    }

    @Test
    fun `nothing is deleted when the Drive backups can not be`() = runTest {
        coEvery { backupRepository.deleteAllDriveBackups() } returns Result.failure(IllegalStateException("offline"))

        assertThat(deleteAll(alsoDeleteDriveBackups = true).isFailure).isTrue()
        coVerify(exactly = 0) { userDataRepository.deleteEverything() }
        coVerify(exactly = 0) { driveAccount.giveBackPermission() }
        coVerify(exactly = 0) { deviceDataCleaner.forgetEverything() }
    }

    @Test
    fun `backups in Drive that are to stay keep the permission that Google holds them with`() = runTest {
        assertThat(deleteAll(alsoDeleteDriveBackups = false).getOrThrow()).isTrue()

        coVerify(exactly = 0) { backupRepository.deleteAllDriveBackups() }
        coVerify(exactly = 0) { driveAccount.giveBackPermission() }
        // The connected account is forgotten with the other settings
        coVerify(exactly = 1) { userDataRepository.deleteEverything() }
        coVerify(exactly = 1) { deviceDataCleaner.forgetEverything() }
    }

    @Test
    fun `a permission that could not be given back does not keep the data, but is told`() = runTest {
        coEvery { driveAccount.giveBackPermission() } returns false

        assertThat(deleteAll(alsoDeleteDriveBackups = true).getOrThrow()).isFalse()
        coVerify(exactly = 1) { userDataRepository.deleteEverything() }
        coVerify(exactly = 1) { deviceDataCleaner.forgetEverything() }
    }
}
