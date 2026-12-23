package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.BackupDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.SignOutUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val backupDataUseCase: BackupDataUseCase = mockk()
    private val restoreDataUseCase: RestoreDataUseCase = mockk()
    private val backupRepository: BackupRepository = mockk()
    private val signOutUseCase: SignOutUseCase = mockk()
    private val deleteAllUserDataUseCase: DeleteAllUserDataUseCase = mockk()
    private val authRepository: AuthRepository = mockk()
    private val currencyRepository: CurrencyRepository = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)

    private val user = MutableStateFlow<User?>(
        User(id = "google-1", email = "alex@example.com", displayName = "Alex", photoUrl = null)
    )
    private val older = DriveBackupInfo("old", "old.json", timestamp = 1_000, size = 10)
    private val newer = DriveBackupInfo("new", "new.json", timestamp = 2_000, size = 10)

    private val viewModel by lazy {
        SettingsViewModel(
            backupDataUseCase,
            restoreDataUseCase,
            backupRepository,
            signOutUseCase,
            deleteAllUserDataUseCase,
            authRepository,
            currencyRepository,
            userPreferences
        )
    }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        every { backupRepository.observeLastBackupTimestamp() } returns flowOf(null)
        every { userPreferences.themeMode } returns flowOf(ThemeMode.DARK)
        every { userPreferences.appLockEnabled } returns flowOf(false)
        every { currencyRepository.getDefaultCurrency() } returns
            flowOf(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        every { authRepository.getCurrentUser() } returns user
        coEvery { backupRepository.listDriveBackups() } returns Result.success(listOf(older, newer))
    }

    @Test
    fun `it shows the account, and keeps showing it while signing out`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        assertThat(state.isGuest).isFalse()
        assertThat(state.accountEmail).isEqualTo("alex@example.com")
        assertThat(state.themeMode).isEqualTo(ThemeMode.DARK)
        assertThat(state.defaultCurrency).isEqualTo("USD")

        user.value = null
        advanceUntilIdle()
        assertThat(state.accountEmail).isEqualTo("alex@example.com")
    }

    @Test
    fun `backups are listed newest first`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        viewModel.loadAvailableBackups()
        advanceUntilIdle()

        assertThat(state.availableBackups).containsExactly(newer, older).inOrder()
    }

    @Test
    fun `a second tap does not start a second backup`() = runTest(testDispatcher) {
        coEvery { backupDataUseCase() } returns Result.success("id")
        viewModel
        advanceUntilIdle()
        viewModel.createBackup()
        viewModel.createBackup()
        advanceUntilIdle()

        coVerify(exactly = 1) { backupDataUseCase() }
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_created))
    }

    @Test
    fun `failures are explained without exception text`() = runTest(testDispatcher) {
        coEvery { restoreDataUseCase("old") } returns Result.failure(IllegalStateException("secret detail"))
        coEvery { signOutUseCase() } returns Result.failure(IllegalStateException("secret detail"))
        coEvery { deleteAllUserDataUseCase(true) } returns Result.failure(UnknownHostException("host"))
        viewModel
        advanceUntilIdle()

        viewModel.restoreBackup("old")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.restore_failed))

        viewModel.signOut()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.sign_out_failed))
        assertThat(state.isSignedOut).isFalse()

        viewModel.deleteAllData(true)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_network))
        assertThat(state.isDeletingData).isFalse()
        assertThat(state.isSignedOut).isFalse()
    }

    @Test
    fun `deleting everything ends the session`() = runTest(testDispatcher) {
        coEvery { deleteAllUserDataUseCase(false) } returns Result.success(Unit)
        viewModel
        advanceUntilIdle()
        viewModel.deleteAllData(false)
        advanceUntilIdle()

        assertThat(state.isSignedOut).isTrue()
    }
}
