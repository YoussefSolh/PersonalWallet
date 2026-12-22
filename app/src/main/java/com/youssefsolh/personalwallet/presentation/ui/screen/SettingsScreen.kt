package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.viewmodel.SettingsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToCategories: () -> Unit = {},
    onNavigateToCurrencies: () -> Unit = {},
    onNavigateToDebts: () -> Unit = {},
    onNavigateToReports: () -> Unit = {},
    onSignOut: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val snackbarHostState = remember { SnackbarHostState() }

    var showBackupDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showDeleteDataDialog by remember { mutableStateOf(false) }
    var backupToRestore by remember { mutableStateOf<DriveBackupInfo?>(null) }
    var backupToDelete by remember { mutableStateOf<DriveBackupInfo?>(null) }

    LaunchedEffect(uiState.successMessage, uiState.errorMessage) {
        val message = uiState.errorMessage ?: uiState.successMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessages()
        }
    }

    val lockAvailable = remember { AppLock.isAvailable(context) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
        ) {
            SectionHeader("Account")
            SettingsItem(
                title = if (uiState.isGuest) "Guest" else "Google account",
                subtitle = uiState.accountEmail ?: "Data stays on this device and is not backed up"
            )
            HorizontalDivider()

            SectionHeader("App")
            SettingsItem(
                title = "Theme",
                subtitle = when (uiState.themeMode) {
                    ThemeMode.LIGHT -> "Light mode"
                    ThemeMode.DARK -> "Dark mode"
                    ThemeMode.SYSTEM -> "Follow system"
                },
                onClick = { showThemeDialog = true }
            )
            HorizontalDivider()

            SwitchItem(
                title = "App lock",
                subtitle = when {
                    !lockAvailable -> "Set up a screen lock on this device to use this"
                    uiState.appLockEnabled -> "Asks for fingerprint, face or device PIN"
                    else -> "Off"
                },
                checked = uiState.appLockEnabled,
                enabled = lockAvailable && activity != null,
                onCheckedChange = { enable ->
                    // Both turning on and off need the device lock, so nobody else can change it
                    activity?.let {
                        AppLock.authenticate(
                            it,
                            title = if (enable) "Turn on app lock" else "Turn off app lock",
                            onSuccess = {
                                AppLock.markUnlocked()
                                viewModel.setAppLockEnabled(enable)
                            }
                        )
                    }
                }
            )
            HorizontalDivider()

            SettingsItem(
                title = "Categories",
                subtitle = "Manage transaction categories",
                onClick = onNavigateToCategories
            )
            HorizontalDivider()

            SettingsItem(
                title = "Currencies",
                subtitle = if (uiState.defaultCurrency.isNotEmpty()) {
                    "Default: ${uiState.defaultCurrency} · exchange rates"
                } else {
                    "Manage currencies and exchange rates"
                },
                onClick = onNavigateToCurrencies
            )
            HorizontalDivider()

            SettingsItem(
                title = "Debts",
                subtitle = "View and settle open debts",
                onClick = onNavigateToDebts
            )
            HorizontalDivider()

            SettingsItem(
                title = "Reports",
                subtitle = "Income, expenses and spending by category",
                onClick = onNavigateToReports
            )
            HorizontalDivider()

            SectionHeader("Data")
            SettingsItem(
                title = "Backup & restore",
                subtitle = when {
                    uiState.isGuest -> "Sign in with Google to back up to your Drive"
                    uiState.lastBackupTimestamp != null ->
                        "Last backup: ${SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(uiState.lastBackupTimestamp!!))}"
                    else -> "No backup yet"
                },
                onClick = { if (!uiState.isGuest) showBackupDialog = true }
            )
            HorizontalDivider()

            SettingsItem(
                title = "Sign out",
                subtitle = if (uiState.isGuest) "Leave guest mode. Your data stays on this device." else "Sign out of your account",
                onClick = { showSignOutDialog = true }
            )
            HorizontalDivider()

            SettingsItem(
                title = "Delete all my data",
                subtitle = "Permanently remove your wallets and transactions",
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { showDeleteDataDialog = true }
            )
            HorizontalDivider()

            SectionHeader("About")
            SettingsItem(
                title = "Personal Wallet",
                subtitle = "Version ${uiState.versionName} (${uiState.versionCode})"
            )
        }
    }

    if (showBackupDialog) {
        LaunchedEffect(Unit) { viewModel.loadAvailableBackups() }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Backup & restore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Backups are saved to a private app folder in your Google Drive. The newest 5 are kept.")
                    if (uiState.isBackingUp) ProgressRow("Creating backup...")
                    HorizontalDivider()
                    Text("Your backups", style = MaterialTheme.typography.titleSmall)
                    when {
                        uiState.isLoadingBackups -> ProgressRow("Loading backups...")
                        uiState.isRestoring -> ProgressRow("Restoring data...")
                        uiState.availableBackups.isNullOrEmpty() -> Text(
                            "No backups found",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        else -> LazyColumn(
                            modifier = Modifier.heightIn(max = 240.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(uiState.availableBackups!!, key = { it.id }) { backup ->
                                BackupItem(
                                    backup = backup,
                                    onRestore = { backupToRestore = backup },
                                    onDelete = { backupToDelete = backup }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.createBackup() },
                    enabled = !uiState.isBackingUp && !uiState.isRestoring
                ) { Text("Back up now") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text("Close") }
            }
        )
    }

    backupToRestore?.let { backup ->
        AlertDialog(
            onDismissRequest = { backupToRestore = null },
            title = { Text("Restore this backup?") },
            text = {
                Text(
                    "Your wallets, transactions and categories on this device will be replaced with the backup from " +
                        "${formatBackupDate(backup.timestamp)}. Anything added since then will be lost."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    backupToRestore = null
                    viewModel.restoreBackup(backup.id)
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { backupToRestore = null }) { Text("Cancel") } }
        )
    }

    backupToDelete?.let { backup ->
        AlertDialog(
            onDismissRequest = { backupToDelete = null },
            title = { Text("Delete this backup?") },
            text = { Text("The backup from ${formatBackupDate(backup.timestamp)} will be removed from your Google Drive.") },
            confirmButton = {
                TextButton(onClick = {
                    backupToDelete = null
                    viewModel.deleteBackup(backup.id)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { backupToDelete = null }) { Text("Cancel") } }
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Sign out") },
            text = { Text("Your data stays on this device and comes back when you sign in again.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.signOut(onSignOut)
                    showSignOutDialog = false
                }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { showSignOutDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteDataDialog) {
        var alsoDrive by remember { mutableStateOf(false) }
        var confirmText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!uiState.isDeletingData) showDeleteDataDialog = false },
            title = { Text("Delete all my data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "All your wallets, transactions and custom categories on this device are deleted for good, " +
                            "and you are signed out."
                    )
                    if (!uiState.isGuest) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { alsoDrive = !alsoDrive }
                        ) {
                            Checkbox(checked = alsoDrive, onCheckedChange = { alsoDrive = it })
                            Text("Also delete my Google Drive backups")
                        }
                    }
                    OutlinedTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it },
                        label = { Text("Type DELETE to confirm") },
                        singleLine = true
                    )
                    if (uiState.isDeletingData) ProgressRow("Deleting...")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = confirmText.trim() == "DELETE" && !uiState.isDeletingData,
                    onClick = {
                        viewModel.deleteAllData(alsoDrive) {
                            showDeleteDataDialog = false
                            onSignOut()
                        }
                    }
                ) { Text("Delete everything", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isDeletingData,
                    onClick = { showDeleteDataDialog = false }
                ) { Text("Cancel") }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Choose theme") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(ThemeMode.LIGHT, "Light", "Always use light theme"),
                        Triple(ThemeMode.DARK, "Dark", "Always use dark theme"),
                        Triple(ThemeMode.SYSTEM, "System", "Follow system settings")
                    ).forEach { (mode, title, subtitle) ->
                        ThemeOption(
                            title = title,
                            subtitle = subtitle,
                            selected = uiState.themeMode == mode,
                            onClick = {
                                viewModel.setThemeMode(mode)
                                showThemeDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showThemeDialog = false }) { Text("Cancel") } }
        )
    }
}

private fun formatBackupDate(timestamp: Long): String =
    SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
    )
}

@Composable
private fun ProgressRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

@Composable
private fun SettingsItem(
    title: String,
    subtitle: String,
    titleColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = titleColor)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun ThemeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BackupItem(
    backup: DriveBackupInfo,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatBackupDate(backup.timestamp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${maxOf(1L, backup.size / 1024)} KB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onRestore) { Text("Restore") }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete backup")
            }
        }
    }
}
