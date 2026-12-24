package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.BalanceMismatch
import com.youssefsolh.personalwallet.presentation.amounts.HideAmountsButton
import com.youssefsolh.personalwallet.presentation.amounts.HideAmountsViewModel
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

/** What the balance check can ask for. */
class BalanceCheckActions(
    val onKeepBalance: (walletId: String) -> Unit = {},
    val onUseHistory: (walletId: String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
    val onAmountsHidden: (hidden: Boolean) -> Unit = {}
)

@Composable
fun BalanceCheckScreen(
    onNavigateBack: () -> Unit,
    viewModel: BalanceCheckViewModel = hiltViewModel(),
    hideAmountsViewModel: HideAmountsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(viewModel) {
        BalanceCheckActions(
            onKeepBalance = viewModel::keepBalance,
            onUseHistory = viewModel::useHistory,
            onRetry = viewModel::retry,
            onMessageShown = viewModel::clearMessage,
            onAmountsHidden = hideAmountsViewModel::setHidden
        )
    }
    BalanceCheckContent(state = state, actions = actions, onNavigateBack = onNavigateBack)
}

/** The balance check, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BalanceCheckContent(state: BalanceCheckUiState, actions: BalanceCheckActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.balance_check_title)) },
                navigationIcon = { BackButton(onNavigateBack) },
                // Nobody can say which of two numbers is right without seeing them
                actions = { if (areAmountsHidden) HideAmountsButton(actions.onAmountsHidden) }
            )
        }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            state.wallets.isEmpty() -> EmptyState(
                icon = Icons.Default.CheckCircle,
                title = stringResource(R.string.balance_check_done_title),
                message = stringResource(R.string.balance_check_done_message),
                modifier = Modifier.padding(padding).verticalScroll(rememberScrollState())
            )

            else -> PageList(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "explanation") {
                    Text(stringResource(R.string.balance_check_message), style = MaterialTheme.typography.bodyLarge)
                }
                items(state.wallets, key = { it.wallet.id }) { mismatch ->
                    MismatchCard(mismatch, enabled = state.savingId == null, actions = actions)
                }
            }
        }
    }
}

/** One wallet with both numbers. Each button names the balance the wallet has after it. */
@Composable
private fun MismatchCard(mismatch: BalanceMismatch, enabled: Boolean, actions: BalanceCheckActions) {
    val wallet = mismatch.wallet
    val shown = formatMoney(wallet.balance, wallet.unit)
    val calculated = formatMoney(mismatch.calculated, wallet.unit)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(wallet.name)
            Amount(stringResource(R.string.balance_check_shown), shown)
            Amount(stringResource(R.string.balance_check_calculated), calculated)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(onClick = { actions.onKeepBalance(wallet.id) }, enabled = enabled) {
                    Text(stringResource(R.string.balance_check_keep, shown))
                }
                QuietButton(onClick = { actions.onUseHistory(wallet.id) }, enabled = enabled) {
                    Text(stringResource(R.string.balance_check_change, calculated))
                }
            }
        }
    }
}

@Composable
private fun Amount(label: String, amount: String) {
    Column(modifier = Modifier.semantics(mergeDescendants = true) { }) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = amount, style = MaterialTheme.typography.titleLarge)
    }
}
