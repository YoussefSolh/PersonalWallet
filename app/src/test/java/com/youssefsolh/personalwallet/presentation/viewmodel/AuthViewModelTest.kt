package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.ClaimGuestDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.SignInAsGuestUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val authRepository: AuthRepository = mockk()
    private val claimGuestDataUseCase: ClaimGuestDataUseCase = mockk()
    private val signInAsGuestUseCase: SignInAsGuestUseCase = mockk()
    private val authService: AuthService = mockk()
    private val backupRepository: BackupRepository = mockk()
    private val restoreDataUseCase: RestoreDataUseCase = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)

    private val alex = User(id = "google-1", email = "alex@example.com", displayName = "Alex", photoUrl = null)
    private val oldBackup = DriveBackupInfo("old", "old.json", timestamp = 1_000, size = 10)
    private val newBackup = DriveBackupInfo("new", "new.json", timestamp = 2_000, size = 10)

    private val viewModel by lazy {
        AuthViewModel(
            authRepository,
            claimGuestDataUseCase,
            signInAsGuestUseCase,
            authService,
            backupRepository,
            restoreDataUseCase,
            userPreferences
        )
    }
    private val step get() = viewModel.uiState.value.step
    private val error get() = viewModel.uiState.value.error

    @Before
    fun setup() {
        coEvery { authRepository.completeGoogleSignIn() } returns Result.success(alex)
        coEvery { claimGuestDataUseCase.accountHasRecords() } returns false
        coEvery { claimGuestDataUseCase.countClaimableWallets() } returns 0
        coEvery { claimGuestDataUseCase() } returns Result.success(Unit)
        coEvery { userPreferences.hasBeenPromptedForRestore(any()) } returns false
        coEvery { backupRepository.listDriveBackups() } returns Result.success(listOf(oldBackup, newBackup))
    }

    @Test
    fun `an empty account is offered its newest backup`() = runTest(testDispatcher) {
        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()

        assertThat(step).isEqualTo(SignInStep.AskToRestore(newBackup))
    }

    @Test
    fun `an account with wallets on this device goes straight on, so nothing is replaced`() = runTest(testDispatcher) {
        coEvery { claimGuestDataUseCase.accountHasRecords() } returns true

        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()

        assertThat(step).isEqualTo(SignInStep.Done)
        coVerify(exactly = 0) { backupRepository.listDriveBackups() }
    }

    @Test
    fun `a restore is not offered when the wallets could not be counted`() = runTest(testDispatcher) {
        coEvery { claimGuestDataUseCase.accountHasRecords() } throws IllegalStateException("database")

        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()

        assertThat(step).isEqualTo(SignInStep.Done)
    }

    @Test
    fun `after moving guest wallets the offer says how many it would replace`() = runTest(testDispatcher) {
        coEvery { claimGuestDataUseCase.countClaimableWallets() } returns 2

        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()
        assertThat(step).isEqualTo(SignInStep.AskToMove(2, "alex@example.com"))

        viewModel.onMoveAnswered(true)
        advanceUntilIdle()
        assertThat(step).isEqualTo(SignInStep.AskToRestore(newBackup, walletsReplaced = 2))
        coVerify { userPreferences.markMoveDataAnswered("google-1") }
    }

    @Test
    fun `keeping guest wallets separate moves nothing`() = runTest(testDispatcher) {
        coEvery { claimGuestDataUseCase.countClaimableWallets() } returns 2

        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()
        viewModel.onMoveAnswered(false)
        advanceUntilIdle()

        assertThat(step).isEqualTo(SignInStep.AskToRestore(newBackup, walletsReplaced = 0))
        coVerify(exactly = 0) { claimGuestDataUseCase() }
    }

    @Test
    fun `a failed move asks again with the reason`() = runTest(testDispatcher) {
        coEvery { claimGuestDataUseCase.countClaimableWallets() } returns 1
        coEvery { claimGuestDataUseCase() } returns Result.failure(IllegalStateException("disk"))

        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()
        viewModel.onMoveAnswered(true)
        advanceUntilIdle()

        assertThat(step).isEqualTo(
            SignInStep.AskToMove(1, "alex@example.com", UiText.Resource(R.string.move_data_failed))
        )
    }

    @Test
    fun `a failed restore brings the offer back so it can be tried again`() = runTest(testDispatcher) {
        coEvery { restoreDataUseCase("new") } returnsMany listOf(
            Result.failure(UnknownHostException("host")),
            Result.success(Unit)
        )

        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()
        viewModel.restoreOfferedBackup()
        assertThat(step).isEqualTo(SignInStep.Restoring)
        advanceUntilIdle()
        assertThat(step).isEqualTo(SignInStep.AskToRestore(newBackup, error = UiText.Resource(R.string.error_network)))
        coVerify(exactly = 0) { userPreferences.markRestorePrompted(any()) }

        viewModel.restoreOfferedBackup()
        advanceUntilIdle()
        assertThat(step).isEqualTo(SignInStep.Done)
        coVerify { userPreferences.markRestorePrompted("alex@example.com") }
    }

    @Test
    fun `declining the restore is remembered`() = runTest(testDispatcher) {
        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()
        viewModel.declineRestore()
        advanceUntilIdle()

        assertThat(step).isEqualTo(SignInStep.Done)
        coVerify { userPreferences.markRestorePrompted("alex@example.com") }
        coVerify(exactly = 0) { restoreDataUseCase(any()) }
    }

    @Test
    fun `not reaching Drive does not hold up the sign-in`() = runTest(testDispatcher) {
        coEvery { backupRepository.listDriveBackups() } returns Result.failure(UnknownHostException("host"))

        viewModel.onGoogleSignInSucceeded()
        advanceUntilIdle()

        assertThat(step).isEqualTo(SignInStep.Done)
        coVerify(exactly = 0) { userPreferences.markRestorePrompted(any()) }
    }

    @Test
    fun `closing the Google screen shows no error, other failures do`() = runTest(testDispatcher) {
        viewModel.onGoogleSignInFailed(AuthViewModel.STATUS_CANCELLED)
        assertThat(error).isNull()

        viewModel.onGoogleSignInFailed(AuthViewModel.STATUS_DEVELOPER_ERROR)
        assertThat(error).isEqualTo(UiText.Resource(R.string.login_error_not_configured))

        viewModel.onGoogleSignInFailed(AuthViewModel.STATUS_NETWORK_ERROR)
        assertThat(error).isEqualTo(UiText.Resource(R.string.error_network))

        viewModel.onGoogleSignInFailed(null)
        assertThat(error).isEqualTo(UiText.Resource(R.string.login_error_no_google))
        assertThat(step).isEqualTo(SignInStep.SignedOut)
    }

    @Test
    fun `a guest goes straight on`() = runTest(testDispatcher) {
        coEvery { signInAsGuestUseCase() } returns
            Result.success(User(id = "guest_1", email = "", displayName = "Guest", photoUrl = null, isGuest = true))

        viewModel.signInAsGuest()
        advanceUntilIdle()

        assertThat(step).isEqualTo(SignInStep.Done)
        coVerify(exactly = 0) { backupRepository.listDriveBackups() }
    }
}
