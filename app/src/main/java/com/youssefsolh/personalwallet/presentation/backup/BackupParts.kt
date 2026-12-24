package com.youssefsolh.personalwallet.presentation.backup

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock

/**
 * Opens a screen of the system that comes back with an answer, without locking the app meanwhile. Some devices, such
 * as those for a television, have none for folders and files; then [onNothingThere] is called.
 */
internal fun leaving(onNothingThere: () -> Unit = {}, open: () -> Unit) {
    AppLock.expectReturn()
    try {
        open()
    } catch (e: ActivityNotFoundException) {
        // Nothing has covered the app
        AppLock.onAppInFront()
        onNothingThere()
    }
}

/**
 * For choosing a folder in the system's picker. The result opens it, in the folder given if that is still there. The
 * user can then choose the same one again with a single tap.
 */
@Composable
internal fun rememberFolderPicker(onChosen: (Uri) -> Unit, onNoPicker: () -> Unit): (startIn: Uri?) -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) onChosen(uri) }
    return { startIn ->
        // The address of a folder that was chosen is not one that the picker can start in
        val start = startIn?.let { DocumentsContract.buildDocumentUriUsingTree(it, DocumentsContract.getTreeDocumentId(it)) }
        leaving(onNoPicker) { picker.launch(start) }
    }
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

/** A part of the screens about backups, in a frame of its own. */
@Composable
internal fun BackupCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(title)
            content()
        }
    }
}

/** Google wants the user to allow access again, after a long time or because the user took it away. */
@Composable
internal fun DrivePermission(enabled: Boolean, onAllow: () -> Unit) {
    Text(stringResource(R.string.drive_permission_message), color = MaterialTheme.colorScheme.error)
    OutlinedButton(onClick = onAllow, enabled = enabled) { Text(stringResource(R.string.backup_permission_action)) }
}

/** One backup to restore, and to delete if there is an [onDelete]. */
@Composable
internal fun BackupRow(backup: StoredBackup, enabled: Boolean, onRestore: () -> Unit, onDelete: (() -> Unit)? = null) {
    val date = formatDateTime(backup.time)
    val size = Formatter.formatShortFileSize(LocalContext.current, backup.size)
    val origin = stringResource(if (backup.isOwn) R.string.backup_from_this_device else R.string.backup_from_another_device)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = date, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "$origin · $size",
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
