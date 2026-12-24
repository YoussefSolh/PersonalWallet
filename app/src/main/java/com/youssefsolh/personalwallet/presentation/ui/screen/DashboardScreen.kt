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
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.MoveDataDialog
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletListViewModel

@Composable
fun DashboardScreen(
    onOpenWallet: (String) -> Unit,
    onAddWallet: () -> Unit,
    onOpenTransactions: () -> Unit,
    viewModel: WalletListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    DashboardContent(
        state = uiState,
        onOpenWallet = onOpenWallet,
        onAddWallet = onAddWallet,
        onRetry = viewModel::refresh,
        onOpenTransactions = onOpenTransactions,
        onMoveDataAnswered = viewModel::onMoveDataAnswered
    )
}

/** The home screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardContent(
    state: WalletListUiState,
    onOpenWallet: (String) -> Unit,
    onAddWallet: () -> Unit,
    onRetry: () -> Unit,
    onOpenTransactions: () -> Unit = {},
    onMoveDataAnswered: (move: Boolean) -> Unit = {}
) {
    state.moveDataQuestion?.let { question ->
        MoveDataDialog(
            walletCount = question.walletCount,
            email = question.email,
            isMoving = question.isMoving,
            error = question.error,
            onMove = { onMoveDataAnswered(true) },
            onKeepSeparate = { onMoveDataAnswered(false) }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.app_name)) })
        },
        floatingActionButton = {
            if (!state.isLoading && state.error == null) {
                AddButton(label = stringResource(R.string.dashboard_add_wallet), onClick = onAddWallet)
            }
        }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.error != null -> ErrorState(
                message = state.error.asString(),
                modifier = Modifier.padding(padding),
                onRetry = onRetry
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                // Room at the bottom so the last wallet is not hidden behind the button
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "header") {
                    DashboardHeader(state)
                }

                if (state.wallets.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = Icons.Default.AccountBalanceWallet,
                            title = stringResource(R.string.dashboard_empty_title),
                            message = stringResource(R.string.dashboard_empty_message)
                        )
                    }
                } else {
                    items(state.wallets, key = { it.id }) { wallet ->
                        WalletRow(wallet = wallet, onClick = { onOpenWallet(wallet.id) })
                    }
                    item(key = "transactions") {
                        TextButton(onClick = onOpenTransactions, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.transactions_title))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardHeader(state: WalletListUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val user = state.currentUser
        if (user != null) {
            val name = if (user.isGuest) {
                stringResource(R.string.dashboard_guest_name)
            } else {
                user.displayName?.takeIf { it.isNotBlank() } ?: user.email
            }
            Text(
                text = stringResource(R.string.dashboard_welcome, name),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }
            )
        }

        val total = formatMoney(state.totalBalance.amount, state.defaultCurrency?.unit ?: MoneyUnit(symbol = ""))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    // Read out as one item: "Total balance, $1,234.50"
                    .semantics(mergeDescendants = true) { },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.dashboard_total_balance),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = total,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold
                )
                state.defaultCurrency?.let { currency ->
                    Text(
                        text = stringResource(R.string.dashboard_total_balance_in, currency.code),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                WithoutRateNote(
                    names = state.totalBalance.leftOut.map { "${it.name} (${it.currency})" },
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center
                )
            }
        }

        SectionHeading(stringResource(R.string.dashboard_wallets))
    }
}

@Composable
private fun WalletRow(wallet: Wallet, onClick: () -> Unit) {
    val balance = formatMoney(wallet.balance, wallet.unit)
    val description = stringResource(R.string.wallet_row_description, wallet.name, wallet.currency, balance)
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = wallet.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = wallet.currency,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = balance,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
