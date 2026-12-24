package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R

/** Asks before doing something. A [destructive] action has its button in the error colour. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        // With large text a long message does not fit, and the dialog would cut it off
        text = { Text(message, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/** A small spinner with what is going on next to it. Screen readers announce it when it appears. */
@Composable
fun ProgressRow(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** An error inside a dialog or a form, read out by screen readers when it appears. */
@Composable
fun InlineError(error: UiText, modifier: Modifier = Modifier) {
    Text(
        text = error.asString(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/**
 * Asks whether the wallets created on this device without an account should move to the
 * signed-in one. It has to be answered, so a tap outside does not close it.
 */
@Composable
fun MoveDataDialog(
    walletCount: Int,
    email: String,
    onMove: () -> Unit,
    onKeepSeparate: () -> Unit,
    isMoving: Boolean = false,
    error: UiText? = null
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.move_data_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(pluralStringResource(R.plurals.move_data_message, walletCount, walletCount, email))
                if (error != null) InlineError(error)
                if (isMoving) ProgressRow(stringResource(R.string.move_data_progress))
            }
        },
        confirmButton = {
            TextButton(onClick = onMove, enabled = !isMoving) {
                Text(stringResource(if (error != null) R.string.action_retry else R.string.move_data_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepSeparate, enabled = !isMoving) {
                Text(stringResource(R.string.move_data_keep))
            }
        }
    )
}
