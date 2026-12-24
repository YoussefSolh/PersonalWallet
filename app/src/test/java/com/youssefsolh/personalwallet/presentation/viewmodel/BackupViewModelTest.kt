package com.youssefsolh.personalwallet.presentation.viewmodel

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.DriveBackupTarget
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.BackupDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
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
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val backupRepository: BackupRepository = mockk()
    private val backupDataUseCase: BackupDataUseCase = mockk()
    private val restoreDataUseCase: RestoreDataUseCase = mockk()
    private val backupFiles: BackupFiles = mockk()
    private val drive: DriveConnection = mockk()
    private val scheduler: AutoBackupScheduler = mockk(relaxed = true)
    private val owner: DataOwner = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)
    private val autoBackup = MutableStateFlow(AutoBackupSettings())
    private val photos: AttachmentRepository = mockk()
    private val recordsWithPhotos = MutableStateFlow(emptySet<String>())
    private val address = MutableStateFlow<String?>(ALEX)

    private val older = DriveBackupInfo("old", "old.json", timestamp = 1_000, size = 10)
    private val newer = DriveBackupInfo("new", "new.json", timestamp = 2_000, size = 10)
    private val file: Uri = mockk()
    private val backup = BackupData(emptyList(), emptyList(), emptyList(), timestamp = 7L)
    private val other = OtherAccount("google-2", walletCount = 3, lastChange = 5L)

    private val viewModel by lazy {
        BackupViewModel(
            backupRepository, backupDataUseCase, restoreDataUseCase, backupFiles, drive, scheduler, owner, userPreferences, photos
        )
    }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { backupRepository.observeLastBackupTimestamp() } returns flowOf(null)
        every { backupRepository.observeUndoableRestore() } returns flowOf(null)
        coEvery { backupRepository.otherAccounts() } returns emptyList()
        coEvery { backupRepository.listDriveBackups() } returns Result.success(listOf(older, newer))
        coEvery { owner.id() } returns "u"
        every { drive.address } returns address
        every { userPreferences.autoBackup("u") } returns autoBackup
        every { photos.observeRecordsWithPhotos() } returns recordsWithPhotos
        coEvery { photos.countMissing() } returns 0
        coEvery { backupFiles.restore(any(), any(), any()) } coAnswers {
            thirdArg<suspend (BackupData) -> Result<Unit>>()(secondArg())
        }
        coEvery { scheduler.change(DriveBackupTarget.NAME, any()) } answers {
            autoBackup.value = secondArg<(AutoBackupSettings) -> AutoBackupSettings>()(autoBackup.value)
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun failure(error: DomainError) = Result.failure<List<DriveBackupInfo>>(DomainException(error))

    @Test
    fun `Drive backups are listed newest first`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        assertThat(state.driveAccount).isEqualTo(ALEX)
        assertThat(state.backups).containsExactly(newer, older).inOrder()
    }

    @Test
    fun `without a connected Drive files work, and Google hears nothing`() = runTest(testDispatcher) {
        address.value = null
        coEvery { backupRepository.createBackup() } returns Result.success(backup)
        coEvery { backupFiles.write(file, backup) } returns Result.success(Unit)
        viewModel.saveToFile(file)
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_file_saved))
        assertThat(state.driveAccount).isNull()
        coVerify(exactly = 0) { backupRepository.listDriveBackups() }
        coVerify(exactly = 0) { drive.connect() }
    }

    @Test
    fun `connecting opens Google's screen once and lists the backups afterwards`() = runTest(testDispatcher) {
        address.value = null
        val screen: PendingIntent = mockk()
        val answer: Intent = mockk()
        coEvery { drive.connect() } returns screen
        coEvery { drive.onAnswered(answer) } answers { address.value = ALEX; true }

        viewModel.connectDrive()
        advanceUntilIdle()
        assertThat(state.googleScreen).isSameInstanceAs(screen)
        assertThat(state.message).isNull()
        viewModel.onGoogleScreenOpened()
        assertThat(state.googleScreen).isNull()

        viewModel.onGoogleAnswered(answer)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.drive_connected))
        assertThat(state.driveAccount).isEqualTo(ALEX)
        assertThat(state.backups).containsExactly(newer, older).inOrder()
        // An automatic backup that failed meanwhile is made up for
        coVerify(exactly = 1) { scheduler.catchUp(DriveBackupTarget.NAME) }
    }

    @Test
    fun `closing Google's screen is not an error`() = runTest(testDispatcher) {
        address.value = null
        coEvery { drive.onAnswered(null) } returns false
        viewModel.onGoogleAnswered(null)
        advanceUntilIdle()

        assertThat(state.message).isNull()
        assertThat(state.driveAccount).isNull()
        assertThat(state.job).isNull()
    }

    @Test
    fun `when Google wants to be asked again the screen offers it, and that repairs it`() = runTest(testDispatcher) {
        coEvery { backupRepository.listDriveBackups() } returns failure(DomainError.DRIVE_PERMISSION_NEEDED)
        viewModel
        advanceUntilIdle()
        assertThat(state.needsPermission).isTrue()

        coEvery { backupRepository.listDriveBackups() } returns Result.success(listOf(newer))
        // Allowed again meanwhile, so there is nothing to ask
        coEvery { drive.connect() } returns null
        viewModel.connectDrive()
        advanceUntilIdle()
        assertThat(state.needsPermission).isFalse()
        assertThat(state.backups).containsExactly(newer)
    }

    @Test
    fun `a backup that fails for want of permission says so too`() = runTest(testDispatcher) {
        coEvery { backupDataUseCase() } returns Result.failure(DomainException(DomainError.DRIVE_PERMISSION_NEEDED))
        viewModel
        advanceUntilIdle()
        viewModel.backUpToDrive()
        advanceUntilIdle()

        assertThat(state.needsPermission).isTrue()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_drive_permission))
    }

    @Test
    fun `disconnecting ends automatic backups and forgets the list`() = runTest(testDispatcher) {
        autoBackup.value = AutoBackupSettings(AutoBackupInterval.DAILY, wifiOnly = false, lastFailed = true)
        coEvery { drive.disconnect() } answers { address.value = null }
        viewModel
        advanceUntilIdle()
        viewModel.disconnectDrive()
        advanceUntilIdle()

        assertThat(state.driveAccount).isNull()
        assertThat(state.backups).isEmpty()
        assertThat(state.autoBackup).isEqualTo(AutoBackupSettings(AutoBackupInterval.OFF, wifiOnly = false, lastFailed = false))
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.drive_disconnected))
    }

    @Test
    fun `a second tap does not start a second backup`() = runTest(testDispatcher) {
        coEvery { backupDataUseCase() } returns Result.success("id")
        viewModel.backUpToDrive()
        viewModel.backUpToDrive()
        advanceUntilIdle()

        coVerify(exactly = 1) { backupDataUseCase() }
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_created))
        assertThat(state.job).isNull()
    }

    @Test
    fun `a picked file is restored only after a yes`() = runTest(testDispatcher) {
        val wallet = Wallet(id = "w", name = "Pocket", balance = BigDecimal.ONE)
        val backup = backup.copy(wallets = listOf(wallet, wallet.copy(id = "g", name = "Holiday", kind = WalletKind.SAVINGS)))
        coEvery { backupFiles.read(file) } returns Result.success(backup)
        coEvery { backupRepository.restoreBackup(backup) } returns Result.success(Unit)
        viewModel.openFile(file)
        advanceUntilIdle()
        // A savings goal is not a wallet to the user
        assertThat(state.pickedFile).isEqualTo(PickedBackup(7L, walletCount = 1, transactionCount = 0))

        viewModel.onPickedFileAnswered(false)
        advanceUntilIdle()
        assertThat(state.pickedFile).isNull()
        coVerify(exactly = 0) { backupRepository.restoreBackup(any()) }

        viewModel.openFile(file)
        advanceUntilIdle()
        viewModel.onPickedFileAnswered(true)
        advanceUntilIdle()
        coVerify(exactly = 1) { backupRepository.restoreBackup(backup) }
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.restore_done))
    }

    @Test
    fun `where there is no data yet a file is restored right away, with its photos`() = runTest(testDispatcher) {
        coEvery { backupFiles.read(file) } returns Result.success(backup)
        coEvery { backupRepository.restoreBackup(backup) } returns Result.success(Unit)
        viewModel.restoreFromFile(file)
        advanceUntilIdle()
        assertThat(state.isRestored).isTrue()
        assertThat(state.missingPhotos).isEqualTo(0)
        assertThat(state.pickedFile).isNull()
        // This is what reads the photos from the file
        coVerify(exactly = 1) { backupFiles.restore(file, backup, any()) }
    }

    @Test
    fun `the question names the photos, and afterwards the missing ones are counted`() = runTest(testDispatcher) {
        val photo = Attachment("a", "t", "name", "key", "sum", 1L)
        val withPhotos = backup.copy(attachments = listOf(photo, photo.copy(id = "b")))
        coEvery { backupFiles.read(file) } returns Result.success(withPhotos)
        coEvery { backupRepository.restoreBackup(withPhotos) } returns Result.success(Unit)
        coEvery { photos.countMissing() } returns 1

        viewModel.openFile(file)
        advanceUntilIdle()
        assertThat(state.pickedFile).isEqualTo(PickedBackup(7L, 0, 0, photoCount = 2))
        viewModel.onPickedFileAnswered(true)
        advanceUntilIdle()

        coVerify(exactly = 1) { backupFiles.restore(file, withPhotos, any()) }
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.restore_done_photos_missing, listOf(1)))
        assertThat(state.missingPhotos).isEqualTo(1)
    }

    @Test
    fun `photos that are not in the saved file are counted, too`() = runTest(testDispatcher) {
        recordsWithPhotos.value = setOf("t")
        coEvery { backupRepository.createBackup() } returns Result.success(backup)
        coEvery { backupFiles.write(file, backup) } returns Result.success(Unit)
        coEvery { photos.countMissing() } returns 3
        viewModel.saveToFile(file)
        advanceUntilIdle()

        assertThat(state.hasPhotos).isTrue()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_file_saved_photos_missing, listOf(3)))
    }

    @Test
    fun `a file that is something else is refused in plain words`() = runTest(testDispatcher) {
        coEvery { backupFiles.read(file) } returns Result.failure(DomainException(DomainError.NOT_A_BACKUP_FILE))
        viewModel.openFile(file)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_not_a_backup_file))
        assertThat(state.pickedFile).isNull()

        viewModel.clearMessage()
        viewModel.restoreFromFile(file)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_not_a_backup_file))
        assertThat(state.isRestored).isFalse()
    }

    @Test
    fun `a change to automatic backups is stored and scheduled`() = runTest(testDispatcher) {
        autoBackup.value = AutoBackupSettings(lastFailed = true)
        viewModel.setAutoBackupInterval(AutoBackupInterval.WEEKLY)
        viewModel.setAutoBackupWifiOnly(false)
        advanceUntilIdle()

        assertThat(state.autoBackup).isEqualTo(AutoBackupSettings(AutoBackupInterval.WEEKLY, wifiOnly = false, lastFailed = false))
        coVerify(exactly = 2) { scheduler.change(DriveBackupTarget.NAME, any()) }
    }

    @Test
    fun `restoring from Drive, undoing it and deleting a backup`() = runTest(testDispatcher) {
        coEvery { restoreDataUseCase("new") } returns Result.success(Unit)
        coEvery { backupRepository.undoRestore() } returns Result.success(Unit)
        coEvery { backupRepository.deleteDriveBackup("old") } returns Result.success(Unit)
        viewModel
        advanceUntilIdle()

        viewModel.restoreFromDrive("new")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.restore_done))

        viewModel.undoRestore()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.restore_undone))

        viewModel.deleteDriveBackup("old")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_deleted))
        assertThat(state.backups).containsExactly(newer)
    }

    @Test
    fun `data of another account can be saved to a file and deleted`() = runTest(testDispatcher) {
        coEvery { backupRepository.otherAccounts() } returns listOf(other)
        coEvery { backupRepository.createBackupOf("google-2") } returns Result.success(backup)
        coEvery { backupFiles.write(file, backup) } returns Result.success(Unit)
        viewModel
        advanceUntilIdle()
        assertThat(state.otherAccounts).containsExactly(other)

        viewModel.saveOtherToFile(file, "google-2")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_file_saved))
        assertThat(state.otherAccounts).containsExactly(other)

        coEvery { backupRepository.deleteDataOf("google-2") } answers {
            coEvery { backupRepository.otherAccounts() } returns emptyList()
            Result.success(Unit)
        }
        viewModel.deleteOtherData("google-2")
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.other_data_deleted))
        assertThat(state.otherAccounts).isEmpty()
    }

    private companion object {
        const val ALEX = "alex@example.com"
    }
}
