package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardFact
import com.youssefsolh.personalwallet.presentation.ask.rememberAskWording
import com.youssefsolh.personalwallet.presentation.fee.FeeFact
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotos
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PAGE_WIDTH
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.asString

/**
 * All transactions. It is one of the tabs, and with [onNavigateBack] the list that opens from a
 * number, narrowed to what the number is made of.
 */
@Composable
fun TransactionsScreen(
    onEdit: (walletId: String, transactionId: String) -> Unit,
    onRepeat: (transactionId: String) -> Unit,
    onOpenDebts: () -> Unit,
    onAdd: (() -> Unit)? = null,
    onExport: (() -> Unit)? = null,
    onOpenDeleted: (() -> Unit)? = null,
    onNavigateBack: (() -> Unit)? = null,
    onEditBudget: (() -> Unit)? = null,
    onAsk: ((String) -> Unit)? = null,
    /** Where the details have room beside the list. Otherwise they open over it. */
    onOpenDetails: ((transactionId: String) -> Unit)? = null,
    initial: ListFilters = ListFilters(),
    viewModel: TransactionsViewModel = hiltViewModel(),
    actionsViewModel: TransactionActionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(initial) { viewModel.start(initial) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    TransactionsContent(
        state = state,
        searchActions = viewModel.actions,
        transactionActions = transactionActions(actionsViewModel, onEdit, onRepeat, onOpenDebts),
        onAdd = onAdd,
        onNavigateBack = onNavigateBack,
        onExport = onExport,
        onOpenDeleted = onOpenDeleted,
        onEditBudget = onEditBudget,
        onOpenDetails = onOpenDetails,
        onAsk = onAsk.takeIf { rememberAskWording() != null }
    )
}

/** Connects the details of a transaction with the view model that every list shares. */
@Composable
fun transactionActions(
    viewModel: TransactionActionsViewModel,
    onEdit: (walletId: String, transactionId: String) -> Unit,
    onRepeat: (transactionId: String) -> Unit,
    onOpenDebts: () -> Unit
): TransactionActions {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    return TransactionActions(
        state = state,
        onEdit = onEdit,
        onRepeat = onRepeat,
        onOpenDebts = onOpenDebts,
        onDelete = viewModel::delete,
        onUndo = viewModel::undo,
        onAnswer = viewModel::onAnswer,
        onMessageShown = viewModel::onMessageShown,
        fee = { transaction ->
            DebitCardFact(transaction)
            FeeFact(transaction)
        },
        photos = { transactionId -> RecordPhotos(transactionId) }
    )
}

/** The list, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsContent(
    state: TransactionSearchState,
    searchActions: SearchActions,
    transactionActions: TransactionActions,
    onAdd: (() -> Unit)?,
    onNavigateBack: (() -> Unit)?,
    onExport: (() -> Unit)? = null,
    onOpenDeleted: (() -> Unit)? = null,
    /** For the list of what a budget has been spent on. */
    onEditBudget: (() -> Unit)? = null,
    onOpenDetails: ((transactionId: String) -> Unit)? = null,
    onAsk: ((String) -> Unit)? = null
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val controls = rememberSearchControls(state)
    val openTransaction = rememberOpenTransaction()
    // The window was a narrow one when they were opened
    if (onOpenDetails != null) openTransaction.MoveBeside(onOpenDetails)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                // Next to three buttons there is little room for large text
                title = { FittingText(stringResource(R.string.wallet_transactions), LocalTextStyle.current) },
                navigationIcon = { if (onNavigateBack != null) BackButton(onNavigateBack) },
                actions = {
                    SearchAndFilterButtons(state, controls, searchActions)
                    if (onExport != null || onOpenDeleted != null) TransactionsMenu(onExport, onOpenDeleted)
                }
            )
        },
        floatingActionButton = {
            if (onAdd != null) AddButton(label = stringResource(R.string.action_add), onClick = onAdd)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            SearchBar(state, controls, searchActions, onAsk)
            when {
                state.isLoading -> LoadingState()

                state.error != null -> ErrorState(message = state.error.asString(), onRetry = searchActions.onRetry)

                else -> MoneyList(rememberListStateFor(state)) {
                    if (onEditBudget != null) {
                        item(key = "budget") {
                            ListButton(stringResource(R.string.budget_edit), icon = R.drawable.symbol_edit, onClick = onEditBudget)
                        }
                    }
                    foundTransactions(state, searchActions, onOpen = { row -> onOpenDetails?.invoke(row.id) ?: openTransaction.open(row) }) {
                        EmptyState(
                            icon = R.drawable.symbol_receipt_long,
                            title = stringResource(R.string.wallet_empty_title),
                            message = stringResource(R.string.transactions_empty_message)
                        )
                    }
                }
            }
        }
    }
    FilterSheet(state, controls, searchActions, offersWallets = true)
    TransactionDetailsHost(openTransaction, state.rows, transactionActions, snackbarHostState)
}

/**
 * What a search has found: the sums while it is narrowed, the days, and the rest as soon as the end
 * comes near. [empty] is for a list without any transactions, even without a search.
 */
fun LazyListScope.foundTransactions(
    state: TransactionSearchState,
    actions: SearchActions,
    onOpen: (ListedTransaction) -> Unit,
    showWallet: Boolean = true,
    empty: @Composable () -> Unit
) {
    if (state.days.isEmpty()) {
        item(key = "empty") { if (state.isNarrowed) NothingFound(actions.onClear) else empty() }
        return
    }
    state.sums?.let { sums -> item(key = "sums") { FoundSums(sums) } }
    transactionDays(state.days, state.unit, state.today, onOpen, showWallet)
    if (state.hasMore) {
        item(key = "more") {
            LaunchedEffect(state.days) { actions.onLoadMore() }
            ProgressRow(stringResource(R.string.state_loading), Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun NothingFound(onClear: () -> Unit) {
    EmptyState(
        icon = R.drawable.symbol_search_off,
        title = stringResource(R.string.wallet_no_results_title),
        message = stringResource(R.string.wallet_no_results_message),
        action = { TextButton(onClick = onClear) { Text(stringResource(R.string.wallet_clear_filters)) } }
    )
}

/** A list of transactions. The bottom padding keeps the last line clear of the button. */
@Composable
fun MoneyList(state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) =
    PageList(state = state, contentPadding = PaddingValues(bottom = 96.dp), content = content)

/** For the lines of lists and cards about money. */
val MAX_LINE_WIDTH = PAGE_WIDTH

/** Goes back to the top when something else is searched for, but not when the same screen is only built again. */
@Composable
fun rememberListStateFor(state: TransactionSearchState): LazyListState {
    val listState = rememberLazyListState()
    val searched = state.text + state.filters
    var shown by rememberSaveable { mutableStateOf(searched) }
    LaunchedEffect(searched) {
        if (shown != searched) {
            shown = searched
            listState.scrollToItem(0)
        }
    }
    return listState
}
