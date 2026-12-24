package com.youssefsolh.personalwallet.presentation.start

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupCard
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupRow
import com.youssefsolh.personalwallet.presentation.ui.screen.DrivePermission
import com.youssefsolh.personalwallet.presentation.ui.screen.GoogleScreenEffect
import com.youssefsolh.personalwallet.presentation.ui.screen.leaving
import com.youssefsolh.personalwallet.presentation.ui.screen.progressRes
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupViewModel

/** Brings the data of a backup into an app that has none yet, from a file or from Google Drive. */
@Composable
fun RestoreScreen(
    onNavigateBack: () -> Unit,
    onRestored: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnRestored by rememberUpdatedState(onRestored)
    LaunchedEffect(state.isRestored) {
        if (state.isRestored && state.missingPhotos == 0) currentOnRestored()
    }
    // This screen goes away afterwards, so it can't be told later
    if (state.isRestored && state.missingPhotos > 0) {
        AlertDialog(
            onDismissRequest = onRestored,
            text = { Text(stringResource(R.string.restore_done_photos_missing, state.missingPhotos)) },
            confirmButton = { TextButton(onClick = onRestored) { Text(stringResource(R.string.action_ok)) } }
        )
    }

    // Any type: some file apps do not know .json files and would grey them out
    val openFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.restoreFromFile(uri) }
    GoogleScreenEffect(state.googleScreen, viewModel::onGoogleScreenOpened, viewModel::onGoogleAnswered)

    RestoreContent(
        state = state,
        onNavigateBack = onNavigateBack,
        actions = BackupActions(
            onOpenFile = { leaving { openFile.launch(arrayOf("*/*")) } },
            onConnectDrive = viewModel::connectDrive,
            onDisconnectDrive = viewModel::disconnectDrive,
            onRestore = viewModel::restoreFromDrive,
            onReload = viewModel::loadDriveBackups,
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** Drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestoreContent(state: BackupUiState, actions: BackupActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(if (state.isRestored) null else state.message, snackbarHostState, actions.onMessageShown)
    val enabled = state.job == null && !state.isRestored

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.restore_start_title)) },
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
            state.job?.let { ProgressRow(stringResource(it.progressRes())) }

            BackupCard(stringResource(R.string.backup_file_title)) {
                Text(stringResource(R.string.restore_start_file_message))
                Button(onClick = actions.onOpenFile, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.backup_file_restore))
                }
            }

            BackupCard(stringResource(R.string.backup_drive_title)) {
                if (state.driveAccount == null) {
                    Text(stringResource(R.string.restore_start_drive_message))
                    Button(onClick = actions.onConnectDrive, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.drive_connect))
                    }
                } else {
                    BackupsToRestore(state, state.driveAccount, enabled, actions)
                }
            }
        }
    }
}

@Composable
private fun BackupsToRestore(state: BackupUiState, account: String, enabled: Boolean, actions: BackupActions) {
    Text(text = stringResource(R.string.drive_account, account), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (state.needsPermission) DrivePermission(enabled = enabled, onAllow = actions.onConnectDrive)
    state.backups.forEach { backup ->
        BackupRow(backup = backup, enabled = enabled, onRestore = { actions.onRestore(backup.id) })
    }
    when {
        state.isLoadingBackups -> if (state.backups.isEmpty()) ProgressRow(stringResource(R.string.state_loading))

        state.backupsError != null -> {
            // The permission message above already says what is wrong
            if (!state.needsPermission) InlineError(state.backupsError)
            TextButton(onClick = actions.onReload) { Text(stringResource(R.string.action_retry)) }
        }

        state.backups.isEmpty() -> Text(stringResource(R.string.restore_start_drive_empty))
    }
    // The way to another account. Without data there is nothing to be careful about
    TextButton(onClick = actions.onDisconnectDrive, enabled = enabled) { Text(stringResource(R.string.drive_disconnect)) }
}
