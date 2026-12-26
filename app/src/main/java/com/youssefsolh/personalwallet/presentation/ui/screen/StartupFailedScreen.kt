package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.RecoveryNotice
import com.youssefsolh.personalwallet.presentation.help.ReportAndContact
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.StateIcon
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

/**
 * Shown when the database could not be opened. Nothing has been changed then, so trying again is the main way out.
 * [onStartEmpty] is called only after the user has read what it means. The technical reason goes to the log, and into a
 * report that the user can send.
 */
@Composable
fun StartupFailedContent(
    onRetry: () -> Unit,
    onStartEmpty: () -> Unit,
    modifier: Modifier = Modifier,
    waysToGetHelp: @Composable () -> Unit = { ReportAndContact() }
) {
    var askStartEmpty by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .inTheMiddle()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StateIcon(R.drawable.symbol_error, isError = true)
        Text(
            text = stringResource(R.string.startup_failed_title, stringResource(R.string.app_name)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = stringResource(R.string.startup_failed_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.startup_failed_keep_app),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        waysToGetHelp()
        TextButton(onClick = { askStartEmpty = true }) { Text(stringResource(R.string.startup_start_empty)) }
    }

    if (askStartEmpty) {
        ConfirmDialog(
            title = stringResource(R.string.startup_start_empty_title),
            message = stringResource(R.string.startup_start_empty_message),
            confirmLabel = stringResource(R.string.startup_start_empty),
            onConfirm = {
                askStartEmpty = false
                onStartEmpty()
            },
            onDismiss = { askStartEmpty = false }
        )
    }
}

/** Tells the user once what happened to data that could not be read. It covers the app, so it has to be answered. */
@Composable
fun RecoveryNoticeDialog(notice: RecoveryNotice, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = when (notice) {
            RecoveryNotice.STARTED_EMPTY -> { { Text(stringResource(R.string.recovery_title)) } }
            RecoveryNotice.BROUGHT_BACK -> null
        },
        text = {
            Text(
                text = stringResource(
                    when (notice) {
                        RecoveryNotice.STARTED_EMPTY -> R.string.recovery_message
                        RecoveryNotice.BROUGHT_BACK -> R.string.recovery_brought_back
                    }
                ),
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        }
    )
}

/** For a deletion of all data that the app was closed in, when the rest could not be done at this start either. */
@Composable
fun UnfinishedDeletionDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.deletion_unfinished_title)) },
        text = {
            Text(
                text = stringResource(
                    R.string.deletion_unfinished_message,
                    stringResource(R.string.settings_delete_data),
                    stringResource(R.string.nav_settings)
                ),
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        }
    )
}
