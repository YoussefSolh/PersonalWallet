package com.youssefsolh.personalwallet.presentation.ui.screen

import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.CsvFormat
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.ui.common.transactionKind
import com.youssefsolh.personalwallet.presentation.ui.common.transactionSubtitle
import com.youssefsolh.personalwallet.presentation.ui.common.transactionTitle
import com.youssefsolh.personalwallet.presentation.viewmodel.TransactionPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailViewModel
import com.youssefsolh.personalwallet.ui.theme.moneyColors

/** What the wallet screen can ask for, beyond going to another screen. */
class WalletDetailActions(
    val onSearchQueryChanged: (String) -> Unit = {},
    val onFilterTypeChanged: (TransactionType?) -> Unit = {},
    val onCategoryFilterChanged: (String?) -> Unit = {},
    val onPeriodChanged: (TransactionPeriod) -> Unit = {},
    val onClearFilters: () -> Unit = {},
    val onClearSearchAndFilters: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onDeleteWallet: () -> Unit = {},
    val onDeleteTransaction: (Transaction) -> Unit = {},
    val onUndoDelete: (DeletedTransaction) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onExport: (detailed: Boolean) -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun WalletDetailScreen(
    walletId: String,
    onNavigateBack: () -> Unit,
    onNavigateToAddTransaction: (String) -> Unit,
    onNavigateToTransfer: (String) -> Unit = {},
    onNavigateToEditWallet: (String) -> Unit = {},
    onNavigateToEditTransaction: (String, String) -> Unit = { _, _ -> },
    viewModel: WalletDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(walletId) { viewModel.loadWallet(walletId) }
    LaunchedEffect(state.walletDeleted) {
        if (state.walletDeleted) currentOnNavigateBack()
    }

    // A finished export is handed to the system's share sheet once
    val shareTitle = stringResource(R.string.export_share_title)
    val shareSubject = stringResource(R.string.export_share_subject, state.wallet?.name.orEmpty())
    LaunchedEffect(state.exportedFile) {
        val file = state.exportedFile ?: return@LaunchedEffect
        viewModel.onExportShared()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = CsvFormat.MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, file)
            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, shareTitle))
    }

    val actions = remember(viewModel) {
        WalletDetailActions(
            onSearchQueryChanged = viewModel::onSearchQueryChanged,
            onFilterTypeChanged = viewModel::onFilterTypeChanged,
            onCategoryFilterChanged = viewModel::onCategoryFilterChanged,
            onPeriodChanged = viewModel::onPeriodChanged,
            onClearFilters = viewModel::clearFilters,
            onClearSearchAndFilters = viewModel::clearSearchAndFilters,
            onRetry = viewModel::refresh,
            onDeleteWallet = viewModel::deleteWallet,
            onDeleteTransaction = viewModel::deleteTransaction,
            onUndoDelete = viewModel::undoDelete,
            onLoadMore = viewModel::loadMore,
            onExport = viewModel::exportCsv,
            onMessageShown = viewModel::clearMessage
        )
    }

    WalletDetailContent(
        state = state,
        actions = actions,
        onNavigateBack = onNavigateBack,
        onAddTransaction = { onNavigateToAddTransaction(walletId) },
        onTransfer = { onNavigateToTransfer(walletId) },
        onEditWallet = { onNavigateToEditWallet(walletId) },
        onEditTransaction = { transactionId -> onNavigateToEditTransaction(walletId, transactionId) }
    )
}

private enum class WalletDialog { NONE, FILTER, EXPORT, DELETE_WALLET, TRANSACTION, DELETE_TRANSACTION }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletDetailContent(
    state: WalletDetailUiState,
    actions: WalletDetailActions,
    onNavigateBack: () -> Unit,
    onAddTransaction: () -> Unit,
    onTransfer: () -> Unit,
    onEditWallet: () -> Unit,
    onEditTransaction: (transactionId: String) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val deletion = state.undoableDeletion
    SnackbarMessageEffect(
        message = state.message,
        snackbarHostState = snackbarHostState,
        onConsumed = actions.onMessageShown,
        actionLabel = deletion?.let { stringResource(R.string.action_undo) },
        onAction = { if (deletion != null) actions.onUndoDelete(deletion) }
    )

    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf(WalletDialog.NONE) }
    var selectedTransactionId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.transactions.firstOrNull { it.transaction.id == selectedTransactionId }
    val wallet = state.wallet

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = wallet?.name ?: stringResource(R.string.wallet_title_fallback),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    if (wallet != null) {
                        IconButton(
                            onClick = {
                                if (searchOpen) actions.onSearchQueryChanged("")
                                searchOpen = !searchOpen
                            }
                        ) {
                            Icon(
                                imageVector = if (searchOpen) Icons.Default.SearchOff else Icons.Default.Search,
                                contentDescription = stringResource(
                                    if (searchOpen) R.string.cd_close_search else R.string.action_search
                                )
                            )
                        }
                        IconButton(onClick = { dialog = WalletDialog.FILTER }) {
                            val filterCount = state.activeFilterCount
                            BadgedBox(
                                badge = {
                                    if (filterCount > 0) Badge { Text(formatCount(filterCount)) }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FilterList,
                                    contentDescription = if (filterCount > 0) {
                                        pluralStringResource(R.plurals.wallet_filters_active, filterCount, filterCount)
                                    } else {
                                        stringResource(R.string.action_filter)
                                    }
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_transfer)) },
                                    leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onTransfer()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_edit)) },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onEditWallet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_export)) },
                                    leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                                    enabled = !state.isExporting,
                                    onClick = {
                                        menuOpen = false
                                        dialog = WalletDialog.EXPORT
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallet_menu_delete)) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        dialog = WalletDialog.DELETE_WALLET
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (wallet != null) {
                AddButton(label = stringResource(R.string.wallet_add_transaction), onClick = onAddTransaction)
            }
        }
    ) { padding ->
        when {
            state.error != null -> ErrorState(
                message = state.error.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            wallet == null -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (searchOpen) {
                    SearchField(
                        query = state.searchQuery,
                        onQueryChanged = actions.onSearchQueryChanged,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    )
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    // The bottom padding keeps the last row clear of the button
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "balance") { BalanceCard(wallet) }
                    item(key = "heading") {
                        SectionHeading(
                            text = stringResource(R.string.wallet_transactions),
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    if (state.transactions.isEmpty()) {
                        item(key = "empty") {
                            if (state.isNarrowed) {
                                EmptyState(
                                    icon = Icons.Default.SearchOff,
                                    title = stringResource(R.string.wallet_no_results_title),
                                    message = stringResource(R.string.wallet_no_results_message),
                                    action = {
                                        TextButton(onClick = actions.onClearSearchAndFilters) {
                                            Text(stringResource(R.string.wallet_clear_filters))
                                        }
                                    }
                                )
                            } else {
                                EmptyState(
                                    icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                    title = stringResource(R.string.wallet_empty_title),
                                    message = stringResource(R.string.wallet_empty_message)
                                )
                            }
                        }
                    } else {
                        items(state.transactions, key = { it.transaction.id }) { row ->
                            TransactionRow(
                                row = row,
                                onClick = {
                                    selectedTransactionId = row.transaction.id
                                    dialog = WalletDialog.TRANSACTION
                                }
                            )
                        }
                        if (state.hasMore) {
                            item(key = "more") {
                                // Composed when the end of the list comes near
                                LaunchedEffect(state.transactions.size) { actions.onLoadMore() }
                                ProgressRow(stringResource(R.string.state_loading), Modifier.padding(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    when (dialog) {
        WalletDialog.NONE -> Unit

        WalletDialog.FILTER -> FilterDialog(
            state = state,
            actions = actions,
            onDismiss = { dialog = WalletDialog.NONE }
        )

        WalletDialog.EXPORT -> AlertDialog(
            onDismissRequest = { dialog = WalletDialog.NONE },
            title = { Text(stringResource(R.string.export_title)) },
            text = { Text(stringResource(R.string.export_message)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            dialog = WalletDialog.NONE
                            actions.onExport(false)
                        }
                    ) { Text(stringResource(R.string.export_basic)) }
                    TextButton(
                        onClick = {
                            dialog = WalletDialog.NONE
                            actions.onExport(true)
                        }
                    ) { Text(stringResource(R.string.export_detailed)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = WalletDialog.NONE }) { Text(stringResource(R.string.action_cancel)) }
            }
        )

        WalletDialog.DELETE_WALLET -> AlertDialog(
            onDismissRequest = { dialog = WalletDialog.NONE },
            title = { Text(stringResource(R.string.wallet_delete_title)) },
            text = { Text(stringResource(R.string.wallet_delete_message, wallet?.name.orEmpty())) },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialog = WalletDialog.NONE
                        actions.onDeleteWallet()
                    }
                ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = WalletDialog.NONE }) { Text(stringResource(R.string.action_cancel)) }
            }
        )

        WalletDialog.TRANSACTION -> if (selected == null) {
            // The row went away while the dialog was open (deleted, or filtered out)
            LaunchedEffect(Unit) { dialog = WalletDialog.NONE }
        } else {
            TransactionDialog(
                row = selected,
                onEdit = {
                    dialog = WalletDialog.NONE
                    onEditTransaction(selected.transaction.id)
                },
                onDelete = { dialog = WalletDialog.DELETE_TRANSACTION },
                onDismiss = { dialog = WalletDialog.NONE }
            )
        }

        WalletDialog.DELETE_TRANSACTION -> if (selected == null) {
            LaunchedEffect(Unit) { dialog = WalletDialog.NONE }
        } else {
            AlertDialog(
                onDismissRequest = { dialog = WalletDialog.NONE },
                title = { Text(stringResource(R.string.transaction_delete_title)) },
                text = { Text(stringResource(R.string.transaction_delete_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            dialog = WalletDialog.NONE
                            actions.onDeleteTransaction(selected.transaction)
                        }
                    ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = WalletDialog.NONE }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChanged,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
        placeholder = { Text(stringResource(R.string.wallet_search_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = query.takeIf { it.isNotEmpty() }?.let {
            {
                IconButton(onClick = { onQueryChanged("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.cd_clear_search))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
    )
}

@Composable
private fun BalanceCard(wallet: Wallet) {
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
                .semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = stringResource(R.string.wallet_balance), style = MaterialTheme.typography.titleSmall)
            Text(
                text = formatMoney(wallet.balance, wallet.currencySymbol),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold
            )
            Text(text = wallet.currency, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The colour of an amount: blue for a transfer, otherwise green for money in and red for money out. */
@Composable
private fun amountColor(row: TransactionWithCategory) = when {
    row.transaction.type == TransactionType.TRANSFER -> MaterialTheme.moneyColors.transfer
    row.isIncoming -> MaterialTheme.moneyColors.income
    else -> MaterialTheme.moneyColors.expense
}

@Composable
private fun TransactionRow(row: TransactionWithCategory, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryAvatar(icon = row.category?.icon ?: "💰", colorHex = row.category?.color, size = 40.dp)
            Column(modifier = Modifier.weight(1f)) {
                // Two lines each: on one line a long description pushes the date out of sight
                Text(
                    text = transactionTitle(row),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = transactionSubtitle(row),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = row.displayAmount,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = amountColor(row)
            )
        }
    }
}

/** Everything about one transaction, with the ways to change it. */
@Composable
private fun TransactionDialog(
    row: TransactionWithCategory,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val transaction = row.transaction
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = transactionTitle(row), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = row.displayAmount,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor(row)
                )
                if (transaction.userDescription.isNotEmpty()) {
                    Text(transactionKind(row))
                }
                if (transaction.isDebt) {
                    Text(
                        stringResource(
                            if (transaction.debtSettled) R.string.transaction_debt_settled else R.string.transaction_debt_open
                        )
                    )
                }
                Text(
                    text = formatDateTime(transaction.timestamp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onEdit) { Text(stringResource(R.string.action_edit)) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
            }
        }
    )
}

@Composable
private fun FilterDialog(
    state: WalletDetailUiState,
    actions: WalletDetailActions,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wallet_filter_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionHeading(stringResource(R.string.wallet_filter_type))
                ChipRow {
                    FilterChip(
                        selected = state.filterType == null,
                        onClick = { actions.onFilterTypeChanged(null) },
                        label = { Text(stringResource(R.string.filter_all)) }
                    )
                    TransactionType.entries.forEach { type ->
                        FilterChip(
                            selected = state.filterType == type,
                            onClick = { actions.onFilterTypeChanged(type) },
                            label = { Text(stringResource(type.labelRes())) }
                        )
                    }
                }

                SectionHeading(stringResource(R.string.wallet_filter_period))
                ChipRow {
                    TransactionPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = state.period == period,
                            onClick = { actions.onPeriodChanged(period) },
                            label = { Text(stringResource(period.labelRes())) }
                        )
                    }
                }

                SectionHeading(stringResource(R.string.wallet_filter_category))
                ChipRow {
                    FilterChip(
                        selected = state.categoryFilterId == null,
                        onClick = { actions.onCategoryFilterChanged(null) },
                        label = { Text(stringResource(R.string.filter_all)) }
                    )
                    state.categories.forEach { category ->
                        FilterChip(
                            selected = state.categoryFilterId == category.id,
                            onClick = { actions.onCategoryFilterChanged(category.id) },
                            label = { Text(category.displayName()) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        },
        dismissButton = {
            TextButton(onClick = actions.onClearFilters, enabled = state.activeFilterCount > 0) {
                Text(stringResource(R.string.action_clear))
            }
        }
    )
}

/** A row of chips that scrolls sideways when it does not fit. */
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}
