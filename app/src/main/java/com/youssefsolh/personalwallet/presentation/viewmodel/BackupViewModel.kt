package com.youssefsolh.personalwallet.presentation.viewmodel

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.AutoBackupTarget
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.BackupKeeper
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.backup.BackupRestorer
import com.youssefsolh.personalwallet.data.backup.BackupStorage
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
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.util.BackupTraffic
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.messageRes
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Whether the user's data is safe, and the backups in the three places: a folder, Google Drive, and a file saved by
 * hand. Restoring one is on a screen of its own, see RestoreViewModel.
 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
    private val keeper: BackupKeeper,
    private val watch: BackupWatch,
    private val records: BackupRecords,
    private val restorer: BackupRestorer,
    private val photoReturn: PhotoReturn,
    private val backupFiles: BackupFiles,
    private val lock: BackupLock,
    private val backupFolder: BackupFolder,
    private val driveConnection: DriveConnection,
    private val driveStorage: DriveStorage,
    private val scheduler: AutoBackupScheduler,
    private val owner: DataOwner,
    private val userPreferences: UserPreferences,
    private val attachmentRepository: AttachmentRepository,
    private val traffic: BackupTraffic,
    private val afterClosing: AfterClosing
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var isClosed = false

    init {
        observe(watch.health()) { copy(health = it) }
        observe(backupRepository.observeFlaws()) { copy(flaws = it) }
        observe(records.times(BackupRecords.FILE)) { copy(lastFile = it.madeAt) }
        observe(lock.isOn) { copy(isLocked = it) }
        observe(attachmentRepository.observeRecordsWithPhotos()) { copy(hasPhotos = it.isNotEmpty()) }
        observe(backupRepository.observeUndoableRestore().map { it to (it != null && backupRepository.undoSetsReminders()) }) { (time, setsReminders) ->
            copy(undoableRestore = time, undoSetsReminders = setsReminders)
        }
        observe(photoReturn.state) { copy(photoReturn = it) }

        observe(backupFolder.chosen) { copy(chosenFolder = it) }
        observe(userPreferences.autoBackup(FolderStorage.RECORD_ID)) { copy(folder = folder.copy(settings = it)) }
        observe(records.times(FolderStorage.RECORD_ID)) { copy(folder = folder.copy(times = it)) }
        load { if (backupFolder.chosen.first() != null) lookAtFolder() }

        load {
            val id = owner.id()
            observe(userPreferences.autoBackup(id)) { copy(drive = drive.copy(settings = it)) }
            observe(records.times(id)) { copy(drive = drive.copy(times = it)) }
        }
        observe(driveConnection.address) { copy(driveAccount = it) }
        load { if (driveConnection.address.first() != null) lookAtDrive() }

        load { _uiState.update { it.copy(isAutoBackupHeld = userPreferences.isAutoBackupHeld()) } }
        load { loadOtherAccounts() }
    }

    /** One part of the screen that can't be shown is no reason to show none of the others. */
    private fun load(part: suspend () -> Unit) {
        viewModelScope.launch { resultOf { part() }.onFailure { Log.w(TAG, "A part of the backup screen can't be shown", it) } }
    }

    private fun <T> observe(flow: Flow<T>, change: BackupUiState.(T) -> BackupUiState) =
        load { flow.collect { value -> _uiState.update { it.change(value) } } }

    private suspend fun loadOtherAccounts() {
        val accounts = backupRepository.otherAccounts()
        _uiState.update { it.copy(otherAccounts = accounts) }
    }

    /** What is wrong with a place is shown right away, and not only when the next backup fails. */
    private suspend fun lookAtFolder() {
        val problem = lookAt { backupFolder.storage() }
        _uiState.update { it.copy(folder = it.folder.copy(problem = problem?.toPlaceProblem(R.string.error_folder_no_answer))) }
    }

    private suspend fun lookAtDrive() {
        val problem = lookAt { driveStorage }
        _uiState.update {
            it.copy(
                drive = it.drive.copy(problem = problem?.toPlaceProblem(R.string.error_drive)),
                needsPermission = problem?.isAboutPermission() == true
            )
        }
    }

    private fun Throwable.toPlaceProblem(@StringRes fallback: Int) = PlaceProblem(toUiText(fallback), (this as? DomainException)?.error)

    private suspend fun lookAt(storage: suspend () -> BackupStorage): Throwable? =
        resultOf { keeper.look(storage()).getOrThrow() }.exceptionOrNull()?.also { Log.w(TAG, "A place for backups can't be looked at", it) }

    // A folder

    /** [uri] is the folder the user has just picked. The first backup follows at once, so that everybody can see that it works. */
    fun chooseFolder(uri: Uri) = run(BackupJob.BACKING_UP, R.string.backup_folder_choose_failed) {
        backupFolder.choose(uri)
        scheduler.change(FolderBackupTarget.NAME) {
            it.withInterval(if (it.interval == AutoBackupInterval.OFF) AutoBackupInterval.DAILY else it.interval)
        }
        // After data was lost a backup is only made when the user asks for one, or it could push out a good one
        if (!userPreferences.isAutoBackupHeld()) return@run saveToFolder()
        lookAtFolder()
        null
    }

    fun backUpToFolder() = run(BackupJob.BACKING_UP, R.string.backup_failed) { saveToFolder() }

    private suspend fun saveToFolder(): UiText {
        val result = resultOf { save(FolderBackupTarget.NAME, backupFolder.storage()) }
        _uiState.update { it.copy(folder = it.folder.copy(problem = result.exceptionOrNull()?.toPlaceProblem(R.string.backup_failed))) }
        return result.getOrThrow()
    }

    /**
     * Makes a backup by hand. Its photos follow in the background, because they can take long. Those that no backup
     * needs any more go with them.
     */
    private suspend fun save(targetName: String, storage: BackupStorage): UiText {
        val saved = keeper.save(storage, backupRepository.createBackup().getOrThrow()).getOrThrow()
        val id = storage.recordId()
        userPreferences.setAutoBackupFailed(id, false)
        if (saved.isNew || records.times(id).first().photosToCome > 0) scheduler.copyPhotosSoon(targetName)
        return uiText(if (saved.isNew) R.string.backup_created else R.string.backup_nothing_new)
    }

    fun stopFolder() = run(BackupJob.CHANGING, R.string.error_generic) {
        scheduler.change(FolderBackupTarget.NAME) { it.withInterval(AutoBackupInterval.OFF) }
        backupFolder.forget()
        _uiState.update { it.copy(folder = it.folder.copy(problem = null)) }
        uiText(R.string.backup_folder_stopped)
    }

    fun setFolderInterval(interval: AutoBackupInterval) = changeAutoBackup(FolderBackupTarget.NAME) { it.withInterval(interval) }

    // Google Drive

    /** For the first time, or again after Google wants to be asked. */
    fun connectDrive() = run(BackupJob.CONNECTING, R.string.drive_connect_failed) {
        val question = driveConnection.connect() ?: return@run onConnected()
        _uiState.update { it.copy(googleScreen = question) }
        null
    }

    /** Google's screen is open. It must not be opened a second time when this one is rebuilt. */
    fun onGoogleScreenOpened() = _uiState.update { it.copy(googleScreen = null) }

    /** Google's screen was closed, with an answer in [data] or without one. */
    fun onGoogleAnswered(data: Intent?) = run(BackupJob.CONNECTING, R.string.drive_connect_failed) {
        if (driveConnection.onAnswered(data)) onConnected() else null
    }

    private suspend fun onConnected(): UiText {
        lookAtDrive()
        scheduler.catchUp(DriveBackupTarget.NAME)
        return uiText(R.string.drive_connected)
    }

    fun disconnectDrive() = run(BackupJob.DISCONNECTING, R.string.error_generic) {
        driveConnection.disconnect()
        scheduler.change(DriveBackupTarget.NAME) { it.withInterval(AutoBackupInterval.OFF) }
        _uiState.update { it.copy(needsPermission = false, drive = it.drive.copy(problem = null)) }
        uiText(R.string.drive_disconnected)
    }

    fun backUpToDrive() = run(BackupJob.BACKING_UP, R.string.backup_failed) {
        val result = resultOf { save(DriveBackupTarget.NAME, driveStorage) }
        _uiState.update { it.copy(drive = it.drive.copy(problem = result.exceptionOrNull()?.toPlaceProblem(R.string.backup_failed))) }
        result.getOrThrow()
    }

    fun setDriveInterval(interval: AutoBackupInterval) = changeAutoBackup(DriveBackupTarget.NAME) { it.withInterval(interval) }

    fun setWifiOnly(wifiOnly: Boolean) = changeAutoBackup(DriveBackupTarget.NAME) { it.copy(wifiOnly = wifiOnly) }

    private fun AutoBackupSettings.withInterval(interval: AutoBackupInterval) = copy(interval = interval, lastFailed = false, problem = null)

    /** [name] is that of an [AutoBackupTarget]. */
    private fun changeAutoBackup(name: String, change: (AutoBackupSettings) -> AutoBackupSettings) = save {
        scheduler.change(name, change)
        // What waits for Wi-Fi may not have to wait any more
        if (name == DriveBackupTarget.NAME) {
            if (records.times(owner.id()).first().photosToCome > 0) scheduler.copyPhotosSoon(name)
            if (photoReturn.state.first().toCome > 0) photoReturn.start()
        }
    }

    /** Settings are kept in a file, and there may be no room for it. */
    private fun save(change: suspend () -> Unit) {
        afterClosing.scope.launch {
            resultOf { change() }.onFailure { e ->
                Log.w(TAG, "A setting could not be saved", e)
                _uiState.update { it.copy(message = e.toUiText(R.string.reminders_save_failed)) }
            }
        }
    }

    // A file

    /** [uri] is the new file the user named in the system's file picker. */
    fun saveToFile(uri: Uri) = saveToFile(uri, { backupRepository.createBackup() }) { backup ->
        records.noteTime(BackupRecords.FILE, backup.timestamp)
        val missing = attachmentRepository.countMissing()
        if (missing == 0) uiText(R.string.backup_file_saved) else uiText(R.string.backup_file_saved_photos_missing, missing)
    }

    /**
     * The same for the data that an earlier version left of another account. That one had no photos. What the file could not
     * take is said, because the next step here is to delete that data.
     */
    fun saveOtherToFile(uri: Uri, otherOwner: String) = saveToFile(uri, { backupRepository.createBackupOf(otherOwner) }) { backup ->
        _uiState.update { it.copy(otherFlaws = it.otherFlaws + (otherOwner to backup.flaws)) }
        uiText(R.string.backup_file_saved)
    }

    private fun saveToFile(uri: Uri, create: suspend () -> Result<BackupData>, onSaved: suspend (BackupData) -> UiText) =
        run(BackupJob.SAVING_FILE, R.string.backup_file_save_failed) {
            val backup = create().getOrThrow()
            backupFiles.write(uri, backup).getOrThrow()
            onSaved(backup)
        }

    // The rest

    fun undoRestore() = run(BackupJob.UNDOING, R.string.restore_undo_failed) {
        restorer.undo().getOrThrow()
        uiText(R.string.restore_undone)
    }

    /** Again, after something kept the photos of a restored backup from coming back. */
    fun returnPhotos() = save { photoReturn.start() }

    fun deleteOtherData(otherOwner: String) = run(BackupJob.DELETING_DATA, R.string.other_data_delete_failed) {
        backupRepository.deleteDataOf(otherOwner).getOrThrow()
        load { loadOtherAccounts() }
        uiText(R.string.other_data_deleted)
    }

    /** No app on this phone can show the screen for choosing a folder or a file. */
    fun onNoPicker() = _uiState.update { it.copy(message = uiText(R.string.no_app_for_choosing)) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /**
     * One job at a time. [work] returns what to tell the user, or null when the screen shows the result itself. It goes
     * on when the screen is closed: nobody should find a file later that was written only in part.
     */
    private fun run(job: BackupJob, @StringRes failure: Int, work: suspend () -> UiText?) {
        if (_uiState.value.job != null) return
        _uiState.update { it.copy(job = job, message = null) }
        afterClosing.scope.launch {
            val result = resultOf { traffic.move(work) }
            val problem = result.exceptionOrNull()
            if (problem != null) Log.w(TAG, "$job failed", problem)
            val message = if (problem == null) result.getOrNull() else problem.toUiText(failure)
            _uiState.update {
                it.copy(
                    job = null,
                    message = message,
                    isAutoBackupHeld = userPreferences.isAutoBackupHeld(),
                    needsPermission = it.needsPermission || problem?.isAboutPermission() == true
                )
            }
            if (isClosed && message != null) afterClosing.tell(message)
        }
    }

    override fun onCleared() {
        isClosed = true
    }

    private companion object {
        const val TAG = "BackupViewModel"
    }
}

/** Google wants to ask the user again before the app may use the Drive. */
internal fun Throwable.isAboutPermission(): Boolean = (this as? DomainException)?.error == DomainError.DRIVE_PERMISSION_NEEDED

enum class BackupJob { CONNECTING, DISCONNECTING, BACKING_UP, CHANGING, UNDOING, SAVING_FILE, DELETING_DATA }

/** What is wrong with a place for backups. [reason] is null when the app has no name for it. */
data class PlaceProblem(val text: UiText, val reason: DomainError? = null)

/** What is known about the backups in one place, and how the app makes them there. */
data class PlaceUiState(
    val settings: AutoBackupSettings = AutoBackupSettings(),
    val times: BackupRecords.Times = BackupRecords.Times(),
    /** What was wrong when the app looked there last. */
    val problem: PlaceProblem? = null
) {
    val isAutomatic: Boolean get() = settings.interval != AutoBackupInterval.OFF

    /** What is wrong now, or else what kept the last backup back that the app wanted to make by itself. */
    val shownProblem: PlaceProblem?
        get() = problem ?: if (!settings.lastFailed) null else {
            PlaceProblem(uiText(settings.problem?.messageRes() ?: R.string.backup_auto_failed), settings.problem)
        }
}

data class BackupUiState(
    /** Null until it is known. */
    val health: BackupHealth? = null,
    /** What the last backup does not have as it is stored. */
    val flaws: List<BackupFlaw> = emptyList(),
    /** The folder that backups go to, or null while none is chosen. */
    val chosenFolder: ChosenFolder? = null,
    val folder: PlaceUiState = PlaceUiState(),
    /** The address of the connected Google account, or null while no Google Drive is connected. */
    val driveAccount: String? = null,
    val drive: PlaceUiState = PlaceUiState(),
    /** Google Drive is connected, but the user has to allow access again. */
    val needsPermission: Boolean = false,
    /** Set when Google has to ask the user: the screen that does, to be opened once. */
    val googleScreen: PendingIntent? = null,
    /** When the user last saved a backup to a file. */
    val lastFile: Long? = null,
    /** New backups are locked with a password. */
    val isLocked: Boolean = false,
    /** Then a backup file is a ZIP archive, unless it is locked. */
    val hasPhotos: Boolean = false,
    /** Automatic backups wait, because data was lost on this device; see DatabaseRecovery. */
    val isAutoBackupHeld: Boolean = false,
    /** When a restore replaced data that can still be put back. */
    val undoableRestore: Long? = null,
    val undoSetsReminders: Boolean = false,
    /** The photos of a restored backup that are still on their way back. */
    val photoReturn: PhotoReturn.State = PhotoReturn.State(),
    /** Accounts an earlier version of the app left data of on this phone. */
    val otherAccounts: List<OtherAccount> = emptyList(),
    /** What was not saved the way it is stored, for each of them that was saved to a file. */
    val otherFlaws: Map<String, List<BackupFlaw>> = emptyMap(),
    /** What is going on right now; everything else waits. */
    val job: BackupJob? = null,
    val message: UiText? = null
)
