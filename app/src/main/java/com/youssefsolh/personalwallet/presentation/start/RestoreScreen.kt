package com.youssefsolh.personalwallet.presentation.start

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.presentation.backup.BackupCard
import com.youssefsolh.personalwallet.presentation.backup.BackupRow
import com.youssefsolh.personalwallet.presentation.backup.ButtonLabel
import com.youssefsolh.personalwallet.presentation.backup.ChooseBackupFile
import com.youssefsolh.personalwallet.presentation.backup.DrivePermission
import com.youssefsolh.personalwallet.presentation.backup.FinishedRestore
import com.youssefsolh.personalwallet.presentation.backup.GoogleScreenEffect
import com.youssefsolh.personalwallet.presentation.backup.OpenedFolder
import com.youssefsolh.personalwallet.presentation.backup.PickedBackup
import com.youssefsolh.personalwallet.presentation.backup.RestoreJob
import com.youssefsolh.personalwallet.presentation.backup.RestoreUiState
import com.youssefsolh.personalwallet.presentation.backup.RestoreViewModel
import com.youssefsolh.personalwallet.presentation.backup.placeName
import com.youssefsolh.personalwallet.presentation.backup.rememberFolderPicker
import com.youssefsolh.personalwallet.presentation.lockedcopy.UnlockDialog
import com.youssefsolh.personalwallet.presentation.planning.openNotificationSettings
import com.youssefsolh.personalwallet.presentation.planning.rememberWayToNotifications
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.BeforeAnotherOpens
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

/** What the screen for restoring can ask for. */
class RestoreActions(
    val onChooseFolder: () -> Unit = {},
    val onRestoreFromFolder: (StoredBackup) -> Unit = {},
    /** Also when Google wants to be asked for the permission again. */
    val onConnectDrive: () -> Unit = {},
    val onDisconnectDrive: () -> Unit = {},
    val onReloadDrive: () -> Unit = {},
    val onRestoreFromDrive: (StoredBackup) -> Unit = {},
    val onDeleteFromDrive: (StoredBackup) -> Unit = {},
    val onOpenFile: () -> Unit = {},
    val onPassword: (password: CharArray, lockNew: Boolean) -> Unit = { _, _ -> },
    val onPasswordDismissed: () -> Unit = {},
    val onReplaceAnswered: (replace: Boolean) -> Unit = {},
    val onGoOnAnswered: (goOn: Boolean) -> Unit = {},
    /** To allow notifications: Android's question, or the phone's settings. */
    val onAllowNotifications: () -> Unit = {},
    val onOpenPhoneSettings: () -> Unit = {},
    val onFinish: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/**
 * Brings the data of a backup into the app, from a folder, from Google Drive or from a file. The first screen leads
 * here on a new phone, and the backup screen on one that already [hasData].
 */
@Composable
fun RestoreScreen(
    hasData: Boolean,
    onNavigateBack: () -> Unit,
    onRestored: () -> Unit,
    viewModel: RestoreViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnRestored by rememberUpdatedState(onRestored)
    LaunchedEffect(state.isDone) {
        if (state.isDone) currentOnRestored()
    }

    val pickFolder = rememberFolderPicker(viewModel::openFolder, viewModel::onNoPicker)
    // Any type: some file apps do not know .json files and would grey them out
    val openFile = rememberLauncherForActivityResult(ChooseBackupFile()) { uri -> if (uri != null) viewModel.restoreFile(uri) }
    val context = LocalContext.current
    val allowNotifications = rememberWayToNotifications(viewModel::onNotificationsAnswered)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPhone() }
    GoogleScreenEffect(state.googleScreen, viewModel::onGoogleScreenOpened, viewModel::onGoogleAnswered)

    RestoreContent(
        state = state,
        hasData = hasData,
        onNavigateBack = onNavigateBack,
        actions = RestoreActions(
            onChooseFolder = { pickFolder(null) },
            onRestoreFromFolder = viewModel::restoreFromFolder,
            onConnectDrive = viewModel::connectDrive,
            onDisconnectDrive = viewModel::disconnectDrive,
            onReloadDrive = viewModel::loadDriveBackups,
            onRestoreFromDrive = viewModel::restoreFromDrive,
            onDeleteFromDrive = viewModel::deleteDriveBackup,
            onOpenFile = { if (!leaving { openFile.launch(arrayOf("*/*")) }) viewModel.onNoPicker() },
            onPassword = viewModel::onPassword,
            onPasswordDismissed = viewModel::onPasswordDismissed,
            onReplaceAnswered = viewModel::onReplaceAnswered,
            onGoOnAnswered = viewModel::onGoOnAnswered,
            onAllowNotifications = allowNotifications,
            onOpenPhoneSettings = { openNotificationSettings(context) },
            onFinish = viewModel::finish,
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** Drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestoreContent(state: RestoreUiState, hasData: Boolean, actions: RestoreActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(if (state.isDone) null else state.message, snackbarHostState, actions.onMessageShown)
    val enabled = state.job == null && state.finished == null && !state.isDone
    // It takes a moment, and who leaves would undo it without knowing
    val isRestoring = state.job == RestoreJob.RESTORING
    BackHandler(enabled = isRestoring) {}
    BeforeAnotherOpens(enabled = isRestoring) {}

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.restore_start_title)) },
                navigationIcon = { BackButton { if (!isRestoring) onNavigateBack() } }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // The dialog for the password says itself that it is busy
            state.job?.let { if (state.question == null) ProgressRow(stringResource(it.progressRes())) }

            BackupCard(stringResource(R.string.backup_folder_title)) { FolderToRestoreFrom(state, enabled, actions) }

            BackupCard(stringResource(R.string.backup_drive_title)) {
                if (state.driveAccount == null) {
                    Text(stringResource(R.string.restore_start_drive_message))
                    QuietButton(onClick = actions.onConnectDrive, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        ButtonLabel(R.string.drive_connect)
                    }
                } else {
                    DriveToRestoreFrom(state.driveAccount, state, hasData, enabled, actions)
                }
            }

            BackupCard(stringResource(R.string.backup_file_title)) {
                Text(stringResource(R.string.restore_file_message))
                QuietButton(onClick = actions.onOpenFile, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    ButtonLabel(R.string.backup_file_restore)
                }
            }
        }
    }

    state.question?.let { UnlockDialog(it, onAnswer = actions.onPassword, onDismiss = actions.onPasswordDismissed) }
    state.opened?.let { ReplaceDialog(it, actions.onReplaceAnswered) }
    if (!state.isDone) state.finished?.let { FinishedDialog(it, state, actions) }
}

@StringRes
private fun RestoreJob.progressRes(): Int = when (this) {
    RestoreJob.CONNECTING -> R.string.drive_connecting
    RestoreJob.DISCONNECTING -> R.string.drive_disconnecting
    RestoreJob.DELETING -> R.string.backup_delete_progress
    RestoreJob.READING -> R.string.state_loading
    RestoreJob.RESTORING -> R.string.restore_progress
    RestoreJob.FINISHING -> R.string.state_saving
}

@Composable
private fun FolderToRestoreFrom(state: RestoreUiState, enabled: Boolean, actions: RestoreActions) {
    val folder = state.folder
    when {
        state.isLoadingFolder -> ProgressRow(stringResource(R.string.state_loading))
        folder != null -> BackupsInFolder(folder, enabled, actions.onRestoreFromFolder)
        state.folderError != null -> InlineError(state.folderError)
        else -> Text(stringResource(R.string.restore_folder_message))
    }
    if (folder == null) {
        Button(onClick = actions.onChooseFolder, enabled = enabled && !state.isLoadingFolder, modifier = Modifier.fillMaxWidth()) {
            ButtonLabel(R.string.restore_folder_choose)
        }
    } else {
        TextButton(onClick = actions.onChooseFolder, enabled = enabled) { Text(stringResource(R.string.backup_folder_change)) }
    }
}

@Composable
private fun BackupsInFolder(folder: OpenedFolder, enabled: Boolean, onRestore: (StoredBackup) -> Unit) {
    if (folder.backups.isEmpty()) {
        Text(stringResource(R.string.restore_folder_empty, ownDirection(folder.name)))
    } else {
        Text(text = folder.name, style = MaterialTheme.typography.titleSmall)
        folder.backups.forEach { backup -> BackupRow(backup, enabled, onRestore = { onRestore(backup) }) }
    }
    if (folder.hasParts) {
        Text(text = stringResource(R.string.restore_folder_incomplete), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DriveToRestoreFrom(account: String, state: RestoreUiState, hasData: Boolean, enabled: Boolean, actions: RestoreActions) {
    var deletingKey by rememberSaveable { mutableStateOf<String?>(null) }

    Text(text = account, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (state.needsPermission) DrivePermission(enabled = enabled, onAllow = actions.onConnectDrive)
    state.driveBackups.forEach { backup ->
        BackupRow(
            backup = backup,
            enabled = enabled,
            onRestore = { actions.onRestoreFromDrive(backup) },
            // Nobody can delete them anywhere else, and on a new phone nobody should
            onDelete = if (hasData) ({ deletingKey = backup.key }) else null
        )
    }
    when {
        state.isLoadingDrive -> if (state.driveBackups.isEmpty()) ProgressRow(stringResource(R.string.state_loading))

        // Also below a list from before, which may be out of date now
        state.driveError != null -> {
            // The permission message above already says what is wrong
            if (!state.needsPermission) InlineError(state.driveError)
            TextButton(onClick = actions.onReloadDrive) { Text(stringResource(R.string.action_retry)) }
        }

        state.driveBackups.isEmpty() -> Text(stringResource(R.string.restore_start_drive_empty))
    }
    // The way to another account. Without data there is nothing to be careful about
    if (!hasData) TextButton(onClick = actions.onDisconnectDrive, enabled = enabled) { Text(stringResource(R.string.drive_disconnect)) }

    state.driveBackups.firstOrNull { it.key == deletingKey }?.let { backup ->
        ConfirmDialog(
            title = stringResource(R.string.backup_delete_title),
            message = stringResource(R.string.backup_delete_message, formatDateTime(backup.time)),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                deletingKey = null
                actions.onDeleteFromDrive(backup)
            },
            onDismiss = { deletingKey = null }
        )
    }
}

/** Asks before the data on this phone is replaced, and before a backup is taken that should be locked and is not. */
@Composable
private fun ReplaceDialog(backup: PickedBackup, onAnswer: (Boolean) -> Unit) {
    val date = formatDateTime(backup.timestamp)
    val message = if (backup.replacesData) {
        stringResource(
            R.string.restore_file_confirm_message, date, backup.walletCount, backup.transactionCount, BackupRepository.KEEP_REPLACED_DATA_DAYS
        )
    } else {
        stringResource(R.string.restore_open_contents, date, backup.walletCount, backup.transactionCount)
    }
    val warning = if (backup.isUnexpectedlyOpen) stringResource(R.string.restore_open_warning) else null
    val photos = when {
        backup.photoCount == 0 -> null
        backup.photosComeAlong -> stringResource(R.string.restore_photos_along, backup.photoCount)
        else -> stringResource(R.string.restore_photos_not_in_file, backup.photoCount)
    }
    ConfirmDialog(
        title = stringResource(R.string.restore_confirm_title),
        message = listOfNotNull(warning, message, if (backup.setsReminders) stringResource(R.string.restore_confirm_reminders) else null, photos).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.restore_confirm),
        destructive = backup.replacesData || backup.isUnexpectedlyOpen,
        onConfirm = { onAnswer(true) },
        onDismiss = { onAnswer(false) }
    )
}

/** What there is to say when the data is back, and on a new phone the question whether to go on with backups. */
@Composable
private fun FinishedDialog(finished: FinishedRestore, state: RestoreUiState, actions: RestoreActions) {
    val goOnIn = finished.goOnIn
    val lines = listOfNotNull(
        state.photosToCome.takeIf { it > 0 }?.let { stringResource(R.string.restore_photos_to_come, it) },
        if (state.photosToCome > 0 && state.photosWaitForWifi) stringResource(R.string.photos_wait_for_wifi) else null,
        finished.photosMissing.takeIf { it > 0 }?.let {
            stringResource(if (finished.isFileWithoutPhotos) R.string.restore_photos_not_in_file else R.string.restore_photos_missing, it)
        },
        if (finished.isNotLocked) stringResource(R.string.restore_not_locked, stringResource(R.string.settings_backup)) else null,
        finished.silencedReminders.takeIf { it.isNotEmpty() }?.let {
            stringResource(R.string.restore_reminders_off, listed(it), stringResource(R.string.reminders_title))
        },
        finished.changedReminders.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.restore_reminders_changed, listed(it)) },
        goOnIn?.let { stringResource(R.string.restore_go_on, placeName(it, state.folder?.name).asString()) }
    )
    AlertDialog(
        // Not by a tap next to it: the question about backups would be gone for good
        onDismissRequest = { if (goOnIn == null) actions.onFinish() },
        title = { Text(stringResource(R.string.restore_finished_title)) },
        text = if (lines.isEmpty() && !finished.areRemindersBlocked) null else {
            {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    (if (goOnIn == null) lines else lines.dropLast(1)).forEach { Text(it) }
                    if (finished.areRemindersBlocked) BlockedReminders(finished.wasRefused, actions)
                    // The buttons of the dialog answer this question
                    if (goOnIn != null) Text(lines.last())
                }
            }
        },
        confirmButton = {
            if (goOnIn == null) {
                TextButton(onClick = actions.onFinish) { Text(stringResource(R.string.action_ok)) }
            } else {
                TextButton(onClick = { actions.onGoOnAnswered(true) }, enabled = state.job == null) {
                    Text(stringResource(R.string.restore_go_on_yes))
                }
            }
        },
        dismissButton = if (goOnIn == null) null else {
            { TextButton(onClick = { actions.onGoOnAnswered(false) }, enabled = state.job == null) { Text(stringResource(R.string.restore_go_on_no)) } }
        }
    )
}

@Composable
private fun listed(names: List<Int>): String = names.map { stringResource(it) }.joinToString(stringResource(R.string.list_separator))

/** On a new phone nobody has allowed notifications yet, and the backup brings reminders. */
@Composable
private fun BlockedReminders(wasRefused: Boolean, actions: RestoreActions) = Column(horizontalAlignment = Alignment.Start) {
    Text(stringResource(R.string.restore_reminders_blocked))
    FilledTonalButton(
        onClick = if (wasRefused) actions.onOpenPhoneSettings else actions.onAllowNotifications,
        modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)
    ) {
        Text(stringResource(if (wasRefused) R.string.reminders_open_settings else R.string.reminders_allow))
    }
}
