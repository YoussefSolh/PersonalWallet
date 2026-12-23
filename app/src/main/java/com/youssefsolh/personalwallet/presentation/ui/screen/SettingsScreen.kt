package com.youssefsolh.personalwallet.presentation.ui.screen

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.viewmodel.SettingsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.SettingsViewModel

/** What the settings screen can ask for. */
class SettingsActions(
    val onOpenCategories: () -> Unit = {},
    val onOpenCurrencies: () -> Unit = {},
    val onThemeSelected: (ThemeMode) -> Unit = {},
    val onAppLockToggled: (enable: Boolean) -> Unit = {},
    val onLoadBackups: () -> Unit = {},
    val onBackUp: () -> Unit = {},
    val onRestore: (fileId: String) -> Unit = {},
    val onDeleteBackup: (fileId: String) -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onDeleteAllData: (alsoDriveBackups: Boolean) -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

private enum class SettingsDialog { THEME, BACKUPS, SIGN_OUT, DELETE_DATA }

@Composable
fun SettingsScreen(
    onNavigateToCategories: () -> Unit,
    onNavigateToCurrencies: () -> Unit,
    onSignedOut: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val currentOnSignedOut by rememberUpdatedState(onSignedOut)

    // Checked again on return: a screen lock may have been set up in the device's settings
    var lockAvailable by remember { mutableStateOf(AppLock.isAvailable(context)) }
    LifecycleResumeEffect(Unit) {
        lockAvailable = AppLock.isAvailable(context)
        onPauseOrDispose { }
    }
    LaunchedEffect(state.isSignedOut) {
        if (state.isSignedOut) currentOnSignedOut()
    }

    val turnOnTitle = stringResource(R.string.settings_lock_turn_on)
    val turnOffTitle = stringResource(R.string.settings_lock_turn_off)
    SettingsContent(
        state = state,
        lockAvailable = lockAvailable && activity != null,
        actions = SettingsActions(
            onOpenCategories = onNavigateToCategories,
            onOpenCurrencies = onNavigateToCurrencies,
            onThemeSelected = viewModel::setThemeMode,
            onAppLockToggled = { enable ->
                // Turning it off needs the device lock as well, so nobody else can do it
                if (activity != null) {
                    AppLock.authenticate(
                        activity = activity,
                        title = if (enable) turnOnTitle else turnOffTitle,
                        onSuccess = {
                            AppLock.markUnlocked()
                            viewModel.setAppLockEnabled(enable)
                        },
                        onError = viewModel::onLockPromptFailed
                    )
                }
            },
            onLoadBackups = viewModel::loadAvailableBackups,
            onBackUp = viewModel::createBackup,
            onRestore = viewModel::restoreBackup,
            onDeleteBackup = viewModel::deleteBackup,
            onSignOut = viewModel::signOut,
            onDeleteAllData = viewModel::deleteAllData,
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** The settings screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(state: SettingsUiState, lockAvailable: Boolean, actions: SettingsActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }

    // These two dialogs show the outcome themselves, because a snackbar would be behind them
    val dialogShowsMessage = dialog == SettingsDialog.BACKUPS || dialog == SettingsDialog.DELETE_DATA
    SnackbarMessageEffect(
        message = if (dialogShowsMessage) null else state.message,
        snackbarHostState = snackbarHostState,
        onConsumed = actions.onMessageShown
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { TopAppBar(title = { Text(stringResource(R.string.settings_title)) }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsSection(stringResource(R.string.settings_section_account))
            SettingsRow(
                title = stringResource(if (state.isGuest) R.string.settings_guest else R.string.settings_google_account),
                subtitle = state.accountEmail ?: stringResource(R.string.settings_guest_hint)
            )
            SettingsRow(
                title = stringResource(R.string.settings_sign_out),
                subtitle = stringResource(
                    if (state.isGuest) R.string.settings_sign_out_guest_hint else R.string.settings_sign_out_hint
                ),
                onClick = { dialog = SettingsDialog.SIGN_OUT }
            )

            HorizontalDivider()
            SettingsSection(stringResource(R.string.settings_section_app))
            SettingsRow(
                title = stringResource(R.string.settings_theme),
                subtitle = stringResource(themeLabel(state.themeMode)),
                onClick = { dialog = SettingsDialog.THEME }
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_lock),
                subtitle = stringResource(
                    when {
                        !lockAvailable -> R.string.settings_lock_unavailable
                        state.appLockEnabled -> R.string.settings_lock_on
                        else -> R.string.settings_lock_off
                    }
                ),
                checked = state.appLockEnabled,
                enabled = lockAvailable,
                onCheckedChange = actions.onAppLockToggled
            )
            SettingsRow(
                title = stringResource(R.string.settings_categories),
                subtitle = stringResource(R.string.settings_categories_hint),
                onClick = actions.onOpenCategories
            )
            SettingsRow(
                title = stringResource(R.string.settings_currencies),
                subtitle = state.defaultCurrency?.let { stringResource(R.string.settings_currencies_default, it) }
                    ?: stringResource(R.string.settings_currencies_hint),
                onClick = actions.onOpenCurrencies
            )

            HorizontalDivider()
            SettingsSection(stringResource(R.string.settings_section_data))
            SettingsRow(
                title = stringResource(R.string.settings_backup),
                subtitle = when {
                    state.isGuest -> stringResource(R.string.settings_backup_guest)
                    state.lastBackupTimestamp != null ->
                        stringResource(R.string.settings_backup_last, formatDateTime(state.lastBackupTimestamp))
                    else -> stringResource(R.string.settings_backup_none)
                },
                onClick = if (state.isGuest) null else ({ dialog = SettingsDialog.BACKUPS })
            )
            SettingsRow(
                title = stringResource(R.string.settings_delete_data),
                subtitle = stringResource(R.string.settings_delete_data_hint),
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { dialog = SettingsDialog.DELETE_DATA }
            )

            HorizontalDivider()
            SettingsSection(stringResource(R.string.settings_section_about))
            SettingsRow(
                title = stringResource(R.string.app_name),
                subtitle = stringResource(R.string.settings_version, state.versionName, state.versionCode)
            )
        }
    }

    when (dialog) {
        SettingsDialog.THEME -> ThemeDialog(
            selected = state.themeMode,
            onSelected = {
                actions.onThemeSelected(it)
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        SettingsDialog.BACKUPS -> BackupsDialog(
            state = state,
            actions = actions,
            onDismiss = {
                actions.onMessageShown()
                dialog = null
            }
        )

        SettingsDialog.SIGN_OUT -> ConfirmDialog(
            title = stringResource(R.string.sign_out_title),
            message = stringResource(R.string.sign_out_message),
            confirmLabel = stringResource(R.string.settings_sign_out),
            onConfirm = {
                dialog = null
                actions.onSignOut()
            },
            onDismiss = { dialog = null }
        )

        SettingsDialog.DELETE_DATA -> DeleteDataDialog(
            state = state,
            onDelete = actions.onDeleteAllData,
            onDismiss = {
                actions.onMessageShown()
                dialog = null
            }
        )

        null -> Unit
    }
}

private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
    ThemeMode.SYSTEM -> R.string.theme_system
}

@Composable
private fun SettingsSection(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

@Composable
private fun SettingsLabels(title: String, subtitle: String, modifier: Modifier = Modifier, titleColor: Color = Color.Unspecified) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    titleColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null
) {
    val interaction = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier.semantics(mergeDescendants = true) { }
    }
    SettingsLabels(
        title = title,
        subtitle = subtitle,
        titleColor = titleColor,
        modifier = Modifier
            .fillMaxWidth()
            .then(interaction)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsLabels(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
        // The whole row is the control, so the switch itself takes no taps
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun ThemeDialog(selected: ThemeMode, onSelected: (ThemeMode) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_theme)) },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = mode == selected,
                                role = Role.RadioButton,
                                onClick = { onSelected(mode) }
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = mode == selected, onClick = null)
                        Text(text = stringResource(themeLabel(mode)), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/** Makes a backup, and lists the ones on Google Drive to restore or delete. */
@Composable
private fun BackupsDialog(state: SettingsUiState, actions: SettingsActions, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { actions.onLoadBackups() }

    var restoringId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = state.isBusyWithBackups

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.settings_backup)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.backup_message, BackupRepository.KEEP_BACKUPS))
                when {
                    state.isBackingUp -> ProgressRow(stringResource(R.string.backup_progress))
                    state.isRestoring -> ProgressRow(stringResource(R.string.restore_progress))
                    state.isDeletingBackup -> ProgressRow(stringResource(R.string.backup_delete_progress))
                    state.message != null -> DialogMessage(state.message)
                }
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.backup_list_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() }
                )
                when {
                    state.availableBackups.isNotEmpty() -> state.availableBackups.forEach { backup ->
                        BackupRow(
                            backup = backup,
                            enabled = !busy,
                            onRestore = { restoringId = backup.id },
                            onDelete = { deletingId = backup.id }
                        )
                    }

                    state.isLoadingBackups -> ProgressRow(stringResource(R.string.state_loading))

                    state.backupsError != null -> {
                        InlineError(state.backupsError)
                        TextButton(onClick = actions.onLoadBackups) { Text(stringResource(R.string.action_retry)) }
                    }

                    else -> Text(
                        text = stringResource(R.string.backup_list_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = actions.onBackUp, enabled = !busy) { Text(stringResource(R.string.backup_now)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_close)) }
        }
    )

    state.availableBackups.firstOrNull { it.id == restoringId }?.let { backup ->
        ConfirmDialog(
            title = stringResource(R.string.restore_confirm_title),
            message = stringResource(R.string.restore_confirm_message, formatDateTime(backup.timestamp)),
            confirmLabel = stringResource(R.string.restore_confirm),
            destructive = true,
            onConfirm = {
                restoringId = null
                actions.onRestore(backup.id)
            },
            onDismiss = { restoringId = null }
        )
    }
    state.availableBackups.firstOrNull { it.id == deletingId }?.let { backup ->
        ConfirmDialog(
            title = stringResource(R.string.backup_delete_title),
            message = stringResource(R.string.backup_delete_message, formatDateTime(backup.timestamp)),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                deletingId = null
                actions.onDeleteBackup(backup.id)
            },
            onDismiss = { deletingId = null }
        )
    }
}

@Composable
private fun DialogMessage(message: UiText) {
    Text(
        text = message.asString(),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun BackupRow(backup: DriveBackupInfo, enabled: Boolean, onRestore: () -> Unit, onDelete: () -> Unit) {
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
        TextButton(onClick = onRestore, enabled = enabled) { Text(stringResource(R.string.restore_confirm)) }
        IconButton(onClick = onDelete, enabled = enabled) {
            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_backup_delete, date))
        }
    }
}

/** Deleting everything can't be undone, so the word has to be typed first. */
@Composable
private fun DeleteDataDialog(state: SettingsUiState, onDelete: (alsoDrive: Boolean) -> Unit, onDismiss: () -> Unit) {
    var alsoDrive by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    val word = stringResource(R.string.delete_data_word)
    val busy = state.isDeletingData || state.isSignedOut

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.delete_data_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.delete_data_message))
                if (!state.isGuest) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = alsoDrive,
                                enabled = !busy,
                                role = Role.Checkbox,
                                onValueChange = { alsoDrive = it }
                            )
                    ) {
                        Checkbox(checked = alsoDrive, onCheckedChange = null, enabled = !busy)
                        Text(stringResource(R.string.delete_data_drive))
                    }
                }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(stringResource(R.string.delete_data_type_word, word)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                if (busy) {
                    ProgressRow(stringResource(R.string.delete_data_progress))
                } else {
                    state.message?.let { InlineError(it) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && typed.trim().equals(word, ignoreCase = true),
                onClick = { onDelete(alsoDrive) }
            ) {
                Text(
                    text = stringResource(R.string.delete_data_confirm),
                    color = if (!busy && typed.trim().equals(word, ignoreCase = true)) {
                        MaterialTheme.colorScheme.error
                    } else {
                        Color.Unspecified
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
