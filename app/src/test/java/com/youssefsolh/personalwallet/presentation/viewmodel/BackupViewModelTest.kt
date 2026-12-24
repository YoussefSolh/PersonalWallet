package com.youssefsolh.personalwallet.presentation.viewmodel

import android.content.Intent
import android.net.Uri
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.BackupDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
class BackupViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val backupRepository: BackupRepository = mockk()
    private val backupDataUseCase: BackupDataUseCase = mockk()
    private val restoreDataUseCase: RestoreDataUseCase = mockk()
    private val backupFiles: BackupFiles = mockk()
    private val scheduler: AutoBackupScheduler = mockk(relaxed = true)
    private val authRepository: AuthRepository = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)
    private val autoBackup = MutableStateFlow(AutoBackupSettings())
    private val photos: AttachmentRepository = mockk()
    private val recordsWithPhotos = MutableStateFlow(emptySet<String>())

    private val older = DriveBackupInfo("old", "old.json", timestamp = 1_000, size = 10)
    private val newer = DriveBackupInfo("new", "new.json", timestamp = 2_000, size = 10)
    private val file: Uri = mockk()
    private val backup = BackupData(emptyList(), emptyList(), emptyList(), timestamp = 7L)

    private val viewModel by lazy {
        BackupViewModel(
            backupRepository, backupDataUseCase, restoreDataUseCase, backupFiles, scheduler, authRepository, userPreferences, photos
        )
    }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { backupRepository.observeLastBackupTimestamp() } returns flowOf(null)
        every { backupRepository.observeUndoableRestore() } returns flowOf(null)
        every { userPreferences.autoBackup("u") } returns autoBackup
        coEvery { userPreferences.setAutoBackup("u", any()) } answers { autoBackup.value = secondArg() }
        signIn(guest = false)
        coEvery { backupRepository.listDriveBackups() } returns Result.success(listOf(older, newer))
        every { photos.observeRecordsWithPhotos() } returns recordsWithPhotos
        coEvery { photos.countMissing() } returns 0
        coEvery { backupFiles.restore(any(), any(), any()) } coAnswers {
            thirdArg<suspend (BackupData) -> Result<Unit>>()(secondArg())
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun signIn(guest: Boolean) {
        every { authRepository.getCurrentUser() } returns
            flowOf(User(id = "u", email = "alex@example.com", displayName = "Alex", isGuest = guest))
    }

    @Test
    fun `Drive backups are listed newest first`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        assertThat(state.backups).containsExactly(newer, older).inOrder()
    }

    @Test
    fun `a guest can save and open files, and Drive is left alone`() = runTest(testDispatcher) {
        signIn(guest = true)
        coEvery { backupRepository.createBackup() } returns Result.success(backup)
        coEvery { backupFiles.write(file, backup) } returns Result.success(Unit)
        viewModel.saveToFile(file)
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_file_saved))
        coVerify(exactly = 0) { backupRepository.listDriveBackups() }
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
    fun `when Drive wants permission the screen gets Google's request for it`() = runTest(testDispatcher) {
        val request: Intent = mockk()
        val error: UserRecoverableAuthIOException = mockk(relaxed = true) {
            every { intent } returns request
            every { cause } returns null
        }
        coEvery { backupRepository.listDriveBackups() } returns Result.failure(error)
        viewModel
        advanceUntilIdle()
        assertThat(state.permissionRequest).isEqualTo(request)

        coEvery { backupRepository.listDriveBackups() } returns Result.success(listOf(newer))
        viewModel.loadDriveBackups()
        advanceUntilIdle()
        assertThat(state.permissionRequest).isNull()
        assertThat(state.backups).containsExactly(newer)
    }

    @Test
    fun `a picked file is restored only after a yes`() = runTest(testDispatcher) {
        coEvery { backupFiles.read(file) } returns Result.success(backup)
        coEvery { backupRepository.restoreBackup(backup) } returns Result.success(Unit)
        viewModel.openFile(file)
        advanceUntilIdle()
        assertThat(state.pickedFile).isEqualTo(PickedBackup(7L, 0, 0))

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
    }

    @Test
    fun `a change to automatic backups is stored and scheduled`() = runTest(testDispatcher) {
        autoBackup.value = AutoBackupSettings(lastFailed = true)
        viewModel.setAutoBackupInterval(AutoBackupInterval.WEEKLY)
        advanceUntilIdle()

        val expected = AutoBackupSettings(AutoBackupInterval.WEEKLY, wifiOnly = true, lastFailed = false)
        assertThat(state.autoBackup).isEqualTo(expected)
        verify { scheduler.apply(expected) }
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
}
