package com.youssefsolh.personalwallet.presentation.ui.screen

import android.app.PendingIntent
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupArchive
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupJob
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the backup screen can ask for. */
class BackupActions(
    val onBackUp: () -> Unit = {},
    val onRestore: (fileId: String) -> Unit = {},
    val onDelete: (fileId: String) -> Unit = {},
    val onReload: () -> Unit = {},
    /** Also when Google wants to be asked for the permission again. */
    val onConnectDrive: () -> Unit = {},
    val onDisconnectDrive: () -> Unit = {},
    val onIntervalSelected: (AutoBackupInterval) -> Unit = {},
    val onWifiOnlyChanged: (Boolean) -> Unit = {},
    val onSaveToFile: () -> Unit = {},
    val onOpenFile: () -> Unit = {},
    val onPickedFileAnswered: (restore: Boolean) -> Unit = {},
    val onUndoRestore: () -> Unit = {},
    val onSaveOtherData: (owner: String) -> Unit = {},
    val onDeleteOtherData: (owner: String) -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun BackupScreen(onNavigateBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val fileType = if (state.hasPhotos) BackupArchive.MIME_TYPE else BackupFiles.MIME_TYPE
    val saveFile = rememberLauncherForActivityResult(
        remember(fileType) { ActivityResultContracts.CreateDocument(fileType) }
    ) { uri -> if (uri != null) viewModel.saveToFile(uri) }
    // Any type: some file apps do not know .json files and would grey them out
    val openFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.openFile(uri) }
    // Kept with the screen: the phone may close the app while the file picker is open
    var savedOwner by rememberSaveable { mutableStateOf<String?>(null) }
    val saveOtherData = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupFiles.MIME_TYPE)
    ) { uri ->
        val owner = savedOwner
        if (uri != null && owner != null) viewModel.saveOtherToFile(uri, owner)
    }
    GoogleScreenEffect(state.googleScreen, viewModel::onGoogleScreenOpened, viewModel::onGoogleAnswered)

    BackupContent(
        state = state,
        onNavigateBack = onNavigateBack,
        actions = BackupActions(
            onBackUp = viewModel::backUpToDrive,
            onRestore = viewModel::restoreFromDrive,
            onDelete = viewModel::deleteDriveBackup,
            onReload = viewModel::loadDriveBackups,
            onConnectDrive = viewModel::connectDrive,
            onDisconnectDrive = viewModel::disconnectDrive,
            onIntervalSelected = viewModel::setAutoBackupInterval,
            onWifiOnlyChanged = viewModel::setAutoBackupWifiOnly,
            onSaveToFile = { leaving { saveFile.launch(backupFileName(System.currentTimeMillis(), withPhotos = state.hasPhotos)) } },
            onOpenFile = { leaving { openFile.launch(arrayOf("*/*")) } },
            onPickedFileAnswered = viewModel::onPickedFileAnswered,
            onUndoRestore = viewModel::undoRestore,
            onSaveOtherData = { owner ->
                savedOwner = owner
                leaving { saveOtherData.launch(backupFileName(System.currentTimeMillis(), "other-account-")) }
            },
            onDeleteOtherData = viewModel::deleteOtherData,
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** Opens a screen of the system that comes back with an answer, without locking the app meanwhile. */
internal fun leaving(open: () -> Unit) {
    AppLock.expectReturn()
    open()
}

/** Opens the screen on which Google asks for permission, when there is one, and passes its answer on. */
@Composable
internal fun GoogleScreenEffect(screen: PendingIntent?, onOpened: () -> Unit, onAnswered: (Intent?) -> Unit) {
    val currentOnOpened by rememberUpdatedState(onOpened)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        onAnswered(result.data)
    }
    LaunchedEffect(screen) {
        if (screen == null) return@LaunchedEffect
        leaving { launcher.launch(IntentSenderRequest.Builder(screen).build()) }
        currentOnOpened()
    }
}

/** The same in every language, so the files sort by date. */
private fun backupFileName(now: Long, what: String = "", withPhotos: Boolean = false): String =
    "personal-wallet-" + what + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now)) + if (withPhotos) ".zip" else ".json"

/** The backup screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupContent(state: BackupUiState, actions: BackupActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var confirmingUndo by rememberSaveable { mutableStateOf(false) }
    var deletingOwner by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_backup)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            state.job?.let { ProgressRow(stringResource(it.progressRes())) }

            if (state.undoableRestore != null) {
                BackupCard(stringResource(R.string.restore_undo_title)) {
                    Text(
                        stringResource(
                            R.string.restore_undo_message,
                            formatDateTime(state.undoableRestore),
                            BackupRepository.KEEP_REPLACED_DATA_DAYS
                        )
                    )
                    OutlinedButton(onClick = { confirmingUndo = true }, enabled = state.job == null) {
                        Text(stringResource(R.string.restore_undo_action))
                    }
                }
            }

            DriveCard(state, actions)

            BackupCard(stringResource(R.string.backup_file_title)) {
                Text(stringResource(R.string.backup_file_message))
                if (state.hasPhotos) Text(stringResource(R.string.backup_file_with_photos))
                Button(onClick = actions.onSaveToFile, enabled = state.job == null, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.backup_file_save))
                }
                OutlinedButton(
                    onClick = actions.onOpenFile,
                    enabled = state.job == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.backup_file_restore)) }
            }

            state.otherAccounts.forEach { account ->
                OtherAccountCard(
                    account = account,
                    enabled = state.job == null,
                    onSave = { actions.onSaveOtherData(account.owner) },
                    onDelete = { deletingOwner = account.owner }
                )
            }
        }
    }

    if (confirmingUndo) {
        ConfirmDialog(
            title = stringResource(R.string.restore_undo_title),
            message = stringResource(R.string.restore_undo_confirm),
            confirmLabel = stringResource(R.string.restore_undo_action),
            destructive = true,
            onConfirm = {
                confirmingUndo = false
                actions.onUndoRestore()
            },
            onDismiss = { confirmingUndo = false }
        )
    }
    deletingOwner?.let { owner ->
        ConfirmDialog(
            title = stringResource(R.string.other_data_delete_title),
            message = stringResource(R.string.other_data_delete_message),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                deletingOwner = null
                actions.onDeleteOtherData(owner)
            },
            onDismiss = { deletingOwner = null }
        )
    }
    state.pickedFile?.let { file ->
        ConfirmDialog(
            title = stringResource(R.string.restore_confirm_title),
            message = stringResource(
                R.string.restore_file_confirm_message,
                formatDateTime(file.timestamp),
                file.walletCount,
                file.transactionCount,
                BackupRepository.KEEP_REPLACED_DATA_DAYS
            ) + if (file.photoCount > 0) "\n\n" + stringResource(R.string.restore_file_photos, file.photoCount) else "",
            confirmLabel = stringResource(R.string.restore_confirm),
            destructive = true,
            onConfirm = { actions.onPickedFileAnswered(true) },
            onDismiss = { actions.onPickedFileAnswered(false) }
        )
    }
}

@StringRes
internal fun BackupJob.progressRes(): Int = when (this) {
    BackupJob.CONNECTING -> R.string.drive_connecting
    BackupJob.DISCONNECTING -> R.string.drive_disconnecting
    BackupJob.BACKING_UP -> R.string.backup_progress
    BackupJob.RESTORING, BackupJob.UNDOING -> R.string.restore_progress
    BackupJob.DELETING -> R.string.backup_delete_progress
    BackupJob.SAVING_FILE -> R.string.state_saving
    BackupJob.READING_FILE -> R.string.state_loading
    BackupJob.DELETING_DATA -> R.string.delete_data_progress
}

@Composable
internal fun BackupCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(title)
            content()
        }
    }
}

/** The data an earlier version of the app left of another account. */
@Composable
private fun OtherAccountCard(account: OtherAccount, enabled: Boolean, onSave: () -> Unit, onDelete: () -> Unit) {
    BackupCard(stringResource(R.string.other_data_title)) {
        Text(stringResource(R.string.other_data_message, account.walletCount, formatDate(account.lastChange)))
        OutlinedButton(onClick = onSave, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.other_data_save))
        }
        TextButton(onClick = onDelete, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.other_data_delete),
                color = if (enabled) MaterialTheme.colorScheme.error else Color.Unspecified
            )
        }
    }
}

@Composable
private fun DriveCard(state: BackupUiState, actions: BackupActions) {
    BackupCard(stringResource(R.string.backup_drive_title)) {
        if (state.driveAccount == null) {
            if (state.autoBackup.interval != AutoBackupInterval.OFF) {
                Text(stringResource(R.string.drive_auto_stopped), color = MaterialTheme.colorScheme.error)
            }
            Text(stringResource(R.string.drive_connect_message))
            Button(onClick = actions.onConnectDrive, enabled = state.job == null, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.drive_connect))
            }
            return@BackupCard
        }
        ConnectedDrive(state, state.driveAccount, actions)
    }
}

@Composable
private fun ConnectedDrive(state: BackupUiState, account: String, actions: BackupActions) {
    var disconnecting by rememberSaveable { mutableStateOf(false) }

    Text(stringResource(R.string.backup_message, BackupRepository.KEEP_BACKUPS))
    if (state.hasPhotos) Text(stringResource(R.string.backup_drive_without_photos))
    Text(text = stringResource(R.string.drive_account, account), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        text = state.lastBackup?.let { stringResource(R.string.settings_backup_last, formatDateTime(it)) }
            ?: stringResource(R.string.settings_backup_none),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (state.needsPermission) DrivePermission(enabled = state.job == null, onAllow = actions.onConnectDrive)
    Button(onClick = actions.onBackUp, enabled = state.job == null, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.backup_now))
    }
    HorizontalDivider()
    AutoBackupChoice(state.autoBackup, state.isAutoBackupHeld, actions)
    HorizontalDivider()
    DriveBackupList(state, actions)
    HorizontalDivider()
    TextButton(onClick = { disconnecting = true }, enabled = state.job == null, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.drive_disconnect))
    }

    if (disconnecting) {
        ConfirmDialog(
            title = stringResource(R.string.drive_disconnect_title),
            message = stringResource(R.string.drive_disconnect_message),
            confirmLabel = stringResource(R.string.drive_disconnect),
            onConfirm = {
                disconnecting = false
                actions.onDisconnectDrive()
            },
            onDismiss = { disconnecting = false }
        )
    }
}

/** Google wants the user to allow access again, after a long time or because the user took it away. */
@Composable
internal fun DrivePermission(enabled: Boolean, onAllow: () -> Unit) {
    Text(stringResource(R.string.drive_permission_message), color = MaterialTheme.colorScheme.error)
    OutlinedButton(onClick = onAllow, enabled = enabled) { Text(stringResource(R.string.backup_permission_action)) }
}

@Composable
private fun AutoBackupChoice(settings: AutoBackupSettings, isHeld: Boolean, actions: BackupActions) {
    SectionHeading(stringResource(R.string.backup_auto_title))
    if (isHeld && settings.interval != AutoBackupInterval.OFF) {
        Text(stringResource(R.string.backup_auto_held), color = MaterialTheme.colorScheme.error)
    }
    if (settings.lastFailed) {
        Text(stringResource(R.string.backup_auto_failed), color = MaterialTheme.colorScheme.error)
    }
    Column(modifier = Modifier.selectableGroup()) {
        AutoBackupInterval.entries.forEach { interval ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = settings.interval == interval,
                        role = Role.RadioButton,
                        onClick = { actions.onIntervalSelected(interval) }
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RadioButton(selected = settings.interval == interval, onClick = null)
                Text(
                    stringResource(
                        when (interval) {
                            AutoBackupInterval.OFF -> R.string.backup_auto_off
                            AutoBackupInterval.DAILY -> R.string.backup_auto_daily
                            AutoBackupInterval.WEEKLY -> R.string.backup_auto_weekly
                        }
                    )
                )
            }
        }
    }
    if (settings.interval != AutoBackupInterval.OFF) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(value = settings.wifiOnly, role = Role.Switch, onValueChange = actions.onWifiOnlyChanged),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = stringResource(R.string.backup_auto_wifi), modifier = Modifier.weight(1f))
            Switch(checked = settings.wifiOnly, onCheckedChange = null)
        }
    }
}

@Composable
private fun DriveBackupList(state: BackupUiState, actions: BackupActions) {
    var restoringId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    SectionHeading(stringResource(R.string.backup_list_title))
    state.backups.forEach { backup ->
        BackupRow(
            backup = backup,
            enabled = state.job == null,
            onRestore = { restoringId = backup.id },
            onDelete = { deletingId = backup.id }
        )
    }
    when {
        state.isLoadingBackups -> if (state.backups.isEmpty()) ProgressRow(stringResource(R.string.state_loading))

        // Also below a list from before, which may be out of date now
        state.backupsError != null -> {
            // The permission message above already says what is wrong
            if (!state.needsPermission) InlineError(state.backupsError)
            TextButton(onClick = actions.onReload) { Text(stringResource(R.string.action_retry)) }
        }

        state.backups.isEmpty() -> Text(
            text = stringResource(R.string.backup_list_empty),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    state.backups.firstOrNull { it.id == restoringId }?.let { backup ->
        ConfirmDialog(
            title = stringResource(R.string.restore_confirm_title),
            message = stringResource(R.string.restore_confirm_message, formatDateTime(backup.timestamp), BackupRepository.KEEP_REPLACED_DATA_DAYS),
            confirmLabel = stringResource(R.string.restore_confirm),
            destructive = true,
            onConfirm = {
                restoringId = null
                actions.onRestore(backup.id)
            },
            onDismiss = { restoringId = null }
        )
    }
    state.backups.firstOrNull { it.id == deletingId }?.let { backup ->
        ConfirmDialog(
            title = stringResource(R.string.backup_delete_title),
            message = stringResource(R.string.backup_delete_message, formatDateTime(backup.timestamp)),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                deletingId = null
                actions.onDelete(backup.id)
            },
            onDismiss = { deletingId = null }
        )
    }
}

@Composable
internal fun BackupRow(backup: DriveBackupInfo, enabled: Boolean, onRestore: () -> Unit, onDelete: (() -> Unit)? = null) {
    val date = formatDateTime(backup.timestamp)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = date, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = Formatter.formatShortFileSize(LocalContext.current, backup.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val restoreDescription = stringResource(R.string.cd_backup_restore, date)
        TextButton(
            onClick = onRestore,
            enabled = enabled,
            // Every row has this button: say which backup it restores
            modifier = Modifier.semantics { contentDescription = restoreDescription }
        ) { Text(stringResource(R.string.restore_confirm)) }
        if (onDelete != null) {
            IconButton(onClick = onDelete, enabled = enabled) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_backup_delete, date))
            }
        }
    }
}
