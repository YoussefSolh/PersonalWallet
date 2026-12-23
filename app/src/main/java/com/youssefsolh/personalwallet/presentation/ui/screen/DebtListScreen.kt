package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtRow
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtViewModel

/** What the debts screen can ask for. */
class DebtListActions(
    val onSettle: (debtId: String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun DebtListScreen(viewModel: DebtViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(viewModel) {
        DebtListActions(
            onSettle = viewModel::settle,
            onRetry = viewModel::retry,
            onMessageShown = viewModel::clearMessage
        )
    }
    DebtListContent(state = state, actions = actions)
}

/** The debts screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtListContent(state: DebtUiState, actions: DebtListActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)

    // The debt waiting for a yes or no. Kept by id, so it survives a rotation
    var confirmingId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.debts_title)) })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            state.debts.isEmpty() -> EmptyState(
                icon = Icons.Default.Handshake,
                title = stringResource(R.string.debts_empty_title),
                message = stringResource(R.string.debts_empty_message),
                modifier = Modifier.padding(padding)
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "count") {
                    SectionHeading(
                        pluralStringResource(R.plurals.debts_open_count, state.debts.size, state.debts.size)
                    )
                }
                items(state.debts, key = { it.debt.id }) { row ->
                    DebtCard(
                        row = row,
                        // One settlement at a time
                        settleEnabled = state.settlingId == null,
                        onSettle = { confirmingId = row.debt.id }
                    )
                }
            }
        }
    }

    // Looked up in the current list: a debt settled meanwhile takes its question with it
    val confirming = state.debts.firstOrNull { it.debt.id == confirmingId }
    if (confirming != null) {
        SettleDialog(
            row = confirming,
            onConfirm = {
                confirmingId = null
                actions.onSettle(confirming.debt.id)
            },
            onDismiss = { confirmingId = null }
        )
    }
}

@Composable
private fun DebtCard(row: DebtRow, settleEnabled: Boolean, onSettle: () -> Unit) {
    val debt = row.debt
    val deletedWallet = stringResource(R.string.wallet_deleted_name)
    val title = debt.userDescription.ifEmpty { stringResource(R.string.debts_untitled) }
    val settleDescription = stringResource(R.string.cd_debts_settle, title)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // Read out as one item, before the button that acts on it
                    .semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.debts_route,
                            row.fromWallet?.name ?: deletedWallet,
                            row.toWallet?.name ?: deletedWallet
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatDate(debt.timestamp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatMoney(debt.amount, row.fromWallet?.currencySymbol.orEmpty()),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (row.isCrossCurrency) {
                        // The other wallet's currency: this is the amount that goes back
                        Text(
                            text = stringResource(
                                R.string.debts_received,
                                formatMoney(row.amountToReturn, row.toWallet?.currencySymbol.orEmpty())
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            FilledTonalButton(
                onClick = onSettle,
                enabled = settleEnabled,
                modifier = Modifier
                    .align(Alignment.End)
                    // Every card has this button: say which debt it settles
                    .semantics { contentDescription = settleDescription }
            ) {
                Text(stringResource(R.string.debts_settle))
            }
        }
    }
}

@Composable
private fun SettleDialog(row: DebtRow, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val deletedWallet = stringResource(R.string.wallet_deleted_name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.debts_settle_title)) },
        text = {
            Text(
                stringResource(
                    R.string.debts_settle_message,
                    formatMoney(row.amountToReturn, row.toWallet?.currencySymbol.orEmpty()),
                    row.toWallet?.name ?: deletedWallet,
                    row.fromWallet?.name ?: deletedWallet
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.debts_settle)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
