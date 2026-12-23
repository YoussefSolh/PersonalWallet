package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/** Claiming guest data, signing out, and deleting everything. */
class SessionUseCasesTest {

    private val authRepository: AuthRepository = mockk()
    private val userDataRepository: UserDataRepository = mockk(relaxed = true)
    private val backupRepository: BackupRepository = mockk()
    private val deviceDataCleaner: DeviceDataCleaner = mockk(relaxed = true)
    private val userPreferences: UserPreferences = mockk(relaxed = true)
    private val transactionRunner = object : TransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }

    private val google = User(id = "google-1", email = "alex@example.com", displayName = "Alex", photoUrl = null)
    private val guest = User(id = "guest_1", email = "", displayName = "Guest", photoUrl = null, isGuest = true)
    private val currentUser = MutableStateFlow<User?>(google)

    private val claim = ClaimGuestDataUseCase(authRepository, userDataRepository, transactionRunner)
    private val signOut = SignOutUseCase(authRepository, userPreferences)
    private val deleteAll =
        DeleteAllUserDataUseCase(authRepository, userDataRepository, backupRepository, deviceDataCleaner, signOut, transactionRunner)

    private val guestIds = listOf("guest_1", ClaimGuestDataUseCase.ORPHANED_DATA_USER_ID)

    @Before
    fun setup() {
        every { authRepository.getCurrentUser() } returns currentUser
        coEvery { authRepository.getDeviceGuestId() } returns "guest_1"
        coEvery { authRepository.signOut() } returns Result.success(Unit)
        coEvery { backupRepository.deleteAllDriveBackups() } returns Result.success(Unit)
        coEvery { backupRepository.discardReplacedData() } returns Unit
    }

    @Test
    fun `guest wallets and the account's own are counted apart`() = runTest {
        coEvery { userDataRepository.countWallets(guestIds) } returns 2
        coEvery { userDataRepository.hasRecords("google-1") } returns true

        assertThat(claim.countClaimableWallets()).isEqualTo(2)
        assertThat(claim.accountHasRecords()).isTrue()
    }

    @Test
    fun `a guest has nothing to claim`() = runTest {
        currentUser.value = guest

        assertThat(claim.countClaimableWallets()).isEqualTo(0)
        val error = claim().exceptionOrNull() as DomainException
        assertThat(error.error).isEqualTo(DomainError.GOOGLE_ACCOUNT_REQUIRED)
        coVerify(exactly = 0) { userDataRepository.moveData(any(), any()) }
    }

    @Test
    fun `claiming moves guest and ownerless data to the account`() = runTest {
        assertThat(claim().isSuccess).isTrue()
        coVerify(exactly = 1) { userDataRepository.moveData(guestIds, "google-1") }
    }

    @Test
    fun `signing out lets the next sign-in offer a restore again`() = runTest {
        assertThat(signOut().isSuccess).isTrue()
        coVerify { userPreferences.clearRestorePrompted() }
    }

    @Test
    fun `Drive backups are deleted before the data on the device`() = runTest {
        assertThat(deleteAll(alsoDeleteDriveBackups = true).isSuccess).isTrue()
        coVerifyOrder {
            backupRepository.deleteAllDriveBackups()
            userDataRepository.deleteAllData("google-1")
            backupRepository.discardReplacedData()
            deviceDataCleaner.forget("google-1")
            authRepository.signOut()
        }
    }

    @Test
    fun `nothing is deleted when the Drive backups can not be`() = runTest {
        coEvery { backupRepository.deleteAllDriveBackups() } returns Result.failure(IllegalStateException("offline"))

        assertThat(deleteAll(alsoDeleteDriveBackups = true).isFailure).isTrue()
        coVerify(exactly = 0) { userDataRepository.deleteAllData(any()) }
        coVerify(exactly = 0) { authRepository.signOut() }
    }

    @Test
    fun `a guest's data is deleted without touching Drive`() = runTest {
        currentUser.value = guest

        assertThat(deleteAll(alsoDeleteDriveBackups = true).isSuccess).isTrue()
        coVerify { userDataRepository.deleteAllData("guest_1") }
        coVerify(exactly = 0) { backupRepository.deleteAllDriveBackups() }
    }
}
