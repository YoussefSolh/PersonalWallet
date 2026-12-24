package com.youssefsolh.personalwallet.presentation.viewmodel

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.BackupDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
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

/** Backing up to Google Drive or a file, restoring from either, and undoing a restore. */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
    private val backupDataUseCase: BackupDataUseCase,
    private val restoreDataUseCase: RestoreDataUseCase,
    private val backupFiles: BackupFiles,
    private val autoBackupScheduler: AutoBackupScheduler,
    private val authRepository: AuthRepository,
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
            val user = authRepository.getCurrentUser().first()
            _uiState.update { it.copy(isGuest = user?.isGuest ?: true, isAutoBackupHeld = userPreferences.isAutoBackupHeld()) }
            loadDriveBackups()
            if (user != null) {
                userPreferences.autoBackup(user.id).collect { settings -> _uiState.update { it.copy(autoBackup = settings) } }
            }
        }
    }

    fun loadDriveBackups() {
        val state = _uiState.value
        if (state.isGuest || state.isLoadingBackups) return
        _uiState.update { it.copy(isLoadingBackups = true, backupsError = null, permissionRequest = null) }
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
                            permissionRequest = e.permissionRequest()
                        )
                    }
                }
            )
        }
    }

    fun backUpToDrive() = run(BackupJob.BACKING_UP, R.string.backup_failed) {
        backupDataUseCase().map {
            authRepository.getCurrentUser().first()?.let { userPreferences.setAutoBackupFailed(it.id, false) }
            loadDriveBackups()
            uiText(R.string.backup_created)
        }
    }

    fun restoreFromDrive(fileId: String) = run(BackupJob.RESTORING, R.string.restore_failed) {
        restoreDataUseCase(fileId).map { restoredMessage() }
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
    fun saveToFile(uri: Uri) = run(BackupJob.SAVING_FILE, R.string.backup_file_save_failed) {
        backupRepository.createBackup().fold(
            onSuccess = { backup ->
                backupFiles.write(uri, backup).map { withMissingPhotos(R.string.backup_file_saved, R.string.backup_file_saved_photos_missing) }
            },
            onFailure = { Result.failure(it) }
        )
    }

    /** Reads the picked file and asks before anything is replaced. */
    fun openFile(uri: Uri) = run(BackupJob.READING_FILE, R.string.backup_file_read_failed) {
        backupFiles.read(uri).map { backup ->
            pickedBackup = uri to backup
            _uiState.update {
                it.copy(
                    pickedFile = PickedBackup(
                        backup.timestamp, backup.wallets.size, backup.transactions.size, backup.attachments.size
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
        run(BackupJob.RESTORING, R.string.restore_failed) {
            backupFiles.restore(uri, backup, backupRepository::restoreBackup).map { restoredMessage() }
        }
    }

    private suspend fun restoredMessage() = withMissingPhotos(R.string.restore_done, R.string.restore_done_photos_missing)

    /** Photos can be missing or damaged without keeping the rest from being saved or restored. */
    private suspend fun withMissingPhotos(@StringRes allThere: Int, @StringRes someMissing: Int): UiText {
        val missing = attachmentRepository.countMissing()
        return if (missing == 0) uiText(allThere) else uiText(someMissing, missing)
    }

    fun setAutoBackupInterval(interval: AutoBackupInterval) = changeAutoBackup { it.copy(interval = interval, lastFailed = false) }

    fun setAutoBackupWifiOnly(wifiOnly: Boolean) = changeAutoBackup { it.copy(wifiOnly = wifiOnly) }

    private fun changeAutoBackup(change: (AutoBackupSettings) -> AutoBackupSettings) {
        viewModelScope.launch {
            val userId = authRepository.getCurrentUser().first()?.id ?: return@launch
            val settings = change(userPreferences.autoBackup(userId).first())
            userPreferences.setAutoBackup(userId, settings)
            autoBackupScheduler.apply(settings)
        }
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
                            permissionRequest = e.permissionRequest() ?: it.permissionRequest
                        )
                    }
                }
            )
        }
    }

    /** Google's screen for allowing Drive access again, when that is what the failure asks for. */
    private fun Throwable.permissionRequest(): Intent? =
        generateSequence(this) { it.cause }.take(8)
            .filterIsInstance<UserRecoverableAuthIOException>()
            .firstOrNull()?.intent

    private companion object {
        const val TAG = "BackupViewModel"
    }
}

enum class BackupJob { BACKING_UP, RESTORING, DELETING, UNDOING, SAVING_FILE, READING_FILE }

/** What is in a backup file the user picked. */
data class PickedBackup(val timestamp: Long, val walletCount: Int, val transactionCount: Int, val photoCount: Int = 0)

data class BackupUiState(
    val isGuest: Boolean = true,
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
    /** Set when Google Drive wants the user's permission: the screen that asks for it. */
    val permissionRequest: Intent? = null,
    /** What is going on right now; everything else waits. */
    val job: BackupJob? = null,
    /** Then a backup file is a ZIP archive, and the user is told that Google Drive does not get the photos. */
    val hasPhotos: Boolean = false,
    /** A backup file that was read and waits for a yes or no. */
    val pickedFile: PickedBackup? = null,
    val message: UiText? = null
)
