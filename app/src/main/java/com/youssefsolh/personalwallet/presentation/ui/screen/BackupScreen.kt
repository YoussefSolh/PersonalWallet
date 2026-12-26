package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.BackupArchive
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.folder.ChosenFolder
import com.youssefsolh.personalwallet.data.backup.lock.LockedCopy
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupFlaw
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.presentation.backup.BackupCard
import com.youssefsolh.personalwallet.presentation.backup.ButtonLabel
import com.youssefsolh.personalwallet.presentation.backup.DrivePermission
import com.youssefsolh.personalwallet.presentation.backup.GoogleScreenEffect
import com.youssefsolh.personalwallet.presentation.backup.HealthAction
import com.youssefsolh.personalwallet.presentation.backup.HealthCard
import com.youssefsolh.personalwallet.presentation.backup.flawTexts
import com.youssefsolh.personalwallet.presentation.backup.rememberFolderPicker
import com.youssefsolh.personalwallet.presentation.guide.GuidePlace
import com.youssefsolh.personalwallet.presentation.guide.GuideReady
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.GuideTip
import com.youssefsolh.personalwallet.presentation.guide.GuideTipCard
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockRow
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.messageRes
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupJob
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.PlaceProblem
import com.youssefsolh.personalwallet.presentation.viewmodel.PlaceUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the backup screen can ask for. */
class BackupActions(
    /** For the first time, for another one, or for the same one again. */
    val onChooseFolder: () -> Unit = {},
    val onBackUpToFolder: () -> Unit = {},
    val onFolderIntervalSelected: (AutoBackupInterval) -> Unit = {},
    val onStopFolder: () -> Unit = {},
    /** Also when Google wants to be asked for the permission again. */
    val onConnectDrive: () -> Unit = {},
    val onBackUpToDrive: () -> Unit = {},
    val onDriveIntervalSelected: (AutoBackupInterval) -> Unit = {},
    val onWifiOnlyChanged: (Boolean) -> Unit = {},
    val onDisconnectDrive: () -> Unit = {},
    val onSaveToFile: () -> Unit = {},
    /** The page about the password that backups can be locked with. */
    val onOpenLock: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onReturnPhotos: () -> Unit = {},
    val onUndoRestore: () -> Unit = {},
    val onSaveOtherData: (owner: String) -> Unit = {},
    val onDeleteOtherData: (owner: String) -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun BackupScreen(
    onNavigateBack: () -> Unit,
    onRestore: () -> Unit,
    onOpenLock: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val pickFolder = rememberFolderPicker(viewModel::chooseFolder, viewModel::onNoPicker)
    val fileType = when {
        state.isLocked -> LockedCopy.MIME_TYPE
        state.hasPhotos -> BackupArchive.MIME_TYPE
        else -> BackupFiles.MIME_TYPE
    }
    val saveFile = rememberLauncherForActivityResult(
        remember(fileType) { ActivityResultContracts.CreateDocument(fileType) }
    ) { uri -> if (uri != null) viewModel.saveToFile(uri) }
    // Kept with the screen: the phone may close the app while the file picker is open
    var savedOwner by rememberSaveable { mutableStateOf<String?>(null) }
    val otherFileType = if (state.isLocked) LockedCopy.MIME_TYPE else BackupFiles.MIME_TYPE
    val saveOtherData = rememberLauncherForActivityResult(
        remember(otherFileType) { ActivityResultContracts.CreateDocument(otherFileType) }
    ) { uri ->
        val owner = savedOwner
        if (uri != null && owner != null) viewModel.saveOtherToFile(uri, owner)
    }
    GoogleScreenEffect(state.googleScreen, viewModel::onGoogleScreenOpened, viewModel::onGoogleAnswered)

    BackupContent(
        state = state,
        now = System.currentTimeMillis(),
        onNavigateBack = onNavigateBack,
        lockRow = { BackupLockRow(onOpen = onOpenLock) },
        actions = BackupActions(
            onChooseFolder = { pickFolder(state.chosenFolder?.uri) },
            onBackUpToFolder = viewModel::backUpToFolder,
            onFolderIntervalSelected = viewModel::setFolderInterval,
            onStopFolder = viewModel::stopFolder,
            onConnectDrive = viewModel::connectDrive,
            onBackUpToDrive = viewModel::backUpToDrive,
            onDriveIntervalSelected = viewModel::setDriveInterval,
            onWifiOnlyChanged = viewModel::setWifiOnly,
            onDisconnectDrive = viewModel::disconnectDrive,
            onSaveToFile = {
                if (!leaving { saveFile.launch(backupFileName(System.currentTimeMillis(), fileType)) }) viewModel.onNoPicker()
            },
            onOpenLock = onOpenLock,
            onRestore = onRestore,
            onReturnPhotos = viewModel::returnPhotos,
            onUndoRestore = viewModel::undoRestore,
            onSaveOtherData = { owner ->
                savedOwner = owner
                val name = backupFileName(System.currentTimeMillis(), otherFileType, "other-account-")
                if (!leaving { saveOtherData.launch(name) }) viewModel.onNoPicker()
            },
            onDeleteOtherData = viewModel::deleteOtherData,
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** The same in every language, so the files sort by date. */
private fun backupFileName(now: Long, type: String, what: String = ""): String {
    val end = when (type) {
        LockedCopy.MIME_TYPE -> "-locked." + LockedCopy.EXTENSION
        BackupArchive.MIME_TYPE -> ".zip"
        else -> ".json"
    }
    return BuildConfig.PLAIN_NAME + "-" + what + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now)) + end
}

/** The backup screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupContent(
    state: BackupUiState,
    now: Long,
    actions: BackupActions,
    onNavigateBack: () -> Unit,
    lockRow: @Composable () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val enabled = state.job == null
    if (state.health != null) GuideReady(GuidePlace.BACKUP)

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
                .inTheMiddle()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GuideTipCard(GuideTip.BACKUP)
            state.job?.let { ProgressRow(stringResource(it.progressRes())) }

            val isOnlyOnThisPhone = state.isOnlyOnThisPhone(now)
            state.health?.let { health ->
                Box(Modifier.guideTarget(GuideTarget.BACKUP_STATE)) {
                    HealthCard(
                        health = health,
                        flaws = state.flaws,
                        folderName = state.chosenFolder?.name,
                        isOnlyOnThisPhone = isOnlyOnThisPhone,
                        isAutomatic = state.chosenFolder != null && state.folder.isAutomatic || state.driveAccount != null && state.drive.isAutomatic,
                        now = now,
                        enabled = enabled,
                        action = helpFor(health.warning, state, actions)
                    )
                }
            }
            UndoCard(state, enabled, actions.onUndoRestore)
            PhotoReturnCard(state, actions.onReturnPhotos)

            Box(Modifier.guideTarget(GuideTarget.BACKUP_FOLDER)) { FolderCard(state, isOnlyOnThisPhone, enabled, actions) }
            Box(Modifier.guideTarget(GuideTarget.BACKUP_DRIVE)) { DriveCard(state, enabled, actions) }
            FileCard(state, enabled, actions.onSaveToFile)
            Box(Modifier.guideTarget(GuideTarget.BACKUP_PASSWORD)) { lockRow() }
            BackupCard(stringResource(R.string.restore_start_title)) {
                Text(stringResource(R.string.restore_message))
                Hint(stringResource(R.string.backup_newest_kept, BackupRepository.KEEP_BACKUPS))
                QuietButton(onClick = actions.onRestore, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    ButtonLabel(R.string.restore_choose)
                }
            }

            OtherAccountCards(state.otherAccounts, state.otherFlaws, enabled, actions)
        }
    }
}

/** Nobody should take a backup for safe that would be lost together with the phone. That is said at the top then. */
private fun BackupUiState.isOnlyOnThisPhone(now: Long): Boolean {
    if (chosenFolder?.isOnThisPhone != true || health?.newest?.place != BackupPlace.FOLDER) return false
    val others = listOfNotNull(lastFile, drive.times.madeAt.takeIf { driveAccount != null })
    return others.none { now - it <= RECENT_MILLIS }
}

private const val RECENT_MILLIS = 30L * 24 * 60 * 60 * 1000

/** What the button of the first card does about a [warning]. */
private fun helpFor(warning: BackupWarning?, state: BackupUiState, actions: BackupActions): HealthAction? {
    val toFolder = HealthAction(uiText(R.string.backup_now), actions.onBackUpToFolder)
    val toDrive = HealthAction(uiText(R.string.backup_now), actions.onBackUpToDrive)
    // What was lost should come back, before anything new is saved
    if (warning != null && state.isAutoBackupHeld) return HealthAction(uiText(R.string.restore_choose), actions.onRestore)
    return when (warning) {
        null -> null
        is BackupWarning.NotWorking -> when {
            warning.problem == DomainError.BACKUP_LOCK_NEEDS_PASSWORD ->
                HealthAction(uiText(R.string.backup_password_lost_notice_action), actions.onOpenLock)
            warning.problem in SOLVED_BY_CHOOSING_AGAIN -> HealthAction(uiText(R.string.backup_folder_choose_again), actions.onChooseFolder)
            warning.place == BackupPlace.FOLDER -> toFolder
            state.driveAccount == null -> HealthAction(uiText(R.string.drive_connect), actions.onConnectDrive)
            state.needsPermission || warning.problem == DomainError.DRIVE_PERMISSION_NEEDED ->
                HealthAction(uiText(R.string.backup_permission_action), actions.onConnectDrive)
            else -> toDrive
        }
        BackupWarning.DamagedFile, BackupWarning.None, is BackupWarning.Old -> when {
            state.chosenFolder != null -> toFolder
            state.driveAccount != null -> toDrive
            // It needs no account, and from then on backups are made without a thought
            else -> HealthAction(uiText(R.string.backup_folder_choose), actions.onChooseFolder)
        }
    }
}

/** The first card says why a place has not worked for a while. Then it is not said a second time at the place itself. */
private fun BackupUiState.isToldAtTheTop(place: BackupPlace, reason: DomainError?): Boolean =
    (health?.warning as? BackupWarning.NotWorking)?.let { it.place == place && it.problem == reason } == true

/** When the folder itself is the problem, trying again does not help. */
private val SOLVED_BY_CHOOSING_AGAIN = setOf(DomainError.FOLDER_GONE, DomainError.FOLDER_NOT_ALLOWED, DomainError.FOLDER_NOT_USABLE)

@StringRes
private fun BackupJob.progressRes(): Int = when (this) {
    BackupJob.CONNECTING -> R.string.drive_connecting
    BackupJob.DISCONNECTING -> R.string.drive_disconnecting
    BackupJob.BACKING_UP -> R.string.backup_progress
    BackupJob.CHANGING, BackupJob.SAVING_FILE -> R.string.state_saving
    BackupJob.UNDOING -> R.string.restore_progress
    BackupJob.DELETING_DATA -> R.string.delete_data_progress
}

@Composable
private fun UndoCard(state: BackupUiState, enabled: Boolean, onUndo: () -> Unit) {
    val restoredAt = state.undoableRestore ?: return
    var confirming by rememberSaveable { mutableStateOf(false) }
    BackupCard(stringResource(R.string.restore_undo_title)) {
        Text(stringResource(R.string.restore_undo_message, formatDateTime(restoredAt), BackupRepository.KEEP_REPLACED_DATA_DAYS))
        QuietButton(onClick = { confirming = true }, enabled = enabled) { Text(stringResource(R.string.restore_undo_action)) }
    }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.restore_undo_title),
            message = listOfNotNull(
                stringResource(R.string.restore_undo_confirm),
                if (state.undoSetsReminders) stringResource(R.string.restore_undo_reminders) else null
            ).joinToString("\n\n"),
            confirmLabel = stringResource(R.string.restore_undo_action),
            destructive = true,
            onConfirm = {
                confirming = false
                onUndo()
            },
            onDismiss = { confirming = false }
        )
    }
}

/** While the photos of a restored backup are on their way back, and when something keeps them. */
@Composable
private fun PhotoReturnCard(state: BackupUiState, onTryAgain: () -> Unit) {
    if (state.photoReturn.toCome == 0) return
    BackupCard(stringResource(R.string.photo_return_title)) {
        Text(stringResource(R.string.restore_photos_to_come, state.photoReturn.toCome))
        val problem = state.photoReturn.problem
        if (problem != null) {
            InlineError(uiText(problem.messageRes()))
            QuietButton(onClick = onTryAgain) { Text(stringResource(R.string.action_retry)) }
        } else if (state.photoReturn.isOnlyOverWifi) {
            Hint(stringResource(R.string.photos_wait_for_wifi))
        }
    }
}

@Composable
private fun FolderCard(state: BackupUiState, isOnlyOnThisPhone: Boolean, enabled: Boolean, actions: BackupActions) {
    BackupCard(stringResource(R.string.backup_folder_title)) {
        val folder = state.chosenFolder
        if (folder == null) {
            Text(stringResource(R.string.backup_folder_message))
            if (!state.isLocked) Hint(stringResource(R.string.backup_folder_not_encrypted))
            QuietButton(onClick = actions.onChooseFolder, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                ButtonLabel(R.string.backup_folder_choose)
            }
        } else {
            FolderInUse(folder, state, hasHint = folder.isOnThisPhone && !isOnlyOnThisPhone, enabled, actions)
        }
    }
}

@Composable
private fun FolderInUse(folder: ChosenFolder, state: BackupUiState, hasHint: Boolean, enabled: Boolean, actions: BackupActions) {
    var stopping by rememberSaveable { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(R.drawable.symbol_folder), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(text = folder.name, style = MaterialTheme.typography.bodyLarge)
            LastBackup(state.folder)
        }
    }
    val problem = state.folder.shownProblem?.takeIf { !state.isToldAtTheTop(BackupPlace.FOLDER, it.reason) }
    PlaceProblems(problem, state, state.folder)
    if (problem?.reason in SOLVED_BY_CHOOSING_AGAIN) {
        QuietButton(onClick = actions.onChooseFolder, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            ButtonLabel(R.string.backup_folder_choose_again)
        }
    }
    QuietButton(onClick = actions.onBackUpToFolder, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        ButtonLabel(R.string.backup_now)
    }
    IntervalChoice(state.folder.settings.interval, actions.onFolderIntervalSelected)
    if (hasHint) Hint(stringResource(R.string.backup_folder_on_device))
    Column {
        TextButton(onClick = actions.onChooseFolder, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            ButtonLabel(R.string.backup_folder_change)
        }
        TextButton(onClick = { stopping = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            ButtonLabel(R.string.backup_folder_stop)
        }
    }

    if (stopping) {
        ConfirmDialog(
            title = stringResource(R.string.backup_folder_stop_title),
            message = stringResource(R.string.backup_folder_stop_message, ownDirection(folder.name)),
            confirmLabel = stringResource(R.string.backup_folder_stop),
            onConfirm = {
                stopping = false
                actions.onStopFolder()
            },
            onDismiss = { stopping = false }
        )
    }
}

@Composable
private fun DriveCard(state: BackupUiState, enabled: Boolean, actions: BackupActions) {
    BackupCard(stringResource(R.string.backup_drive_title)) {
        if (state.driveAccount == null) {
            if (state.drive.isAutomatic && !state.isToldAtTheTop(BackupPlace.DRIVE, DomainError.DRIVE_NOT_CONNECTED)) {
                Text(stringResource(R.string.drive_auto_stopped), color = MaterialTheme.colorScheme.error)
            }
            Text(stringResource(R.string.drive_connect_message))
            QuietButton(onClick = actions.onConnectDrive, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                ButtonLabel(R.string.drive_connect)
            }
        } else {
            ConnectedDrive(state.driveAccount, state, enabled, actions)
        }
    }
}

@Composable
private fun ConnectedDrive(account: String, state: BackupUiState, enabled: Boolean, actions: BackupActions) {
    var disconnecting by rememberSaveable { mutableStateOf(false) }

    Column {
        Text(text = account, style = MaterialTheme.typography.bodyLarge)
        LastBackup(state.drive, waitsForWifi = state.drive.settings.wifiOnly)
    }
    val problem = state.drive.shownProblem?.takeIf { !state.isToldAtTheTop(BackupPlace.DRIVE, it.reason) }
    when {
        !state.needsPermission -> PlaceProblems(problem, state, state.drive)
        !state.isToldAtTheTop(BackupPlace.DRIVE, DomainError.DRIVE_PERMISSION_NEEDED) ->
            DrivePermission(enabled, onAllow = actions.onConnectDrive)
    }
    QuietButton(onClick = actions.onBackUpToDrive, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        ButtonLabel(R.string.backup_now)
    }
    IntervalChoice(state.drive.settings.interval, actions.onDriveIntervalSelected)
    // Photos are what makes it matter, also when backups are only made by hand
    if (state.drive.isAutomatic || state.hasPhotos) WifiOnly(state.drive.settings.wifiOnly, actions.onWifiOnlyChanged)
    TextButton(onClick = { disconnecting = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        ButtonLabel(R.string.drive_disconnect)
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

@Composable
private fun LastBackup(place: PlaceUiState, waitsForWifi: Boolean = false) {
    val madeAt = place.times.madeAt
    val photosToCome = place.times.photosToCome
    Hint(if (madeAt == null) stringResource(R.string.settings_backup_none) else stringResource(R.string.settings_backup_last, formatDateTime(madeAt)))
    if (photosToCome > 0) {
        Hint(stringResource(R.string.backup_photos_to_come, photosToCome))
        if (waitsForWifi) Hint(stringResource(R.string.photos_wait_for_wifi))
    }
}

/** What keeps the app from making backups by itself in this [place]: that data was lost, or a [problem] with the place. */
@Composable
private fun PlaceProblems(problem: PlaceProblem?, state: BackupUiState, place: PlaceUiState) {
    val isTold = (state.health?.warning as? BackupWarning.NotWorking)?.problem == DomainError.BACKUPS_ON_HOLD
    if (state.isAutoBackupHeld && place.isAutomatic && !isTold) {
        Text(stringResource(R.string.backup_auto_held), color = MaterialTheme.colorScheme.error)
    }
    problem?.let { InlineError(it.text) }
}

@Composable
private fun Hint(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntervalChoice(selected: AutoBackupInterval, onSelected: (AutoBackupInterval) -> Unit) {
    Column {
        Text(text = stringResource(R.string.backup_auto_title), style = MaterialTheme.typography.titleSmall)
        FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AutoBackupInterval.entries.forEach { interval ->
                ChoiceChip(
                    selected = interval == selected,
                    onClick = { onSelected(interval) },
                    label = stringResource(
                        when (interval) {
                            AutoBackupInterval.OFF -> R.string.backup_auto_off
                            AutoBackupInterval.DAILY -> R.string.backup_auto_daily
                            AutoBackupInterval.WEEKLY -> R.string.backup_auto_weekly
                            AutoBackupInterval.MONTHLY -> R.string.backup_auto_monthly
                        }
                    )
                )
            }
        }
    }
}

@Composable
private fun WifiOnly(checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChanged),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = stringResource(R.string.backup_auto_wifi), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun FileCard(state: BackupUiState, enabled: Boolean, onSave: () -> Unit) {
    BackupCard(stringResource(R.string.backup_file_title)) {
        Text(stringResource(if (state.isLocked) R.string.backup_file_message_locked else R.string.backup_file_message))
        if (state.hasPhotos && !state.isLocked) Text(stringResource(R.string.backup_file_with_photos))
        state.lastFile?.let { Hint(stringResource(R.string.backup_file_last, formatDateTime(it))) }
        QuietButton(onClick = onSave, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            ButtonLabel(R.string.backup_file_save)
        }
    }
}

/** The data an earlier version of the app left of other accounts. */
@Composable
private fun OtherAccountCards(accounts: List<OtherAccount>, flaws: Map<String, List<BackupFlaw>>, enabled: Boolean, actions: BackupActions) {
    var deletingOwner by rememberSaveable { mutableStateOf<String?>(null) }
    accounts.forEach { account ->
        BackupCard(stringResource(R.string.other_data_title)) {
            Text(stringResource(R.string.other_data_message, account.walletCount, formatDate(account.lastChange)))
            val missing = flaws[account.owner].orEmpty()
            if (missing.isNotEmpty()) {
                Column(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    flawTexts(missing, advice = R.string.other_data_flaws).forEach { Text(it.asString()) }
                }
            }
            QuietButton(onClick = { actions.onSaveOtherData(account.owner) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                ButtonLabel(R.string.other_data_save)
            }
            TextButton(onClick = { deletingOwner = account.owner }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.other_data_delete),
                    color = if (enabled) MaterialTheme.colorScheme.error else Color.Unspecified
                )
            }
        }
    }
    deletingOwner?.let { owner ->
        ConfirmDialog(
            title = stringResource(R.string.other_data_delete_title),
            message = listOfNotNull(
                stringResource(R.string.other_data_delete_message),
                if (flaws[owner].isNullOrEmpty()) null else stringResource(R.string.other_data_flaws)
            ).joinToString("\n\n"),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                deletingOwner = null
                actions.onDeleteOtherData(owner)
            },
            onDismiss = { deletingOwner = null }
        )
    }
}
