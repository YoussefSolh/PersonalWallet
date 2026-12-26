package com.youssefsolh.personalwallet.presentation.compare

import com.youssefsolh.personalwallet.domain.model.transactionCount
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.Comparison
import com.youssefsolh.personalwallet.domain.usecase.TickedBalance
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.amounts.HideAmountsButton
import com.youssefsolh.personalwallet.presentation.amounts.HideAmountsViewModel
import com.youssefsolh.personalwallet.presentation.home.DayHeader
import com.youssefsolh.personalwallet.presentation.home.MAX_LINE_WIDTH
import com.youssefsolh.personalwallet.presentation.home.MoneyList
import com.youssefsolh.personalwallet.presentation.home.OpenTransaction
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActionsViewModel
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsHost
import com.youssefsolh.personalwallet.presentation.home.TransactionRow
import com.youssefsolh.personalwallet.presentation.home.amountText
import com.youssefsolh.personalwallet.presentation.home.rememberOpenTransaction
import com.youssefsolh.personalwallet.presentation.home.transactionActions
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.isWindowLow
import com.youssefsolh.personalwallet.presentation.ui.common.transactionTitle
import java.math.BigDecimal

/** What the comparison can ask for. */
class CompareActions(
    val onBankChanged: (String) -> Unit = {},
    val onTick: (transactionId: String, isFound: Boolean) -> Unit = { _, _ -> },
    val onTickAll: () -> Unit = {},
    val onUntick: (transactionIds: List<String>) -> Unit = {},
    val onEarlierShown: (Boolean) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    /** Opens the form for what the bank has and the wallet has not. */
    val onAddMissing: (type: TransactionType, amount: String) -> Unit = { _, _ -> },
    val onAdjust: () -> Unit = {},
    /** Opens the comparison with a file from the bank. */
    val onMatchFile: () -> Unit = {},
    val onAmountsHidden: (hidden: Boolean) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun CompareScreen(
    walletId: String,
    onNavigateBack: () -> Unit,
    onMatchFile: () -> Unit,
    onAddMissing: (type: TransactionType, amount: String) -> Unit,
    onEdit: (walletId: String, transactionId: String) -> Unit,
    onRepeat: (transactionId: String) -> Unit,
    onOpenDebts: () -> Unit,
    viewModel: CompareViewModel = hiltViewModel(),
    actionsViewModel: TransactionActionsViewModel = hiltViewModel(),
    hideAmountsViewModel: HideAmountsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(walletId) { viewModel.start(walletId) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    CompareContent(
        state = state,
        actions = CompareActions(
            onBankChanged = viewModel::onBankChanged,
            onTick = viewModel::tick,
            onTickAll = viewModel::tickAll,
            onUntick = viewModel::untick,
            onEarlierShown = viewModel::onEarlierShown,
            onLoadMore = viewModel::loadMore,
            onAddMissing = onAddMissing,
            onAdjust = viewModel::adjust,
            onMatchFile = onMatchFile,
            onAmountsHidden = hideAmountsViewModel::setHidden,
            onRetry = viewModel::retry,
            onMessageShown = viewModel::onMessageShown
        ),
        transactionActions = transactionActions(actionsViewModel, onEdit, onRepeat, onOpenDebts),
        onNavigateBack = onNavigateBack
    )
}

/** The comparison, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareContent(
    state: CompareUiState,
    actions: CompareActions,
    transactionActions: TransactionActions,
    onNavigateBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(
        message = state.message,
        snackbarHostState = snackbarHostState,
        onConsumed = actions.onMessageShown,
        actionLabel = state.tickedAtOnce?.let { stringResource(R.string.action_undo) },
        actionKey = state.tickedAtOnce,
        onAction = { state.tickedAtOnce?.let(actions.onUntick) }
    )
    val openTransaction = rememberOpenTransaction()
    val ticked = state.ticked.takeIf { !state.isLoading && state.loadError == null }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.compare_title)) },
                navigationIcon = { BackButton(onNavigateBack) },
                // Nobody can compare what they don't see
                actions = { if (areAmountsHidden) HideAmountsButton(actions.onAmountsHidden) }
            )
        },
        bottomBar = { if (ticked != null) Outcome(ticked, state, actions) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            ticked == null -> LoadingState(Modifier.padding(padding))

            else -> Box(
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
            ) {
                MoneyList {
                    item(key = "bank") { Bank(ticked, state.bank, actions) }
                    entries(ticked, state, actions, openTransaction)
                }
            }
        }
    }
    TransactionDetailsHost(openTransaction, state.rows, transactionActions, snackbarHostState)
}

/** What the wallet is compared with. */
@Composable
private fun Bank(ticked: TickedBalance, bank: String, actions: CompareActions) {
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeading(ticked.wallet.displayName())
        ticked.wallet.checkedUntil?.let {
            Text(stringResource(R.string.match_checked_title, formatDate(LocalDays.start(it))), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.compare_message), style = MaterialTheme.typography.bodyMedium)
        AmountField(
            value = bank,
            onValueChange = actions.onBankChanged,
            label = stringResource(if (ticked.wallet.isCard) R.string.card_bank_label else R.string.compare_bank_label),
            unit = ticked.wallet.unit,
            allowNegative = true,
            imeAction = ImeAction.Done
        )
        // Cash has no statement
        if (ticked.wallet.accountType != AccountType.CASH && !ticked.wallet.isGoal) {
            QuietButton(onClick = actions.onMatchFile) { Text(stringResource(R.string.match_use_file)) }
        }
    }
}

private fun LazyListScope.entries(
    ticked: TickedBalance,
    state: CompareUiState,
    actions: CompareActions,
    openTransaction: OpenTransaction
) {
    if (state.days.isEmpty()) {
        item(key = "nothing") { Text(stringResource(R.string.compare_nothing_open), Modifier.padding(16.dp)) }
    } else {
        item(key = "heading") { ListHeading(canTickAll = ticked.openCount > 0, onTickAll = actions.onTickAll) }
    }
    state.days.forEach { day ->
        // Without its total: not all of the day may be in the list
        item(key = day.start, contentType = "day") { DayHeader(day.copy(total = null), ticked.wallet.unit, state.today) } // not UI text
        items(day.rows, key = { it.id }, contentType = { "transaction" }) { row -> // not UI text
            CompareRow(row, onTick = { actions.onTick(row.id, it) }, onOpen = { openTransaction.open(row) })
        }
    }
    if (state.hasMore) {
        item(key = "more") {
            LaunchedEffect(state.days) { actions.onLoadMore() }
            ProgressRow(stringResource(R.string.state_loading), Modifier.padding(16.dp))
        }
    } else if (state.rows.any { it.item.transaction.type == TransactionType.TRANSFER }) {
        item(key = "transfers") {
            Text(
                text = stringResource(R.string.compare_transfer_note),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    // Those that were ticked just now are in the list anyway
    if (state.withEarlier || ticked.tickedCount > state.rows.filter { it.item.transaction.isChecked }.transactionCount()) {
        item(key = "earlier") {
            TextButton(
                onClick = { actions.onEarlierShown(!state.withEarlier) },
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(if (state.withEarlier) R.string.compare_hide_earlier else R.string.compare_show_earlier))
            }
        }
    }
}

@Composable
private fun ListHeading(canTickAll: Boolean, onTickAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 4.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionHeading(stringResource(R.string.wallet_transactions), Modifier.weight(1f))
        if (canTickAll) TextButton(onClick = onTickAll) { Text(stringResource(R.string.compare_tick_all)) }
    }
}

/** The box in front says whether it was found. The line itself opens, as it does in every list. */
@Composable
private fun CompareRow(row: ListedTransaction, onTick: (Boolean) -> Unit, onOpen: () -> Unit) {
    val description = stringResource(R.string.cd_compare_tick, transactionTitle(row.item), amountText(row))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = row.item.transaction.isChecked,
            onCheckedChange = onTick,
            modifier = Modifier
                .padding(start = 4.dp)
                .semantics { contentDescription = description }
        )
        TransactionRow(row, onClick = onOpen, modifier = Modifier.weight(1f), showWallet = false, showPicture = false)
    }
}

/** What the comparison comes to so far, and what can be done about it. It stays below the list, whatever is ticked there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Outcome(ticked: TickedBalance, state: CompareUiState, actions: CompareActions) {
    // Together with the keyboard there is room for one sentence
    val isTyping = WindowInsets.isImeVisible
    // With large text, and on a phone held sideways, it has to leave some of the list
    val height = if (isWindowLow()) 120.dp else 300.dp
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = MAX_LINE_WIDTH)
                    .fillMaxWidth()
                    .heightIn(max = height)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val difference = state.difference
                when {
                    state.comparison == null -> Quiet(ticked)
                    state.comparison == Comparison.Match -> Match(ticked.openCount)
                    isTyping && difference != null -> Said(differenceText(difference, ticked.wallet.unit))
                    state.comparison == Comparison.SameBalance -> {
                        Said(stringResource(R.string.compare_same))
                        Button(onClick = actions.onTickAll) { Text(stringResource(R.string.compare_tick_all)) }
                    }
                    difference == null -> Said(stringResource(R.string.compare_begin))
                    else -> Missing(difference, ticked, state, actions)
                }
            }
        }
    }
}

/** Read out when it changes: whoever can't see it hears what a tick has done. */
@Composable
private fun Said(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
)

@Composable
private fun Quiet(ticked: TickedBalance) {
    Text(
        text = stringResource(R.string.compare_ticked_sum, formatMoney(ticked.amount, ticked.wallet.unit)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun OpenCount(count: Int) = Text(
    text = pluralStringResource(R.plurals.compare_open_count, count, count),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun Match(openCount: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(R.drawable.symbol_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Said(stringResource(R.string.compare_match))
    }
    // They are here, but the bank does not know them yet
    if (openCount > 0) OpenCount(openCount)
}

@Composable
private fun Missing(difference: BigDecimal, ticked: TickedBalance, state: CompareUiState, actions: CompareActions) {
    val view = LocalView.current
    Said(differenceText(difference, ticked.wallet.unit))
    Quiet(ticked)
    if (ticked.openCount > 0) OpenCount(ticked.openCount)
    state.suspect?.let { Suspect(it, actions.onTick) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalButton(
            onClick = {
                val type = if (difference.signum() > 0) TransactionType.INCOME else TransactionType.EXPENSE
                actions.onAddMissing(type, MoneyFormatter.plain(difference.abs(), ticked.wallet.unit.decimals))
            }
        ) { Text(stringResource(R.string.compare_add_missing)) }
        QuietButton(
            onClick = {
                view.confirmTick()
                actions.onAdjust()
            },
            enabled = !state.isSaving
        ) { Text(stringResource(R.string.compare_adjust)) }
    }
}

@Composable
private fun differenceText(difference: BigDecimal, unit: MoneyUnit): String =
    stringResource(if (difference.signum() > 0) R.string.compare_more else R.string.compare_less, formatMoney(difference.abs(), unit))

/** An entry that is just as much as the difference. More often than not that is the one. */
@Composable
private fun Suspect(row: ListedTransaction, onTick: (transactionId: String, isFound: Boolean) -> Unit) {
    val isTicked = row.item.transaction.isChecked
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(
                if (isTicked) R.string.compare_suspect_ticked else R.string.compare_suspect_open,
                transactionTitle(row.item),
                formatDate(row.item.transaction.timestamp)
            ),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(onClick = { onTick(row.id, !isTicked) }) {
            Text(stringResource(if (isTicked) R.string.compare_untick else R.string.compare_tick))
        }
    }
}

/** For the filters of a wallet's list. */
@Composable
fun UncheckedFilter(isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = isOn, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(checked = isOn, onCheckedChange = null)
        Text(stringResource(R.string.compare_open_title), style = MaterialTheme.typography.bodyLarge)
    }
}
