package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.presentation.entry.ReceiptReadingRow
import com.youssefsolh.personalwallet.presentation.guide.GuidePlace
import com.youssefsolh.personalwallet.presentation.guide.GuideReady
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.ManualRoute
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.help.Feature
import com.youssefsolh.personalwallet.presentation.help.OpenSourceRoute
import com.youssefsolh.personalwallet.presentation.help.WhatsNewRoute
import com.youssefsolh.personalwallet.presentation.help.rememberContact
import com.youssefsolh.personalwallet.presentation.left.LeftSetting
import com.youssefsolh.personalwallet.presentation.planning.MonthStartSetting
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.icons.IconStyleRow
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import com.youssefsolh.personalwallet.presentation.viewmodel.DataDeletion
import com.youssefsolh.personalwallet.presentation.viewmodel.SettingsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.SettingsViewModel

/** What the settings screen can ask for. */
class SettingsActions(
    val onNavigateBack: () -> Unit = {},
    val onOpenCategories: () -> Unit = {},
    val onOpenTags: () -> Unit = {},
    val onOpenCurrencies: () -> Unit = {},
    val onOpenReminders: () -> Unit = {},
    val onOpenBackup: () -> Unit = {},
    val onOpenImport: () -> Unit = {},
    val onOpenExport: () -> Unit = {},
    val onOpenDeleted: () -> Unit = {},
    val onOpenPrivacy: () -> Unit = {},
    /** To one of the screens behind About, by its route. */
    val onOpenAbout: (route: Any) -> Unit = {},
    /** Null as long as there is no address to write to. */
    val onContact: (() -> Unit)? = null,
    val onThemeSelected: (ThemeMode) -> Unit = {},
    val onLanguageSelected: (AppLanguage?) -> Unit = {},
    val onAppLockToggled: (enable: Boolean) -> Unit = {},
    val onDeleteAllData: (alsoDriveBackups: Boolean) -> Unit = {},
    val onDataDeleted: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

private enum class SettingsDialog { LANGUAGE, THEME, DELETE_DATA }

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToCategories: () -> Unit,
    onNavigateToTags: () -> Unit,
    onNavigateToCurrencies: () -> Unit,
    onNavigateToLeft: () -> Unit,
    onNavigateToReminders: () -> Unit,
    onNavigateToBackup: () -> Unit,
    onNavigateToImport: () -> Unit,
    onNavigateToExport: () -> Unit,
    onNavigateToDeleted: () -> Unit,
    onNavigateToAbout: (route: Any) -> Unit,
    onNavigateToPrivacy: () -> Unit,
    onDataDeleted: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val currentOnDataDeleted by rememberUpdatedState(onDataDeleted)

    // Checked again on return: a screen lock may have been set up in the device's settings
    var lockAvailable by remember { mutableStateOf(AppLock.isAvailable(context)) }
    LifecycleResumeEffect(Unit) {
        lockAvailable = AppLock.isAvailable(context)
        onPauseOrDispose { }
    }
    val view = LocalView.current
    LaunchedEffect(state.deletion) {
        if (state.deletion != null) view.confirmTick()
        // Otherwise the dialog has something left to say first
        if (state.deletion == DataDeletion.DONE) currentOnDataDeleted()
    }

    val turnOnTitle = stringResource(R.string.settings_lock_turn_on)
    val turnOffTitle = stringResource(R.string.settings_lock_turn_off)
    SettingsContent(
        state = state,
        lockAvailable = lockAvailable && activity != null,
        // Changing it rebuilds the activity, so it need not be watched
        language = remember { AppLanguage.current() },
        actions = SettingsActions(
            onNavigateBack = onNavigateBack,
            onOpenCategories = onNavigateToCategories,
            onOpenTags = onNavigateToTags,
            onOpenCurrencies = onNavigateToCurrencies,
            onOpenReminders = onNavigateToReminders,
            onOpenBackup = onNavigateToBackup,
            onOpenImport = onNavigateToImport,
            onOpenExport = onNavigateToExport,
            onOpenDeleted = onNavigateToDeleted,
            onOpenPrivacy = onNavigateToPrivacy,
            onOpenAbout = onNavigateToAbout,
            onContact = rememberContact(),
            onThemeSelected = viewModel::setThemeMode,
            onLanguageSelected = { AppLanguage.choose(context, it) },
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
            onDeleteAllData = viewModel::deleteAllData,
            onDataDeleted = onDataDeleted,
            onMessageShown = viewModel::clearMessage
        ),
        monthStart = {
            MonthStartSetting()
            LeftSetting(onOpen = onNavigateToLeft)
            if (Feature.RECEIPTS_ARE_READ) ReceiptReadingRow()
        },
        lookRows = {
            WallpaperColorsRow()
            IconStyleRow()
        }
    )
}

/** The settings screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    state: SettingsUiState,
    lockAvailable: Boolean,
    actions: SettingsActions,
    language: AppLanguage? = null,
    monthStart: @Composable () -> Unit = {},
    lookRows: @Composable () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    GuideReady(GuidePlace.SETTINGS)

    // That dialog shows the outcome itself, because a snackbar would be behind it
    val dialogShowsMessage = dialog == SettingsDialog.DELETE_DATA
    SnackbarMessageEffect(
        message = if (dialogShowsMessage) null else state.message,
        snackbarHostState = snackbarHostState,
        onConsumed = actions.onMessageShown
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { BackButton(actions.onNavigateBack) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
        ) {
            SettingsSection(stringResource(R.string.settings_section_money))
            SettingsRow(
                title = stringResource(R.string.settings_categories),
                subtitle = stringResource(R.string.settings_categories_hint),
                onClick = actions.onOpenCategories
            )
            SettingsRow(
                title = stringResource(R.string.tags_title),
                subtitle = stringResource(R.string.tags_hint),
                onClick = actions.onOpenTags
            )
            SettingsRow(
                title = stringResource(R.string.settings_currencies),
                subtitle = state.defaultCurrency?.let { stringResource(R.string.settings_currencies_default, it) }
                    ?: stringResource(R.string.settings_currencies_hint),
                onClick = actions.onOpenCurrencies
            )
            monthStart()

            HorizontalDivider()
            SettingsSection(stringResource(R.string.settings_section_app))
            SettingsRow(
                title = stringResource(R.string.settings_language),
                subtitle = stringResource(language?.nameRes ?: R.string.theme_system),
                onClick = { dialog = SettingsDialog.LANGUAGE }
            )
            SettingsRow(
                title = stringResource(R.string.settings_theme),
                subtitle = stringResource(themeLabel(state.themeMode)),
                onClick = { dialog = SettingsDialog.THEME }
            )
            lookRows()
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
            Box(Modifier.guideTarget(GuideTarget.REMINDERS_ROW)) {
                SettingsRow(
                    title = stringResource(R.string.reminders_title),
                    subtitle = stringResource(R.string.reminders_hint),
                    onClick = actions.onOpenReminders
                )
            }

            HorizontalDivider()
            SettingsSection(stringResource(R.string.settings_section_data))
            Box(Modifier.guideTarget(GuideTarget.BACKUP_ROW)) {
                SettingsRow(
                    title = stringResource(R.string.settings_backup),
                    subtitle = when {
                        state.autoBackupFailed -> stringResource(R.string.settings_backup_auto_failed)
                        state.lastBackupTimestamp != null ->
                            stringResource(R.string.settings_backup_last, formatDateTime(state.lastBackupTimestamp))
                        else -> stringResource(R.string.settings_backup_none)
                    },
                    onClick = actions.onOpenBackup
                )
            }
            SettingsRow(
                title = stringResource(R.string.settings_import),
                subtitle = stringResource(R.string.settings_import_hint),
                onClick = actions.onOpenImport
            )
            SettingsRow(
                title = stringResource(R.string.settings_export),
                subtitle = stringResource(R.string.settings_export_hint),
                onClick = actions.onOpenExport
            )
            SettingsRow(
                title = stringResource(R.string.deleted_title),
                subtitle = stringResource(R.string.deleted_settings_hint),
                onClick = actions.onOpenDeleted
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
                title = stringResource(R.string.manual_title),
                subtitle = stringResource(R.string.manual_hint),
                onClick = { actions.onOpenAbout(ManualRoute) }
            )
            SettingsRow(
                title = stringResource(R.string.whats_new_title),
                subtitle = stringResource(R.string.whats_new_hint),
                onClick = { actions.onOpenAbout(WhatsNewRoute) }
            )
            if (actions.onContact != null) {
                SettingsRow(
                    title = stringResource(R.string.contact_title),
                    subtitle = stringResource(R.string.contact_hint),
                    onClick = actions.onContact
                )
            }
            SettingsRow(
                title = stringResource(R.string.settings_privacy),
                subtitle = stringResource(R.string.settings_privacy_hint),
                onClick = actions.onOpenPrivacy
            )
            SettingsRow(
                title = stringResource(R.string.open_source_title),
                subtitle = stringResource(R.string.open_source_hint),
                onClick = { actions.onOpenAbout(OpenSourceRoute) }
            )
            SettingsRow(
                title = stringResource(R.string.app_name),
                subtitle = stringResource(R.string.settings_version, state.versionName, state.versionCode)
            )
        }
    }

    when (dialog) {
        SettingsDialog.LANGUAGE -> ChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = listOf<AppLanguage?>(null) + AppLanguage.entries,
            selected = language,
            label = { stringResource(it?.nameRes ?: R.string.theme_system) },
            onSelected = {
                dialog = null
                actions.onLanguageSelected(it)
            },
            onDismiss = { dialog = null }
        )

        SettingsDialog.THEME -> ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = ThemeMode.entries,
            selected = state.themeMode,
            label = { stringResource(themeLabel(it)) },
            onSelected = {
                actions.onThemeSelected(it)
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        SettingsDialog.DELETE_DATA -> if (state.deletion == DataDeletion.DONE_BUT_PERMISSION_LEFT) {
            PermissionLeftDialog(onClose = actions.onDataDeleted)
        } else {
            DeleteDataDialog(
                state = state,
                onDelete = actions.onDeleteAllData,
                onDismiss = {
                    actions.onMessageShown()
                    dialog = null
                }
            )
        }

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
internal fun SettingsRow(
    title: String,
    subtitle: String,
    titleColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null
) {
    val interaction = if (onClick != null) {
        Modifier.markedWhileOpen(title).clickable(role = Role.Button, onClick = opening(title, onClick))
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
internal fun SettingsSwitchRow(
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

/** Chooses one of a few options. Closes as soon as one is tapped. */
@Composable
internal fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .selectableGroup()
            ) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = option == selected,
                                role = Role.RadioButton,
                                onClick = { onSelected(option) }
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(text = label(option), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/** Deleting everything can't be undone, so the word has to be typed first. */
@Composable
private fun DeleteDataDialog(state: SettingsUiState, onDelete: (alsoDrive: Boolean) -> Unit, onDismiss: () -> Unit) {
    var alsoDrive by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    val word = stringResource(R.string.delete_data_word)
    // The English word always works, for keyboards that cannot write the local one
    val confirmed = listOf(word, "DELETE").any { typed.trim().equals(it, ignoreCase = true) } // not UI text
    val busy = state.isDeletingData || state.deletion != null

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.delete_data_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.delete_data_message))
                if (state.backupFolder != null) Text(stringResource(R.string.delete_data_folder, ownDirection(state.backupFolder)))
                if (state.isDriveConnected) {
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
                    Text(
                        text = stringResource(R.string.delete_data_permission),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                enabled = !busy && confirmed,
                onClick = { onDelete(alsoDrive) }
            ) {
                Text(
                    text = stringResource(R.string.delete_data_confirm),
                    color = if (!busy && confirmed) {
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

/** Everything is deleted. Only taking away the permission for Google Drive is left to the user. */
@Composable
private fun PermissionLeftDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        text = { Text(stringResource(R.string.delete_data_permission_left)) },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_ok)) } }
    )
}
