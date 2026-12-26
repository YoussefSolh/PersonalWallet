package com.youssefsolh.personalwallet.presentation.viewmodel

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.BackupKeeper
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.backup.BackupRestorer
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.DriveBackupTarget
import com.youssefsolh.personalwallet.data.backup.FolderBackupTarget
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.ChosenFolder
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveStorage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupFlaw
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.model.RecordKind
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.Deregisterable
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.registerInstanceFactory
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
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
    private val keeper: BackupKeeper = mockk()
    private val watch: BackupWatch = mockk()
    private val records = BackupRecords(MemorySettings())
    private val restorer: BackupRestorer = mockk()
    private val photoReturn: PhotoReturn = mockk(relaxUnitFun = true)
    private val backupFiles: BackupFiles = mockk()
    private val lock: BackupLock = mockk()
    private val folder: BackupFolder = mockk()
    private val drive: DriveConnection = mockk()
    private val driveStorage: DriveStorage = mockk()
    private val folderStorage: FolderStorage = mockk()
    private val scheduler: AutoBackupScheduler = mockk(relaxUnitFun = true)
    private val owner: DataOwner = mockk()
    private val userPreferences: UserPreferences = mockk(relaxed = true)
    private val attachmentRepository: AttachmentRepository = mockk()
    private val traffic = BackupTraffic()

    /** What was said on another screen, because this one was closed. */
    private val toldLater = mutableListOf<UiText>()
    private val afterClosing = AfterClosing(CoroutineScope(SupervisorJob() + testDispatcher), tell = { toldLater += it })

    /** By the name of the target, which is also the id its settings have here. */
    private val automatic = MutableStateFlow(mapOf("u" to AutoBackupSettings(), FolderStorage.RECORD_ID to AutoBackupSettings()))
    private val address = MutableStateFlow<String?>(null)
    private val chosen = MutableStateFlow<ChosenFolder?>(null)
    private val health = MutableStateFlow(BackupHealth(warning = BackupWarning.None))
    private val photosBack = MutableStateFlow(PhotoReturn.State())

    private val file: Uri = mockk()
    private val picked: Uri = mockk()
    private val backup = BackupData(emptyList(), emptyList(), emptyList(), timestamp = 7L)
    private val other = OtherAccount("google-2", walletCount = 3, lastChange = 5L)

    private val viewModel by lazy {
        BackupViewModel(
            backupRepository, keeper, watch, records, restorer, photoReturn, backupFiles, lock, folder, drive, driveStorage,
            scheduler, owner, userPreferences, attachmentRepository, traffic, afterClosing
        )
    }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { backupRepository.observeFlaws() } returns flowOf(emptyList())
        every { backupRepository.observeUndoableRestore() } returns flowOf(null)
        coEvery { backupRepository.otherAccounts() } returns emptyList()
        coEvery { backupRepository.createBackup() } returns Result.success(backup)
        every { watch.health() } returns health
        every { photoReturn.state } returns photosBack
        every { lock.isOn } returns flowOf(false)
        every { attachmentRepository.observeRecordsWithPhotos() } returns flowOf(emptySet())
        coEvery { attachmentRepository.countMissing() } returns 0
        coEvery { owner.id() } returns "u"
        every { drive.address } returns address
        every { folder.chosen } returns chosen
        coEvery { folder.storage() } returns folderStorage
        coEvery { folderStorage.recordId() } returns FolderStorage.RECORD_ID
        coEvery { driveStorage.recordId() } returns "u"
        coEvery { keeper.look(any()) } returns Result.success(emptyList())
        coEvery { keeper.save(any(), backup) } returns saved(isNew = true)
        every { userPreferences.isAutoBackupHeld() } returns false
        every { userPreferences.autoBackup(any()) } answers { automatic.map { it.getValue(firstArg()) } }
        // Left to itself, MockK can fail to make one for any(), depending on which tests ran before in the same process
        changes = registerInstanceFactory<(AutoBackupSettings) -> AutoBackupSettings> { { it } }
        coEvery { scheduler.change(any(), any()) } answers {
            val id = if (firstArg<String>() == DriveBackupTarget.NAME) "u" else FolderStorage.RECORD_ID
            automatic.value += id to secondArg<(AutoBackupSettings) -> AutoBackupSettings>()(automatic.value.getValue(id))
        }
    }

    private var changes: Deregisterable? = null

    @After
    fun tearDown() {
        changes?.deregister()
        Dispatchers.resetMain()
    }

    private fun saved(isNew: Boolean) = Result.success(BackupKeeper.Saved(mockk(), isNew))
    private fun <T> failure(error: DomainError) = Result.failure<T>(DomainException(error))

    /** The user has chosen a folder some time ago. */
    private fun useFolder() {
        chosen.value = ChosenFolder(picked, "Backups", isOnThisPhone = false)
        automatic.value += FolderStorage.RECORD_ID to AutoBackupSettings(AutoBackupInterval.DAILY)
    }

    // At a glance

    @Test
    fun `the screen begins with whether the data is safe`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        assertThat(state.health?.warning).isEqualTo(BackupWarning.None)
        health.value = BackupHealth()
        advanceUntilIdle()
        assertThat(state.health?.warning).isNull()
        coVerify(exactly = 0) { keeper.look(any()) }
    }

    @Test
    fun `what is wrong with a place is shown when the screen opens, before a backup fails`() = runTest(testDispatcher) {
        useFolder()
        address.value = ALEX
        coEvery { keeper.look(folderStorage) } returns failure(DomainError.FOLDER_GONE)
        coEvery { keeper.look(driveStorage) } returns failure(DomainError.DRIVE_PERMISSION_NEEDED)
        viewModel
        advanceUntilIdle()

        assertThat(state.folder.shownProblem).isEqualTo(PlaceProblem(UiText.Resource(R.string.error_folder_gone), DomainError.FOLDER_GONE))
        assertThat(state.needsPermission).isTrue()
    }

    @Test
    fun `without a look the reason of the last automatic backup is shown`() {
        val failed = AutoBackupSettings(AutoBackupInterval.DAILY, lastFailed = true)
        assertThat(PlaceUiState(failed.copy(problem = DomainError.FOLDER_FULL)).shownProblem)
            .isEqualTo(PlaceProblem(UiText.Resource(R.string.error_folder_full), DomainError.FOLDER_FULL))
        assertThat(PlaceUiState(failed).shownProblem).isEqualTo(PlaceProblem(UiText.Resource(R.string.backup_auto_failed)))
        assertThat(PlaceUiState().shownProblem).isNull()
    }

    // A folder

    @Test
    fun `choosing a folder starts daily backups, and the first one is made at once`() = runTest(testDispatcher) {
        coEvery { folder.choose(picked) } coAnswers { ChosenFolder(picked, "Backups", isOnThisPhone = false).also { chosen.value = it } }
        viewModel.chooseFolder(picked)
        advanceUntilIdle()

        assertThat(state.chosenFolder?.name).isEqualTo("Backups")
        assertThat(state.folder.settings.interval).isEqualTo(AutoBackupInterval.DAILY)
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_created))
        coVerify(exactly = 1) { keeper.save(folderStorage, backup) }
    }

    @Test
    fun `another folder keeps the pace, and an earlier failure is over`() = runTest(testDispatcher) {
        useFolder()
        automatic.value += FolderStorage.RECORD_ID to
            AutoBackupSettings(AutoBackupInterval.MONTHLY, lastFailed = true, problem = DomainError.FOLDER_GONE)
        coEvery { folder.choose(picked) } returns chosen.value!!
        viewModel.chooseFolder(picked)
        advanceUntilIdle()
        assertThat(state.folder.settings).isEqualTo(AutoBackupSettings(AutoBackupInterval.MONTHLY))
        assertThat(state.folder.shownProblem).isNull()
    }

    @Test
    fun `a folder that can't be used is refused in plain words, and nothing is switched on`() = runTest(testDispatcher) {
        coEvery { folder.choose(picked) } throws DomainException(DomainError.FOLDER_NOT_USABLE)
        viewModel.chooseFolder(picked)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_folder_not_usable))
        assertThat(state.folder.settings.interval).isEqualTo(AutoBackupInterval.OFF)
        coVerify(exactly = 0) { keeper.save(any(), any()) }
    }

    @Test
    fun `after data was lost, choosing a folder makes no backup that could push out a good one`() = runTest(testDispatcher) {
        every { userPreferences.isAutoBackupHeld() } returns true
        coEvery { folder.choose(picked) } returns ChosenFolder(picked, "Backups", isOnThisPhone = false)
        viewModel.chooseFolder(picked)
        advanceUntilIdle()
        assertThat(state.isAutoBackupHeld).isTrue()
        coVerify(exactly = 0) { keeper.save(any(), any()) }
        // But it is looked at, because the good ones may be in there
        coVerify(exactly = 1) { keeper.look(folderStorage) }

        // The user asks for it
        viewModel.backUpToFolder()
        advanceUntilIdle()
        coVerify(exactly = 1) { keeper.save(folderStorage, backup) }
    }

    @Test
    fun `when nothing has changed the user is told that everything is there`() = runTest(testDispatcher) {
        useFolder()
        coEvery { keeper.save(folderStorage, backup) } returns saved(isNew = false)
        viewModel.backUpToFolder()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_nothing_new))
    }

    @Test
    fun `photos follow a backup by hand in the background`() = runTest(testDispatcher) {
        useFolder()
        coEvery { keeper.save(folderStorage, backup) } returns saved(isNew = false)
        viewModel.backUpToFolder()
        advanceUntilIdle()
        coVerify(exactly = 0) { scheduler.copyPhotosSoon(any()) }

        // Nothing new, but the photos of the one before have been interrupted
        coEvery { keeper.save(folderStorage, backup) } coAnswers {
            records.notePhotosToCome(FolderStorage.RECORD_ID, 12)
            saved(isNew = false)
        }
        viewModel.backUpToFolder()
        advanceUntilIdle()
        coVerify(exactly = 1) { scheduler.copyPhotosSoon(FolderBackupTarget.NAME) }
        assertThat(state.folder.times.photosToCome).isEqualTo(12)
    }

    @Test
    fun `after a new backup by hand photos are looked after in any case, because some may not be needed any more`() = runTest(testDispatcher) {
        useFolder()
        viewModel.backUpToFolder()
        advanceUntilIdle()
        coVerify(exactly = 1) { scheduler.copyPhotosSoon(FolderBackupTarget.NAME) }
    }

    @Test
    fun `a backup by hand that fails says why, and so does its place until it works again`() = runTest(testDispatcher) {
        useFolder()
        coEvery { keeper.save(folderStorage, backup) } returns failure(DomainError.FOLDER_FULL)
        viewModel.backUpToFolder()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_folder_full))
        assertThat(state.folder.shownProblem?.reason).isEqualTo(DomainError.FOLDER_FULL)

        coEvery { keeper.save(folderStorage, backup) } returns saved(isNew = true)
        viewModel.backUpToFolder()
        advanceUntilIdle()
        assertThat(state.folder.shownProblem).isNull()
        coVerify { userPreferences.setAutoBackupFailed(FolderStorage.RECORD_ID, false) }
    }

    @Test
    fun `when the data can't be read nothing goes anywhere`() = runTest(testDispatcher) {
        useFolder()
        coEvery { backupRepository.createBackup() } returns Result.failure(IllegalStateException("secret detail"))
        viewModel.backUpToFolder()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_failed))
        coVerify(exactly = 0) { keeper.save(any(), any()) }
    }

    @Test
    fun `to stop using a folder ends its backups first`() = runTest(testDispatcher) {
        useFolder()
        coEvery { folder.forget() } coAnswers { chosen.value = null }
        viewModel.stopFolder()
        advanceUntilIdle()
        assertThat(state.chosenFolder).isNull()
        assertThat(state.folder.settings.interval).isEqualTo(AutoBackupInterval.OFF)
        coVerifyOrder {
            scheduler.change(FolderBackupTarget.NAME, any())
            folder.forget()
        }
    }

    @Test
    fun `a setting that can't be kept says so, and does not close the app`() = runTest(testDispatcher) {
        coEvery { scheduler.change(any(), any()) } throws IOException("The settings could not be renamed")
        viewModel.setFolderInterval(AutoBackupInterval.WEEKLY)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.reminders_save_failed))
    }

    // Google Drive

    @Test
    fun `without a connected Drive files work, and Google hears nothing`() = runTest(testDispatcher) {
        coEvery { backupFiles.write(file, backup) } returns Result.success(Unit)
        viewModel.saveToFile(file)
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_file_saved))
        assertThat(state.driveAccount).isNull()
        coVerify(exactly = 0) { keeper.look(any()) }
        coVerify(exactly = 0) { drive.connect() }
    }

    @Test
    fun `connecting opens Google's screen once and looks at the backups afterwards`() = runTest(testDispatcher) {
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
        coVerify(exactly = 1) { keeper.look(driveStorage) }
        // An automatic backup that failed meanwhile is made up for
        coVerify(exactly = 1) { scheduler.catchUp(DriveBackupTarget.NAME) }
    }

    @Test
    fun `closing Google's screen is not an error`() = runTest(testDispatcher) {
        coEvery { drive.onAnswered(null) } returns false
        viewModel.onGoogleAnswered(null)
        advanceUntilIdle()

        assertThat(state.message).isNull()
        assertThat(state.driveAccount).isNull()
        assertThat(state.job).isNull()
    }

    @Test
    fun `when Google wants to be asked again the screen offers it, and that repairs it`() = runTest(testDispatcher) {
        address.value = ALEX
        coEvery { keeper.look(driveStorage) } returns failure(DomainError.DRIVE_PERMISSION_NEEDED)
        viewModel
        advanceUntilIdle()
        assertThat(state.needsPermission).isTrue()

        coEvery { keeper.look(driveStorage) } returns Result.success(emptyList())
        // Allowed again meanwhile, so there is nothing to ask
        coEvery { drive.connect() } returns null
        viewModel.connectDrive()
        advanceUntilIdle()
        assertThat(state.needsPermission).isFalse()
        assertThat(state.drive.shownProblem).isNull()
    }

    @Test
    fun `a backup that fails for want of permission says so too`() = runTest(testDispatcher) {
        address.value = ALEX
        coEvery { keeper.save(driveStorage, backup) } returns failure(DomainError.DRIVE_PERMISSION_NEEDED)
        viewModel
        advanceUntilIdle()
        viewModel.backUpToDrive()
        advanceUntilIdle()

        assertThat(state.needsPermission).isTrue()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_drive_permission))
    }

    @Test
    fun `disconnecting ends automatic backups`() = runTest(testDispatcher) {
        address.value = ALEX
        automatic.value += "u" to AutoBackupSettings(AutoBackupInterval.DAILY, wifiOnly = false, lastFailed = true, problem = DomainError.DRIVE_FULL)
        coEvery { drive.disconnect() } answers { address.value = null }
        viewModel
        advanceUntilIdle()
        viewModel.disconnectDrive()
        advanceUntilIdle()

        assertThat(state.driveAccount).isNull()
        assertThat(state.drive.settings).isEqualTo(AutoBackupSettings(AutoBackupInterval.OFF, wifiOnly = false))
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.drive_disconnected))
    }

    @Test
    fun `a second tap does not start a second backup`() = runTest(testDispatcher) {
        viewModel.backUpToDrive()
        viewModel.backUpToDrive()
        advanceUntilIdle()

        coVerify(exactly = 1) { keeper.save(driveStorage, backup) }
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_created))
        assertThat(state.job).isNull()
    }

    @Test
    fun `a change to automatic backups is stored and scheduled, each place for itself`() = runTest(testDispatcher) {
        automatic.value += "u" to AutoBackupSettings(lastFailed = true)
        viewModel.setDriveInterval(AutoBackupInterval.WEEKLY)
        viewModel.setWifiOnly(false)
        viewModel.setFolderInterval(AutoBackupInterval.MONTHLY)
        advanceUntilIdle()

        assertThat(state.drive.settings).isEqualTo(AutoBackupSettings(AutoBackupInterval.WEEKLY, wifiOnly = false))
        assertThat(state.folder.settings.interval).isEqualTo(AutoBackupInterval.MONTHLY)
    }

    @Test
    fun `photos that wait for Wi-Fi need not wait any more when that is switched off`() = runTest(testDispatcher) {
        records.notePhotosToCome("u", 3)
        photosBack.value = PhotoReturn.State(toCome = 5)
        viewModel.setWifiOnly(false)
        advanceUntilIdle()
        coVerify(exactly = 1) { scheduler.copyPhotosSoon(DriveBackupTarget.NAME) }
        coVerify(exactly = 1) { photoReturn.start() }
    }

    // A file, and the rest

    @Test
    fun `a file saved by hand is a backup too, so its time is remembered`() = runTest(testDispatcher) {
        coEvery { backupFiles.write(file, backup) } returns failure(DomainError.STORAGE_FULL)
        viewModel.saveToFile(file)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_storage_full))
        assertThat(state.lastFile).isNull()

        coEvery { backupFiles.write(file, backup) } returns Result.success(Unit)
        viewModel.saveToFile(file)
        advanceUntilIdle()
        assertThat(state.lastFile).isEqualTo(7L)
    }

    @Test
    fun `a file is written to its end although the screen is closed, and the user hears of it`() = runTest(testDispatcher) {
        val isWritten = CompletableDeferred<Result<Unit>>()
        coEvery { backupFiles.write(file, backup) } coAnswers { isWritten.await() }
        viewModel.saveToFile(file)
        advanceUntilIdle()
        ViewModelStore().run {
            put("backup", viewModel)
            clear()
        }
        assertThat(toldLater).isEmpty()
        // Whoever wants to delete everything in the meantime has to wait for it
        val deletion = async { traffic.stop { "nothing moves" } }
        advanceUntilIdle()
        assertThat(deletion.isCompleted).isFalse()

        isWritten.complete(Result.success(Unit))
        advanceUntilIdle()
        assertThat(deletion.isCompleted).isTrue()
        assertThat(toldLater).containsExactly(UiText.Resource(R.string.backup_file_saved))
        assertThat(records.times(BackupRecords.FILE).first().madeAt).isEqualTo(7L)
    }

    @Test
    fun `photos that could not be saved are counted`() = runTest(testDispatcher) {
        coEvery { backupFiles.write(file, backup) } returns Result.success(Unit)
        coEvery { attachmentRepository.countMissing() } returns 2
        viewModel.saveToFile(file)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_file_saved_photos_missing, listOf(2)))
    }

    @Test
    fun `a restore can be undone`() = runTest(testDispatcher) {
        coEvery { restorer.undo() } returns Result.success(Unit)
        viewModel.undoRestore()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.restore_undone))

        coEvery { restorer.undo() } returns failure(DomainError.NOTHING_TO_UNDO)
        viewModel.undoRestore()
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_nothing_to_undo))
    }

    @Test
    fun `data of another account can be saved to a file and deleted, and is no backup of this one`() = runTest(testDispatcher) {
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
        assertThat(runBlocking { records.times(BackupRecords.FILE).first().madeAt }).isNull()

        assertThat(state.otherFlaws["google-2"]).isEmpty()

        // What the file could not take is said, because the data itself can be deleted next
        val flaw = BackupFlaw(RecordKind.TRANSACTION, "Rent", isLeftOut = true)
        val flawed = backup.copy(flaws = listOf(flaw))
        coEvery { backupRepository.createBackupOf("google-2") } returns Result.success(flawed)
        coEvery { backupFiles.write(file, flawed) } returns Result.failure(IOException())
        viewModel.saveOtherToFile(file, "google-2")
        advanceUntilIdle()
        assertThat(state.otherFlaws["google-2"]).isEmpty()
        coEvery { backupFiles.write(file, flawed) } returns Result.success(Unit)
        viewModel.saveOtherToFile(file, "google-2")
        advanceUntilIdle()
        assertThat(state.otherFlaws).containsExactly("google-2", listOf(flaw))
        assertThat(state.flaws).isEmpty()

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
