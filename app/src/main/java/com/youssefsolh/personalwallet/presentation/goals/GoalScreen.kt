package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsGoal
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActionsViewModel
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsHost
import com.youssefsolh.personalwallet.presentation.home.rememberOpenTransaction
import com.youssefsolh.personalwallet.presentation.home.transactionActions
import com.youssefsolh.personalwallet.presentation.home.transactionDays
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.DiscardDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.screen.labelRes

/** Where the page of a goal leads. */
class GoalNavigation(
    val onBack: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onPutAside: () -> Unit = {},
    val onTakeOut: () -> Unit = {},
    val onAddRegularTransfer: () -> Unit = {},
    val onOpenRegularTransfer: (ruleId: String) -> Unit = {},
    val onEditTransaction: (walletId: String, transactionId: String) -> Unit = { _, _ -> },
    val onRepeatTransaction: (transactionId: String) -> Unit = {},
    val onOpenDebts: () -> Unit = {}
)

/** What the page of a goal can ask for, beyond going to another screen. */
class GoalActions(
    val onFinish: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onReopen: () -> Unit = {},
    val onWalletSelected: (Wallet) -> Unit = {},
    val onReceivedChanged: (String) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun GoalScreen(
    goalId: String,
    navigation: GoalNavigation,
    viewModel: GoalViewModel = hiltViewModel(),
    actionsViewModel: TransactionActionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh(goalId) }
    GoOnWhenSaved(state.isDeleted, navigation.onBack)

    val actions = remember(viewModel) {
        GoalActions(
            onFinish = viewModel::startFinishing,
            onDelete = viewModel::startDeleting,
            onReopen = viewModel::reopen,
            onWalletSelected = viewModel::onClosingWalletSelected,
            onReceivedChanged = viewModel::onClosingReceivedChanged,
            onConfirm = viewModel::close,
            onCancel = viewModel::stopClosing,
            onRetry = { viewModel.refresh(goalId) },
            onMessageShown = viewModel::clearMessage
        )
    }
    GoalContent(
        state = state,
        actions = actions,
        navigation = navigation,
        transactionActions = transactionActions(
            actionsViewModel, navigation.onEditTransaction, navigation.onRepeatTransaction, navigation.onOpenDebts
        )
    )
}

/** One goal, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalContent(
    state: GoalUiState,
    actions: GoalActions,
    navigation: GoalNavigation,
    transactionActions: TransactionActions = TransactionActions()
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val openTransaction = rememberOpenTransaction()
    val goal = state.goal

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = goal?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = { BackButton(navigation.onBack) },
                actions = {
                    if (goal != null && state.loadError == null) GoalMenu(goal, actions, navigation)
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            goal == null -> LoadingState(Modifier.padding(padding))

            else -> PageList(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                part(key = "progress") { ProgressCard(goal) }
                if (goal.isFinished) {
                    part(key = "finished") {
                        Text(
                            text = stringResource(R.string.goal_finished_message),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    if (goal.isReached) {
                        part(key = "reached") { ReachedCard(state, actions) }
                    }
                    part(key = "money") { MoneyButtons(goal, enabled = !state.isBusy, navigation = navigation) }
                    regularTransfers(state, navigation)
                }
                history(goal, state, onOpen = openTransaction::open)
            }
        }
    }
    TransactionDetailsHost(
        open = openTransaction,
        rows = state.history.asSequence().flatMap { it.rows },
        actions = transactionActions,
        snackbarHostState = snackbarHostState
    )

    if (goal != null) {
        state.closing?.let { ClosingDialog(goal, it, state, actions) }
    }
}

/** A part of the page around its history. The lines of the history themselves reach from side to side. */
private fun LazyListScope.part(key: Any, content: @Composable () -> Unit) = item(key = key) {
    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { content() }
}

@Composable
private fun GoalMenu(goal: SavingsGoal, actions: GoalActions, navigation: GoalNavigation) {
    var isOpen by remember { mutableStateOf(false) }

    @Composable
    fun Item(text: String, icon: ImageVector, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = {
            isOpen = false
            onClick()
        }
    )

    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (goal.isFinished) {
                Item(stringResource(R.string.goal_reopen), Icons.Default.Refresh, actions.onReopen)
            } else {
                Item(stringResource(R.string.goal_edit), Icons.Default.Edit, navigation.onEdit)
                Item(stringResource(R.string.goal_finish), Icons.Default.CheckCircle, actions.onFinish)
            }
            Item(stringResource(R.string.goal_delete), Icons.Default.Delete, actions.onDelete)
        }
    }
}

/** How far the goal is and what gets it there. */
@Composable
private fun ProgressCard(goal: SavingsGoal) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) { },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryAvatar(icon = goal.symbol, colorHex = null, size = 56.dp)
                Text(
                    // The money of a finished goal is somewhere else
                    text = if (goal.isFinished) goal.wallet.money(goal.target) else savedText(goal),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
            if (goal.isFinished) {
                Text(stringResource(R.string.goal_finished))
            } else {
                GoalBar(goal)
                Text(text = percentText(goal), style = MaterialTheme.typography.titleMedium)
                goal.plan?.let { Text(stringResource(R.string.goal_to_go, goal.wallet.money(goal.missing))) }
                GoalStatus(goal)
                goal.plan?.let { partText(it, goal.wallet) }?.let {
                    Text(text = it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** Says calmly that everything is there. What happens next is up to the user. */
@Composable
private fun ReachedCard(state: GoalUiState, actions: GoalActions) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.goal_reached_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                }
            )
            Text(stringResource(R.string.goal_reached_message))
            if (state.hasRunningTransfer) Text(stringResource(R.string.goal_regular_goes_on))
            Button(onClick = actions.onFinish, enabled = !state.isBusy, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.goal_finish))
            }
        }
    }
}

@Composable
private fun MoneyButtons(goal: SavingsGoal, enabled: Boolean, navigation: GoalNavigation) {
    val size = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (goal.isReached) {
            QuietButton(onClick = navigation.onPutAside, enabled = enabled, modifier = size) {
                Text(stringResource(R.string.goal_put_aside))
            }
        } else {
            Button(onClick = navigation.onPutAside, enabled = enabled, modifier = size) {
                Text(stringResource(R.string.goal_put_aside))
            }
        }
        if (goal.saved.signum() > 0) {
            QuietButton(onClick = navigation.onTakeOut, enabled = enabled, modifier = size) {
                Text(stringResource(R.string.goal_take_out))
            }
        }
    }
}

private fun LazyListScope.regularTransfers(state: GoalUiState, navigation: GoalNavigation) {
    items(state.regularTransfers, key = { it.rule.id }) { transfer ->
        Card(
            onClick = { navigation.onOpenRegularTransfer(transfer.rule.id) },
            modifier = Modifier
                .asButton()
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.EventRepeat, contentDescription = null)
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.goal_regular_title), style = MaterialTheme.typography.titleSmall)
                    Text(regularTransferText(transfer), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (transfer.rule.isPaused) {
                            stringResource(R.string.recurring_paused)
                        } else {
                            stringResource(R.string.recurring_next, formatDate(transfer.rule.nextDate))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (state.regularTransfers.isEmpty() && state.goal?.isReached == false) {
        part(key = "regular") {
            TextButton(onClick = navigation.onAddRegularTransfer, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.goal_regular_add))
            }
        }
    }
}

/** "$100.00 · Every month · Everyday account" */
@Composable
private fun regularTransferText(transfer: RegularTransfer): String = listOfNotNull(
    transfer.wallet?.money(transfer.rule.amount),
    stringResource(transfer.rule.frequency.labelRes()),
    transfer.wallet?.name ?: stringResource(R.string.wallet_deleted_name)
).joinToString(" · ")

private fun LazyListScope.history(goal: SavingsGoal, state: GoalUiState, onOpen: (ListedTransaction) -> Unit) {
    val start = goal.wallet.openingBalance
    part(key = "history") {
        SectionHeading(stringResource(R.string.goal_history), modifier = Modifier.padding(top = 8.dp))
    }
    if (state.history.isEmpty() && start.signum() == 0) {
        part(key = "nothing") {
            Text(
                text = stringResource(R.string.goal_history_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    transactionDays(state.history, goal.wallet.unit, state.today, onOpen, showWallet = false)
    if (start.signum() != 0) {
        item(key = "start") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) { },
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.goal_start_amount), modifier = Modifier.weight(1f))
                Text(goal.wallet.money(start), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Asks before the goal is finished or deleted, and where its money goes. */
@Composable
private fun ClosingDialog(goal: SavingsGoal, closing: GoalClosing, state: GoalUiState, actions: GoalActions) {
    val transfer = closing.transfer
    var isAsking by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (closing.hasChanges) isAsking = true else actions.onCancel() },
        properties = DialogProperties(dismissOnClickOutside = !closing.hasChanges),
        title = { Text(stringResource(if (closing.isDeletion) R.string.goal_delete_title else R.string.goal_finish_title)) },
        text = {
            SpokenAmounts()
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(if (closing.isDeletion) R.string.goal_delete_message else R.string.goal_finish_message))
                if (state.hasRunningTransfer) Text(stringResource(R.string.goal_close_pauses))
                if (closing.needsWallet) {
                    Text(
                        stringResource(
                            if (closing.isLacking) R.string.goal_close_lacking else R.string.goal_close_money,
                            goal.wallet.money(goal.saved.abs())
                        )
                    )
                }
                if (closing.hasNoWallet) {
                    Text(stringResource(R.string.goal_need_wallet_title), fontWeight = FontWeight.SemiBold)
                } else if (closing.needsWallet) {
                    WalletDropdown(
                        label = stringResource(if (closing.isLacking) R.string.transfer_from_label else R.string.transfer_to_label),
                        selected = transfer.toWallet,
                        wallets = transfer.destinationChoices,
                        onSelected = actions.onWalletSelected,
                        error = transfer.toError
                    )
                    if (closing.asksWhatArrived) GoalReceivedField(transfer, actions.onReceivedChanged)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = actions.onConfirm, enabled = !state.isBusy && !closing.hasNoWallet) {
                if (closing.isDeletion) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.goal_finish_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onCancel, enabled = !state.isBusy) { Text(stringResource(R.string.action_cancel)) }
        }
    )
    if (isAsking) DiscardDialog(onDiscard = actions.onCancel, onKeep = { isAsking = false })
}
