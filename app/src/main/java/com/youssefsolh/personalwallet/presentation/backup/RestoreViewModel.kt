package com.youssefsolh.personalwallet.presentation.backup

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
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.BackupKeeper
import com.youssefsolh.personalwallet.data.backup.BackupRestorer
import com.youssefsolh.personalwallet.data.backup.BackupSource
import com.youssefsolh.personalwallet.data.backup.DriveBackupTarget
import com.youssefsolh.personalwallet.data.backup.FolderBackupTarget
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveStorage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.lockedcopy.PasswordQuestion
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.isAboutPermission
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Restoring a backup from a folder, from Google Drive or from a file. On a phone without data this happens at once.
 * Where there is some it is asked first, because the backup takes its place.
 */
@HiltViewModel
class RestoreViewModel @Inject constructor(
    private val restorer: BackupRestorer,
    private val keeper: BackupKeeper,
    private val photoReturn: PhotoReturn,
    private val backupFolder: BackupFolder,
    private val driveConnection: DriveConnection,
    private val driveStorage: DriveStorage,
    private val scheduler: AutoBackupScheduler,
    private val userPreferences: UserPreferences,
    private val attachmentRepository: AttachmentRepository,
    private val lockControl: BackupLockControl,
    private val reminderStore: ReminderStore,
    private val notifier: ReminderNotifier,
    private val alerts: AlertStore,
    private val setUp: SetUpUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(RestoreUiState())
    val uiState: StateFlow<RestoreUiState> = _uiState.asStateFlow()

    /** The folder whose backups are shown. */
    private var openedFolder: FolderStorage? = null

    /** The backup that is being restored, from the first tap until that is done or given up. */
    private class Pending(val source: BackupSource) {
        var opened: BackupFiles.Opened? = null

        /** Needed until the end, because an archive is read again for its photos. Then it is wiped. */
        var password: CharArray? = null
            set(value) {
                field?.fill('\u0000')
                field = value
            }

        /** There was data on this phone, and the user has allowed the backup to take its place. */
        var replacesData = false

        /** New backups on this phone are to be locked with the same password. */
        var locksNew = false
    }

    private var pending: Pending? = null
        set(value) {
            field?.password = null
            field = value
        }

    init {
        load {
            photoReturn.state.collect { photos ->
                _uiState.update { it.copy(photosToCome = photos.toCome, photosWaitForWifi = photos.isOnlyOverWifi) }
            }
        }
        load { backupFolder.chosen.first()?.let { openFolder(it.uri) } }
        load {
            driveConnection.address.collect { address ->
                val isNew = address != null && address != _uiState.value.driveAccount
                _uiState.update { it.copy(driveAccount = address) }
                if (isNew) loadDriveBackups()
            }
        }
    }

    /** One part of the screen that can't be shown is no reason to show none of the others. */
    private fun load(part: suspend () -> Unit) {
        viewModelScope.launch { resultOf { part() }.onFailure { Log.w(TAG, "A part of the screen for restoring can't be shown", it) } }
    }

    // What there is to restore

    /** [uri] is a folder the user has just picked, or the one that backups go to. */
    fun openFolder(uri: Uri) {
        if (_uiState.value.isLoadingFolder) return
        openedFolder = null
        _uiState.update { it.copy(folder = null, isLoadingFolder = true, folderError = null) }
        viewModelScope.launch {
            resultOf {
                val storage = backupFolder.storageOf(uri)
                val backups = keeper.list(storage).getOrThrow()
                val name = backupFolder.nameOf(uri)
                openedFolder = storage
                OpenedFolder(name, backups.filter { it.isWhole }, hasParts = backups.any { !it.isWhole })
            }.fold(
                onSuccess = { folder -> _uiState.update { it.copy(folder = folder, isLoadingFolder = false) } },
                onFailure = { e ->
                    Log.w(TAG, "Listing the backups in a folder failed", e)
                    _uiState.update { it.copy(isLoadingFolder = false, folderError = e.toUiText(R.string.backup_list_failed)) }
                }
            )
        }
    }

    fun loadDriveBackups() {
        val state = _uiState.value
        if (state.driveAccount == null || state.isLoadingDrive) return
        _uiState.update { it.copy(isLoadingDrive = true, driveError = null, needsPermission = false) }
        viewModelScope.launch {
            keeper.look(driveStorage).fold(
                onSuccess = { backups -> _uiState.update { it.copy(isLoadingDrive = false, driveBackups = backups) } },
                onFailure = { e ->
                    Log.w(TAG, "Listing the backups in Google Drive failed", e)
                    _uiState.update {
                        it.copy(isLoadingDrive = false, driveError = e.toUiText(R.string.backup_list_failed), needsPermission = e.isAboutPermission())
                    }
                }
            )
        }
    }

    /** For the first time, or again after Google wants to be asked. */
    fun connectDrive() = run(RestoreJob.CONNECTING, R.string.drive_connect_failed) {
        val question = driveConnection.connect()
        if (question == null) onConnected() else _uiState.update { it.copy(googleScreen = question) }
    }

    /** Google's screen is open. It must not be opened a second time when this one is rebuilt. */
    fun onGoogleScreenOpened() = _uiState.update { it.copy(googleScreen = null) }

    /** Google's screen was closed, with an answer in [data] or without one. */
    fun onGoogleAnswered(data: Intent?) = run(RestoreJob.CONNECTING, R.string.drive_connect_failed) {
        if (driveConnection.onAnswered(data)) onConnected()
    }

    private suspend fun onConnected() {
        // The same account as before does not show as a new address
        loadDriveBackups()
        scheduler.catchUp(DriveBackupTarget.NAME)
    }

    /** The way to another account, on a phone where nothing depends on this one yet. */
    fun disconnectDrive() = run(RestoreJob.DISCONNECTING, R.string.error_generic) {
        driveConnection.disconnect()
        _uiState.update { it.copy(driveBackups = emptyList(), driveError = null, needsPermission = false) }
    }

    fun deleteDriveBackup(backup: StoredBackup) = run(RestoreJob.DELETING, R.string.backup_delete_failed) {
        driveStorage.delete(backup)
        val left = keeper.look(driveStorage).getOrThrow()
        // Nobody sees the photos in the hidden folder, and without a backup nothing can open them
        if (left.isEmpty()) driveStorage.deleteAllPhotos()
        _uiState.update { it.copy(driveBackups = left, message = uiText(R.string.backup_deleted)) }
    }

    // Restoring

    fun restoreFile(uri: Uri) = begin(BackupSource.File(uri))

    fun restoreFromFolder(backup: StoredBackup) {
        openedFolder?.let { begin(BackupSource.Kept(it, backup)) }
    }

    fun restoreFromDrive(backup: StoredBackup) = begin(BackupSource.Kept(driveStorage, backup))

    private fun begin(source: BackupSource) {
        if (_uiState.value.job != null) return
        pending = Pending(source)
        open()
    }

    /** Reads the backup. How it goes on depends on whether it opens, and on whether there is something it would replace. */
    private fun open() = run(RestoreJob.READING, R.string.backup_file_read_failed) {
        val restored = pending ?: return@run
        val result = restorer.open(restored.source, restored.password)
        // Trying a password takes a while, and the user may have given up meanwhile
        if (pending !== restored) return@run
        val opened = result.getOrElse { e ->
            val question = questionAfter(e) ?: throw e
            _uiState.update { it.copy(question = question) }
            return@run
        }
        restored.opened = opened
        restored.replacesData = !setUp.isNeeded()
        val isUnexpected = !opened.isLocked && (lockControl.state.first() != BackupLockState.OFF || restorer.hasLockedNeighbors(restored.source))
        if (pending !== restored) return@run
        if (restored.replacesData || isUnexpected) {
            val picked = describe(opened, restored.source).copy(replacesData = restored.replacesData, isUnexpectedlyOpen = isUnexpected)
            _uiState.update { it.copy(question = null, opened = picked) }
        } else {
            restore(restored)
        }
    }

    private suspend fun questionAfter(problem: Throwable): PasswordQuestion? = when ((problem as? DomainException)?.error) {
        DomainError.PASSWORD_NEEDED -> PasswordQuestion(canLockNew = lockControl.state.first() == BackupLockState.OFF)
        DomainError.WRONG_PASSWORD -> _uiState.value.question?.copy(wasWrong = true, isChecking = false)
        else -> null
    }

    private fun describe(opened: BackupFiles.Opened, source: BackupSource) = PickedBackup(
        timestamp = opened.backup.timestamp,
        walletCount = opened.backup.wallets.everyday().size,
        transactionCount = opened.backup.transactions.size,
        photoCount = opened.backup.attachments.size,
        // In a folder and in Google Drive they lie next to it
        photosComeAlong = opened.isArchive || source is BackupSource.Kept,
        setsReminders = opened.backup.reminders != null
    )

    /** The answer to [RestoreUiState.question]. */
    fun onPassword(password: CharArray, lockNew: Boolean) {
        val restored = pending ?: return
        restored.password = password
        restored.locksNew = lockNew
        _uiState.update { it.copy(question = it.question?.copy(isChecking = true)) }
        open()
    }

    fun onPasswordDismissed() {
        pending = null
        _uiState.update { it.copy(question = null) }
    }

    /** The answer to whether the backup in [RestoreUiState.opened] is to be restored. */
    fun onReplaceAnswered(replace: Boolean) {
        val restored = pending
        _uiState.update { it.copy(opened = null) }
        if (replace && restored != null) {
            run(RestoreJob.RESTORING, R.string.restore_failed) { restore(restored) }
        } else {
            pending = null
        }
    }

    private suspend fun restore(restored: Pending) {
        val opened = restored.opened ?: return
        val replacesData = restored.replacesData
        _uiState.update { it.copy(job = RestoreJob.RESTORING) }
        val remindersBefore = resultOf { reminderStore.settings.first() }.getOrNull()
        val photosToCome = restorer.restore(restored.source, opened.backup, restored.password).getOrThrow()
        val remindersNow = resultOf { reminderStore.settings.first() }.getOrNull()
        val changes = ReminderChanges.between(remindersBefore, remindersNow, opened.backup.wallets)
        val password = restored.password
        // The data is back in any case. But whoever wanted a lock has to know that there is none
        val isNotLocked = restored.locksNew && password != null &&
            resultOf { lockControl.turnOn(password) }.onFailure { Log.w(TAG, "New backups could not be locked", it) }.isFailure
        val finished = FinishedRestore(
            // Photos can be missing or damaged without keeping the rest from being restored
            photosMissing = if (photosToCome > 0) 0 else attachmentRepository.countMissing(),
            isFileWithoutPhotos = restored.source is BackupSource.File && !opened.isArchive,
            isNotLocked = isNotLocked,
            silencedReminders = changes.silenced,
            // On a new phone nobody has set anything yet that could be missed
            changedReminders = if (replacesData) changes.changed else emptyList(),
            areRemindersBlocked = remindersNow?.tellsAnything(opened.backup.wallets) == true && !notifier.isAllowed(),
            goOnIn = if (replacesData) null else placeToGoOn(restored.source)
        )
        pending = null
        // On a new phone the data itself says that it is back. Only what is worth a word comes before it
        val isWorthAWord = replacesData || photosToCome > 0 || finished.photosMissing > 0 || isNotLocked ||
            finished.silencedReminders.isNotEmpty() || finished.areRemindersBlocked || finished.goOnIn != null
        _uiState.update { it.copy(question = null, finished = finished, isDone = !isWorthAWord) }
    }

    /** The phone's settings may have been changed since. The screen calls it each time it comes to the front. */
    fun checkPhone() = _uiState.update { state ->
        val finished = state.finished?.takeIf { it.areRemindersBlocked && notifier.isAllowed() } ?: return@update state
        state.copy(finished = finished.copy(areRemindersBlocked = false))
    }

    /** The answer to Android's question, which was asked with a button here. */
    fun onNotificationsAnswered() {
        _uiState.update { it.copy(finished = it.finished?.copy(wasRefused = true)) }
        checkPhone()
        // Otherwise it would come again with the first due day
        viewModelScope.launch { resultOf { alerts.setAsked() }.onFailure { Log.w(TAG, "Remembering the question failed", it) } }
    }

    /** On a new phone nothing makes backups yet, and the place that the data has come from is the one to go on with. */
    private suspend fun placeToGoOn(source: BackupSource): BackupPlace? {
        val storage = (source as? BackupSource.Kept)?.storage ?: return null
        return storage.place.takeIf { userPreferences.autoBackup(storage.recordId()).first().interval == AutoBackupInterval.OFF }
    }

    /** The answer to [FinishedRestore.goOnIn]. */
    fun onGoOnAnswered(goOn: Boolean) {
        val place = _uiState.value.finished?.goOnIn
        if (!goOn || place == null) return finish()
        run(RestoreJob.FINISHING, R.string.backup_folder_choose_failed) {
            if (place == BackupPlace.FOLDER) openedFolder?.let { backupFolder.choose(it.uri) }
            scheduler.change(if (place == BackupPlace.FOLDER) FolderBackupTarget.NAME else DriveBackupTarget.NAME) {
                it.copy(interval = AutoBackupInterval.DAILY)
            }
            finish()
        }
    }

    /** The user has read what there was to say. */
    fun finish() = _uiState.update { it.copy(isDone = true) }

    /** No app on this phone can show the screen for choosing a folder or a file. */
    fun onNoPicker() = _uiState.update { it.copy(message = uiText(R.string.no_app_for_choosing)) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** One job at a time: while a backup is being restored nothing else may begin. */
    private fun run(job: RestoreJob, @StringRes failure: Int, work: suspend () -> Unit) {
        if (_uiState.value.job != null) return
        _uiState.update { it.copy(job = job, message = null) }
        viewModelScope.launch {
            resultOf { work() }.onFailure { e ->
                Log.w(TAG, "$job failed", e)
                _uiState.update {
                    it.copy(message = e.toUiText(failure), question = null, needsPermission = it.needsPermission || e.isAboutPermission())
                }
            }
            _uiState.update { it.copy(job = null) }
        }
    }

    override fun onCleared() {
        pending = null
    }

    private companion object {
        const val TAG = "RestoreViewModel"
    }
}

enum class RestoreJob { CONNECTING, DISCONNECTING, DELETING, READING, RESTORING, FINISHING }

/** A folder with backups, the newest first. With [hasParts] there are others that have not arrived as a whole. */
data class OpenedFolder(val name: String, val backups: List<StoredBackup>, val hasParts: Boolean = false)

/** What is in a backup that is about to be restored. Savings goals are not counted as wallets. */
data class PickedBackup(
    val timestamp: Long,
    val walletCount: Int,
    val transactionCount: Int,
    val photoCount: Int = 0,
    val photosComeAlong: Boolean = true,
    /** It has settings of the reminders, which take the place of those on this phone. */
    val setsReminders: Boolean = false,
    /** False on a phone without data, where nothing is lost. */
    val replacesData: Boolean = true,
    /** It is not locked, although this phone locks its backups or others in the same place are locked. */
    val isUnexpectedlyOpen: Boolean = false
)

/** What is left to say when the data is back. */
data class FinishedRestore(
    /** How many photos the data knows of that are not on this phone and will not come any more. */
    val photosMissing: Int = 0,
    /** It was a single file that holds no photos. They may lie next to it. */
    val isFileWithoutPhotos: Boolean = false,
    /** New backups were to be locked with the same password, and that did not work. */
    val isNotLocked: Boolean = false,
    /** The names of the reminders that were on here and are off in the backup. */
    val silencedReminders: List<Int> = emptyList(),
    /** The names of the other settings of the reminders that are different now. */
    val changedReminders: List<Int> = emptyList(),
    /** Something is to be reminded of, but the phone lets no notification through. */
    val areRemindersBlocked: Boolean = false,
    /** The user was asked about that here and has not allowed it. */
    val wasRefused: Boolean = false,
    /** Where the app could go on making backups: the place that the data has come from. */
    val goOnIn: BackupPlace? = null
)

data class RestoreUiState(
    val folder: OpenedFolder? = null,
    val isLoadingFolder: Boolean = false,
    val folderError: UiText? = null,
    /** The address of the connected Google account, or null while no Google Drive is connected. */
    val driveAccount: String? = null,
    /** The backups in Google Drive, the newest first. */
    val driveBackups: List<StoredBackup> = emptyList(),
    val isLoadingDrive: Boolean = false,
    val driveError: UiText? = null,
    /** Google Drive is connected, but the user has to allow access again. */
    val needsPermission: Boolean = false,
    /** Set when Google has to ask the user: the screen that does, to be opened once. */
    val googleScreen: PendingIntent? = null,
    /** What is going on right now; everything else waits. */
    val job: RestoreJob? = null,
    /** The backup is locked and waits for its password. */
    val question: PasswordQuestion? = null,
    /** A backup that was read and waits for a yes or no, because it replaces the data on this phone or should be locked. */
    val opened: PickedBackup? = null,
    /** Set when the data is back and there is something left to say. */
    val finished: FinishedRestore? = null,
    /** How many photos are still on their way. */
    val photosToCome: Int = 0,
    val photosWaitForWifi: Boolean = false,
    /** All is said and done, and the screen can close. */
    val isDone: Boolean = false,
    val message: UiText? = null
)
