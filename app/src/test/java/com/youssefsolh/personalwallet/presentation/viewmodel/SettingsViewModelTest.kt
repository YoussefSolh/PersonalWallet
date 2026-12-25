package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.ChosenFolder
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupRecord
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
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
import java.io.IOException
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val watch: BackupWatch = mockk()
    private val folder: BackupFolder = mockk()
    private val deleteAllUserDataUseCase: DeleteAllUserDataUseCase = mockk()
    private val driveAccount: DriveAccount = mockk()
    private val currencyRepository: CurrencyRepository = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)

    private val address = MutableStateFlow<String?>(null)
    private val health = MutableStateFlow(BackupHealth())
    private val places = MutableStateFlow(listOf(BackupRecord(BackupPlace.FILE)))
    private val chosen = MutableStateFlow<ChosenFolder?>(null)

    private val viewModel by lazy {
        SettingsViewModel(
            watch,
            folder,
            deleteAllUserDataUseCase,
            driveAccount,
            currencyRepository,
            userPreferences
        )
    }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        every { watch.health() } returns health
        every { watch.places() } returns places
        every { folder.chosen } returns chosen
        every { userPreferences.themeMode } returns flowOf(ThemeMode.DARK)
        every { userPreferences.appLockEnabled } returns flowOf(false)
        every { currencyRepository.getDefaultCurrency() } returns
            flowOf(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        every { driveAccount.address } returns address
    }

    @Test
    fun `it shows what is set, and whether a Drive is connected`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        assertThat(state.themeMode).isEqualTo(ThemeMode.DARK)
        assertThat(state.defaultCurrency).isEqualTo("USD")
        assertThat(state.isDriveConnected).isFalse()

        address.value = "alex@example.com"
        advanceUntilIdle()
        assertThat(state.isDriveConnected).isTrue()
    }

    @Test
    fun `the newest backup counts wherever it is, and a failure in any place is mentioned`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        assertThat(state.lastBackupTimestamp).isNull()
        assertThat(state.autoBackupFailed).isFalse()

        health.value = BackupHealth(newest = BackupRecord(BackupPlace.FILE, madeAt = 5L))
        // Failed long ago, and switched off since
        places.value = listOf(BackupRecord(BackupPlace.DRIVE, everyDays = null, hasFailed = true))
        advanceUntilIdle()
        assertThat(state.lastBackupTimestamp).isEqualTo(5L)
        assertThat(state.autoBackupFailed).isFalse()

        places.value += BackupRecord(BackupPlace.FOLDER, everyDays = 1, hasFailed = true)
        advanceUntilIdle()
        assertThat(state.autoBackupFailed).isTrue()
    }

    @Test
    fun `who deletes everything learns that the backups in the folder stay`() = runTest(testDispatcher) {
        chosen.value = ChosenFolder(mockk(), "Backups", isOnThisPhone = false)
        viewModel
        advanceUntilIdle()
        assertThat(state.backupFolder).isEqualTo("Backups")
        chosen.value = null
        advanceUntilIdle()
        assertThat(state.backupFolder).isNull()
    }

    @Test
    fun `a setting that can not be saved says so`() = runTest(testDispatcher) {
        coEvery { userPreferences.setThemeMode(any()) } throws IOException("No space left on device")
        coEvery { userPreferences.setAppLockEnabled(any()) } throws IOException("No space left on device")
        for (change in listOf({ viewModel.setThemeMode(ThemeMode.LIGHT) }, { viewModel.setAppLockEnabled(true) })) {
            change()
            advanceUntilIdle()
            assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_storage_full))
            viewModel.clearMessage()
        }
    }

    @Test
    fun `failures are explained without exception text`() = runTest(testDispatcher) {
        coEvery { deleteAllUserDataUseCase(true) } returns Result.failure(UnknownHostException("host"))
        coEvery { deleteAllUserDataUseCase(false) } returns Result.failure(IllegalStateException("secret detail"))
        viewModel
        advanceUntilIdle()

        viewModel.deleteAllData(true)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_network))
        assertThat(state.isDeletingData).isFalse()
        assertThat(state.deletion).isNull()

        viewModel.deleteAllData(false)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.delete_data_failed))
    }

    @Test
    fun `when everything is deleted the app starts from the beginning, and only once`() = runTest(testDispatcher) {
        coEvery { deleteAllUserDataUseCase(false) } returns Result.success(true)
        viewModel
        advanceUntilIdle()
        viewModel.deleteAllData(false)
        viewModel.deleteAllData(false)
        advanceUntilIdle()
        assertThat(state.deletion).isEqualTo(DataDeletion.DONE)

        viewModel.deleteAllData(false)
        advanceUntilIdle()
        coVerify(exactly = 1) { deleteAllUserDataUseCase(false) }
    }

    @Test
    fun `a permission that is left in the Google account is mentioned first`() = runTest(testDispatcher) {
        coEvery { deleteAllUserDataUseCase(true) } returns Result.success(false)
        viewModel
        advanceUntilIdle()
        viewModel.deleteAllData(true)
        advanceUntilIdle()
        assertThat(state.deletion).isEqualTo(DataDeletion.DONE_BUT_PERMISSION_LEFT)
    }
}
