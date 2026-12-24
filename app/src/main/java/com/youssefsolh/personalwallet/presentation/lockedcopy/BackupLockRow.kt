package com.youssefsolh.personalwallet.presentation.lockedcopy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.presentation.ui.common.asButton

/** The one place on the backup screen that is about the password. [onOpen] opens [BackupLockRoute]. */
@Composable
fun BackupLockRow(onOpen: () -> Unit, viewModel: BackupLockViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackupLockRow(state.lock, onOpen)
}

/** Drawn from the state alone, which is null until the app has looked. */
@Composable
fun BackupLockRow(lock: BackupLockState?, onOpen: () -> Unit) {
    val needsPassword = lock == BackupLockState.NEEDS_PASSWORD
    val colors = MaterialTheme.colorScheme
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth().asButton()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (lock) {
                    BackupLockState.ON -> Icons.Default.Lock
                    BackupLockState.NEEDS_PASSWORD -> Icons.Default.Warning
                    BackupLockState.OFF, null -> Icons.Default.LockOpen
                },
                contentDescription = null,
                tint = if (needsPassword) colors.error else colors.onSurfaceVariant
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = stringResource(R.string.backup_lock_row), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = when (lock) {
                        BackupLockState.OFF -> stringResource(R.string.backup_lock_row_off)
                        BackupLockState.ON -> stringResource(R.string.backup_lock_row_on)
                        BackupLockState.NEEDS_PASSWORD -> stringResource(R.string.backup_lock_row_needs_password)
                        // For a moment only, and the row keeps its height
                        null -> ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (needsPassword) colors.error else colors.onSurfaceVariant
                )
            }
        }
    }
}
