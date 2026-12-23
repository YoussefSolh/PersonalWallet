package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.TransactionRow
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AllTransactionsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AllTransactionsViewModel

@Composable
fun AllTransactionsScreen(
    onNavigateBack: () -> Unit,
    onOpenTransaction: (walletId: String, transactionId: String) -> Unit,
    viewModel: AllTransactionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AllTransactionsContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onOpenTransaction = onOpenTransaction,
        onQueryChanged = viewModel::onQueryChanged,
        onTypeSelected = viewModel::onTypeSelected,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::retry
    )
}

/** All transactions, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllTransactionsContent(
    state: AllTransactionsUiState,
    onNavigateBack: () -> Unit,
    onOpenTransaction: (walletId: String, transactionId: String) -> Unit,
    onQueryChanged: (String) -> Unit,
    onTypeSelected: (TransactionType?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var message by remember { mutableStateOf<UiText?>(null) }
    SnackbarMessageEffect(message, snackbarHostState, onConsumed = { message = null })

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.transactions_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                label = { Text(stringResource(R.string.wallet_search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (state.query.isEmpty()) {
                    null
                } else {
                    {
                        IconButton(onClick = { onQueryChanged("") }) {
                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.cd_clear_search))
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
            )
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChoiceChip(
                    selected = state.type == null,
                    onClick = { onTypeSelected(null) },
                    label = stringResource(R.string.filter_all)
                )
                TransactionType.entries.forEach { type ->
                    ChoiceChip(
                        selected = state.type == type,
                        onClick = { onTypeSelected(type) },
                        label = stringResource(type.labelRes())
                    )
                }
            }
            when {
                state.isLoading -> LoadingState()

                state.loadError != null -> ErrorState(message = state.loadError.asString(), onRetry = onRetry)

                state.rows.isEmpty() -> if (state.query.isNotBlank() || state.type != null) {
                    EmptyState(
                        icon = Icons.Default.SearchOff,
                        title = stringResource(R.string.wallet_no_results_title),
                        message = stringResource(R.string.wallet_no_results_message)
                    )
                } else {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        title = stringResource(R.string.wallet_empty_title),
                        message = stringResource(R.string.transactions_empty_message)
                    )
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.rows, key = { it.item.transaction.id }) { row ->
                        TransactionRow(
                            row = row.item,
                            walletName = row.walletName ?: stringResource(R.string.wallet_deleted_name),
                            onClick = {
                                val transaction = row.item.transaction
                                if (transaction.categoryId in SystemCategories.personDebtIds) {
                                    message = uiText(R.string.error_transaction_belongs_to_debt)
                                } else {
                                    onOpenTransaction(row.item.currentWalletId, transaction.id)
                                }
                            }
                        )
                    }
                    if (state.hasMore) {
                        item(key = "more") {
                            // Composed when the end of the list comes near
                            LaunchedEffect(state.rows.size) { onLoadMore() }
                            ProgressRow(stringResource(R.string.state_loading), Modifier.padding(16.dp))
                        }
                    }
                }
            }
        }
    }
}
