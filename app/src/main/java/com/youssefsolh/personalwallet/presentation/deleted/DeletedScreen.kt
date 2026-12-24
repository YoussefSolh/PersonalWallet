package com.youssefsolh.personalwallet.presentation.deleted

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.DataMaintenance
import com.youssefsolh.personalwallet.domain.usecase.DeletedEntry
import com.youssefsolh.personalwallet.presentation.home.MAX_LINE_WIDTH
import com.youssefsolh.personalwallet.presentation.home.MoneyList
import com.youssefsolh.personalwallet.presentation.home.TransactionRow
import com.youssefsolh.personalwallet.presentation.home.dayLabel
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

/** What the page can ask for. */
class DeletedActions(
    val onToggled: (id: String) -> Unit = {},
    val onAllToggled: () -> Unit = {},
    val onPutBack: () -> Unit = {},
    val onDeleteForGood: (DeletedForGood) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun DeletedScreen(onNavigateBack: () -> Unit, viewModel: DeletedViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    DeletedContent(
        state = state,
        actions = DeletedActions(
            onToggled = viewModel::onToggled,
            onAllToggled = viewModel::onAllToggled,
            onPutBack = viewModel::putBack,
            onDeleteForGood = viewModel::deleteForGood,
            onRetry = viewModel::retry,
            onMessageShown = viewModel::onMessageShown
        ),
        onNavigateBack = onNavigateBack
    )
}

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeletedContent(state: DeletedUiState, actions: DeletedActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var asksAbout by rememberSaveable { mutableStateOf<DeletedForGood?>(null) }
    val view = LocalView.current

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.deleted_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        bottomBar = {
            if (state.chosen.isNotEmpty()) {
                ChosenBar(
                    count = state.chosen.size,
                    isEnabled = !state.isWorking,
                    onPutBack = {
                        view.confirmTick()
                        actions.onPutBack()
                    },
                    onDelete = { asksAbout = DeletedForGood.CHOSEN }
                )
            }
        }
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), modifier, onRetry = actions.onRetry)

            state.isLoading -> LoadingState(modifier)

            else -> Box(modifier) {
                MoneyList {
                    if (state.entries.isEmpty()) {
                        item(key = "empty") { NothingDeleted() }
                    } else {
                        item(key = "intro") { Intro() }
                        entries(state, actions)
                    }
                    if (state.lostIds.isNotEmpty()) {
                        item(key = "lost") { Lost(state.lostIds.size, isEnabled = !state.isWorking) { asksAbout = DeletedForGood.LOST } }
                    }
                }
            }
        }
    }

    asksAbout?.let { what ->
        val count = if (what == DeletedForGood.LOST) state.lostIds.size else state.chosen.size
        ConfirmDialog(
            title = stringResource(R.string.deleted_ask_title),
            message = pluralStringResource(R.plurals.deleted_ask_message, count, count),
            confirmLabel = stringResource(R.string.deleted_for_good),
            onConfirm = {
                asksAbout = null
                view.confirmTick()
                actions.onDeleteForGood(what)
            },
            onDismiss = { asksAbout = null },
            destructive = true
        )
    }
}

@Composable
private fun NothingDeleted() = EmptyState(
    icon = Icons.Default.DeleteOutline,
    title = stringResource(R.string.deleted_empty_title),
    message = stringResource(R.string.deleted_intro, DataMaintenance.KEEP_DELETED_DAYS)
)

@Composable
private fun Intro() = Text(
    text = stringResource(R.string.deleted_intro, DataMaintenance.KEEP_DELETED_DAYS),
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    style = MaterialTheme.typography.bodyMedium
)

private fun LazyListScope.entries(state: DeletedUiState, actions: DeletedActions) {
    item(key = "all") {
        TextButton(
            onClick = actions.onAllToggled,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .heightIn(min = 48.dp)
        ) { Text(stringResource(if (state.areAllChosen) R.string.deleted_choose_none else R.string.deleted_choose_all)) }
    }
    state.entries.groupBy { it.daysLeft }.forEach { (daysLeft, entries) ->
        item(key = daysLeft, contentType = "days") { // not UI text
            SectionHeading(
                text = pluralStringResource(R.plurals.deleted_days_left, daysLeft, daysLeft),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
            )
        }
        items(entries, key = { it.id }, contentType = { "transaction" }) { entry -> // not UI text
            DeletedRow(entry, isChosen = entry.id in state.chosen, today = state.today, onToggled = { actions.onToggled(entry.id) })
        }
    }
}

@Composable
private fun DeletedRow(entry: DeletedEntry, isChosen: Boolean, today: Long, onToggled: () -> Unit) {
    val fee = entry.fee?.item
    TransactionRow(
        row = entry.row,
        onClick = onToggled,
        date = dayLabel(entry.row.item.transaction.timestamp, today),
        more = fee?.let { stringResource(R.string.deleted_with_fee, formatMoney(it.amountInWallet, it.unit)) },
        showPicture = false,
        isChosen = isChosen
    )
}

/** What nobody can put back, and why. */
@Composable
private fun Lost(count: Int, isEnabled: Boolean, onDelete: () -> Unit) {
    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp)) {
        Text(
            text = pluralStringResource(R.plurals.deleted_lost, count, count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(
            onClick = onDelete,
            enabled = isEnabled,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) { Text(stringResource(R.string.deleted_for_good)) }
    }
}

/** What can be done with those that are chosen. Read out when their number changes. */
@Composable
private fun ChosenBar(count: Int, isEnabled: Boolean, onPutBack: () -> Unit, onDelete: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = MAX_LINE_WIDTH)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = pluralStringResource(R.plurals.deleted_chosen, count, count),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = onPutBack, enabled = isEnabled) { Text(stringResource(R.string.deleted_put_back_action)) }
                    OutlinedButton(
                        onClick = onDelete,
                        enabled = isEnabled,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text(stringResource(R.string.deleted_for_good)) }
                }
            }
        }
    }
}

/** The menu of the list with all transactions, which leads to those that are no longer in it. */
@Composable
fun DeletedMenu(onOpenDeleted: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.deleted_title)) },
                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
                onClick = {
                    isOpen = false
                    onOpenDeleted()
                }
            )
        }
    }
}
