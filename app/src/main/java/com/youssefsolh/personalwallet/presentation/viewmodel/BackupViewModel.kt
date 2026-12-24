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
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.DriveBackupTarget
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.BackupDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backing up to Google Drive or a file, restoring from either, and undoing a restore. The backup
 * screen uses it, and the one that restores a backup into an app without data.
 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
    private val backupDataUseCase: BackupDataUseCase,
    private val restoreDataUseCase: RestoreDataUseCase,
    private val backupFiles: BackupFiles,
    private val drive: DriveConnection,
    private val autoBackupScheduler: AutoBackupScheduler,
    private val owner: DataOwner,
    private val userPreferences: UserPreferences,
    private val attachmentRepository: AttachmentRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    /** The picked file and what it holds, kept until the user has said yes or no. */
    private var pickedBackup: Pair<Uri, BackupData>? = null

    init {
        viewModelScope.launch {
            backupRepository.observeLastBackupTimestamp().collect { time -> _uiState.update { it.copy(lastBackup = time) } }
        }
        viewModelScope.launch {
            backupRepository.observeUndoableRestore().collect { time -> _uiState.update { it.copy(undoableRestore = time) } }
        }
        viewModelScope.launch {
            attachmentRepository.observeRecordsWithPhotos().collect { records ->
                _uiState.update { it.copy(hasPhotos = records.isNotEmpty()) }
            }
        }
        viewModelScope.launch {
            userPreferences.autoBackup(owner.id()).collect { settings -> _uiState.update { it.copy(autoBackup = settings) } }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAutoBackupHeld = userPreferences.isAutoBackupHeld()) }
            loadOtherAccounts()
        }
        viewModelScope.launch {
            val address = drive.address.first()
            _uiState.update { it.copy(driveAccount = address) }
            loadDriveBackups()
            drive.address.collect { current -> _uiState.update { it.copy(driveAccount = current) } }
        }
    }

    private suspend fun loadOtherAccounts() {
        resultOf { backupRepository.otherAccounts() }
            .onSuccess { accounts -> _uiState.update { it.copy(otherAccounts = accounts) } }
            .onFailure { Log.w(TAG, "Looking for other accounts failed", it) }
    }

    fun loadDriveBackups() {
        val state = _uiState.value
        if (state.driveAccount == null || state.isLoadingBackups) return
        _uiState.update { it.copy(isLoadingBackups = true, backupsError = null, needsPermission = false) }
        viewModelScope.launch {
            backupRepository.listDriveBackups().fold(
                onSuccess = { backups ->
                    _uiState.update {
                        it.copy(isLoadingBackups = false, backups = backups.sortedByDescending { backup -> backup.timestamp })
                    }
                },
                onFailure = { e ->
                    Log.w(TAG, "Listing backups failed", e)
                    _uiState.update {
                        it.copy(
                            isLoadingBackups = false,
                            backupsError = e.toUiText(R.string.backup_list_failed),
                            needsPermission = e.isAboutPermission()
                        )
                    }
                }
            )
        }
    }

    /** For the first time, or again after Google wants to be asked. */
    fun connectDrive() = run(BackupJob.CONNECTING, R.string.drive_connect_failed) {
        resultOf {
            val question = drive.connect()
            if (question == null) return@resultOf onConnected()
            _uiState.update { it.copy(googleScreen = question) }
            null
        }
    }

    /** Google's screen is open. It must not be opened a second time when this one is rebuilt. */
    fun onGoogleScreenOpened() = _uiState.update { it.copy(googleScreen = null) }

    /** Google's screen was closed, with an answer in [data] or without one. */
    fun onGoogleAnswered(data: Intent?) = run(BackupJob.CONNECTING, R.string.drive_connect_failed) {
        resultOf { if (drive.onAnswered(data)) onConnected() else null }
    }

    private suspend fun onConnected(): UiText {
        val address = drive.address.first()
        _uiState.update { it.copy(driveAccount = address, needsPermission = false) }
        loadDriveBackups()
        autoBackupScheduler.catchUp(DriveBackupTarget.NAME)
        return uiText(R.string.drive_connected)
    }

    fun disconnectDrive() = run(BackupJob.DISCONNECTING, R.string.error_generic) {
        resultOf {
            drive.disconnect()
            autoBackupScheduler.change(DriveBackupTarget.NAME) { it.copy(interval = AutoBackupInterval.OFF, lastFailed = false) }
            _uiState.update { it.copy(driveAccount = null, backups = emptyList(), backupsError = null, needsPermission = false) }
            uiText(R.string.drive_disconnected)
        }
    }

    fun backUpToDrive() = run(BackupJob.BACKING_UP, R.string.backup_failed) {
        backupDataUseCase().map {
            userPreferences.setAutoBackupFailed(owner.id(), false)
            loadDriveBackups()
            uiText(R.string.backup_created)
        }
    }

    fun restoreFromDrive(fileId: String) = run(BackupJob.RESTORING, R.string.restore_failed) {
        restoreDataUseCase(fileId).map { onRestored() }
    }

    /** Photos can be missing or damaged without keeping the rest from being restored. */
    private suspend fun onRestored(): UiText {
        val missing = attachmentRepository.countMissing()
        _uiState.update { it.copy(isRestored = true, missingPhotos = missing) }
        return if (missing == 0) uiText(R.string.restore_done) else uiText(R.string.restore_done_photos_missing, missing)
    }

    fun deleteDriveBackup(fileId: String) = run(BackupJob.DELETING, R.string.backup_delete_failed) {
        backupRepository.deleteDriveBackup(fileId).map {
            _uiState.update { state -> state.copy(backups = state.backups.filterNot { it.id == fileId }) }
            uiText(R.string.backup_deleted)
        }
    }

    fun undoRestore() = run(BackupJob.UNDOING, R.string.restore_undo_failed) {
        backupRepository.undoRestore().map { uiText(R.string.restore_undone) }
    }

    /** [uri] is the new file the user named in the system's file picker. */
    fun saveToFile(uri: Uri) = saveToFile(uri, { backupRepository.createBackup() }) {
        val missing = attachmentRepository.countMissing()
        if (missing == 0) uiText(R.string.backup_file_saved) else uiText(R.string.backup_file_saved_photos_missing, missing)
    }

    /** The same for the data that an earlier version left of another account. That one had no photos. */
    fun saveOtherToFile(uri: Uri, otherOwner: String) =
        saveToFile(uri, { backupRepository.createBackupOf(otherOwner) }) { uiText(R.string.backup_file_saved) }

    private fun saveToFile(uri: Uri, create: suspend () -> Result<BackupData>, message: suspend () -> UiText) =
        run(BackupJob.SAVING_FILE, R.string.backup_file_save_failed) {
            create().fold(
                onSuccess = { backup -> backupFiles.write(uri, backup).map { message() } },
                onFailure = { Result.failure(it) }
            )
        }

    fun deleteOtherData(otherOwner: String) = run(BackupJob.DELETING_DATA, R.string.other_data_delete_failed) {
        backupRepository.deleteDataOf(otherOwner).map {
            loadOtherAccounts()
            uiText(R.string.other_data_deleted)
        }
    }

    /** Reads the picked file and asks before anything is replaced. */
    fun openFile(uri: Uri) = run(BackupJob.READING_FILE, R.string.backup_file_read_failed) {
        backupFiles.read(uri).map { backup ->
            pickedBackup = uri to backup
            _uiState.update {
                it.copy(
                    pickedFile = PickedBackup(
                        backup.timestamp, backup.wallets.everyday().size, backup.transactions.size, backup.attachments.size
                    )
                )
            }
            null
        }
    }

    fun onPickedFileAnswered(restore: Boolean) {
        val picked = pickedBackup
        pickedBackup = null
        _uiState.update { it.copy(pickedFile = null) }
        if (!restore || picked == null) return
        val (uri, backup) = picked
        run(BackupJob.RESTORING, R.string.restore_failed) { restore(uri, backup) }
    }

    /** Restores the picked file at once, where there is nothing yet that it could replace. */
    fun restoreFromFile(uri: Uri) = run(BackupJob.RESTORING, R.string.backup_file_read_failed) {
        backupFiles.read(uri).fold(
            onSuccess = { backup -> restore(uri, backup) },
            onFailure = { Result.failure(it) }
        )
    }

    /** With the photos, which are still in the file at [uri]. */
    private suspend fun restore(uri: Uri, backup: BackupData): Result<UiText> =
        backupFiles.restore(uri, backup, backupRepository::restoreBackup).map { onRestored() }

    fun setAutoBackupInterval(interval: AutoBackupInterval) = changeAutoBackup { it.copy(interval = interval, lastFailed = false) }

    fun setAutoBackupWifiOnly(wifiOnly: Boolean) = changeAutoBackup { it.copy(wifiOnly = wifiOnly) }

    private fun changeAutoBackup(change: (AutoBackupSettings) -> AutoBackupSettings) {
        viewModelScope.launch { autoBackupScheduler.change(DriveBackupTarget.NAME, change) }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /**
     * One job at a time: restoring while a backup is being made would mix the two. [work]
     * returns what to tell the user, or null when the screen shows the result itself.
     */
    private fun run(job: BackupJob, @StringRes failure: Int, work: suspend () -> Result<UiText?>) {
        if (_uiState.value.job != null) return
        _uiState.update { it.copy(job = job, message = null) }
        viewModelScope.launch {
            work().fold(
                onSuccess = { message ->
                    _uiState.update {
                        it.copy(job = null, message = message, isAutoBackupHeld = userPreferences.isAutoBackupHeld())
                    }
                },
                onFailure = { e ->
                    Log.w(TAG, "$job failed", e)
                    _uiState.update {
                        it.copy(
                            job = null,
                            message = e.toUiText(failure),
                            needsPermission = it.needsPermission || e.isAboutPermission()
                        )
                    }
                }
            )
        }
    }

    private fun Throwable.isAboutPermission(): Boolean =
        (this as? DomainException)?.error == DomainError.DRIVE_PERMISSION_NEEDED

    private companion object {
        const val TAG = "BackupViewModel"
    }
}

enum class BackupJob {
    CONNECTING, DISCONNECTING, BACKING_UP, RESTORING, DELETING, UNDOING, SAVING_FILE, READING_FILE, DELETING_DATA
}

/** What is in a backup file the user picked. Savings goals are not counted as wallets. */
data class PickedBackup(val timestamp: Long, val walletCount: Int, val transactionCount: Int, val photoCount: Int = 0)

data class BackupUiState(
    /** The address of the connected Google account, or null while no Google Drive is connected. */
    val driveAccount: String? = null,
    /** Google Drive is connected, but the user has to allow access again. */
    val needsPermission: Boolean = false,
    /** Set when Google has to ask the user: the screen that does, to be opened once. */
    val googleScreen: PendingIntent? = null,
    val lastBackup: Long? = null,
    /** When a restore replaced data that can still be put back. */
    val undoableRestore: Long? = null,
    val autoBackup: AutoBackupSettings = AutoBackupSettings(),
    /** Automatic backups wait, because data was lost on this device; see DatabaseRecovery. */
    val isAutoBackupHeld: Boolean = false,
    /** The backups on Google Drive, newest first. */
    val backups: List<DriveBackupInfo> = emptyList(),
    val isLoadingBackups: Boolean = false,
    val backupsError: UiText? = null,
    /** Accounts an earlier version of the app left data of on this phone. */
    val otherAccounts: List<OtherAccount> = emptyList(),
    /** Then a backup file is a ZIP archive, and the user is told that Google Drive does not get the photos. */
    val hasPhotos: Boolean = false,
    /** What is going on right now; everything else waits. */
    val job: BackupJob? = null,
    /** A backup file that was read and waits for a yes or no. */
    val pickedFile: PickedBackup? = null,
    /** A backup has been restored since the screen was opened. */
    val isRestored: Boolean = false,
    /** How many photos it knows of that are not on this phone. */
    val missingPhotos: Int = 0,
    val message: UiText? = null
)
