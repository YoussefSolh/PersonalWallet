package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsGoal
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WarningText
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.screen.labelRes
import com.youssefsolh.personalwallet.presentation.viewmodel.TransferUiState

/** What the form for moving a goal's money can ask for. */
class GoalMoneyActions(
    val onWalletSelected: (Wallet) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onReceivedChanged: (String) -> Unit = {},
    val onFrequencySelected: (RecurrenceFrequency) -> Unit = {},
    val onFirstDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Puts money aside for a goal, takes some out, or sets up a recurring transfer. */
@Composable
fun GoalMoneyScreen(
    goalId: String,
    mode: GoalMoneyMode,
    onNavigateBack: () -> Unit,
    viewModel: GoalMoneyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    LaunchedEffect(goalId, mode) { viewModel.start(goalId, mode) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) currentOnNavigateBack()
    }

    val actions = remember(viewModel) {
        GoalMoneyActions(
            onWalletSelected = viewModel::onWalletSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onReceivedChanged = viewModel::onReceivedChanged,
            onFrequencySelected = viewModel::onFrequencySelected,
            onFirstDatePicked = viewModel::onFirstDatePicked,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    GoalMoneyContent(state = state.copy(mode = mode), actions = actions, onNavigateBack = onNavigateBack)
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalMoneyContent(state: GoalMoneyUiState, actions: GoalMoneyActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.transfer.message, snackbarHostState, actions.onMessageShown)
    val goal = state.goal
    val title = stringResource(
        when (state.mode) {
            GoalMoneyMode.PUT_ASIDE -> R.string.goal_put_aside
            GoalMoneyMode.TAKE_OUT -> R.string.goal_take_out
            GoalMoneyMode.REGULARLY -> R.string.goal_regular_title
        }
    )

    Scaffold(
        topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { BackButton(onNavigateBack) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.transfer.loadError != null -> ErrorState(
                message = state.transfer.loadError.asString(),
                modifier = Modifier.padding(padding)
            )

            goal == null -> LoadingState(Modifier.padding(padding))

            state.wallets.isEmpty() -> EmptyState(
                icon = Icons.Default.AccountBalanceWallet,
                title = stringResource(R.string.goal_need_wallet_title),
                message = stringResource(R.string.goal_need_wallet_message),
                modifier = Modifier.padding(padding)
            )

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GoalLine(goal)
                Fields(state, goal, actions)
                SubmitButton(
                    text = if (state.mode == GoalMoneyMode.REGULARLY) stringResource(R.string.action_save) else title,
                    onClick = actions.onSave,
                    busy = state.transfer.isSaving || state.isSaved
                )
            }
        }
    }
}

/** Which goal it is about. */
@Composable
private fun GoalLine(goal: SavingsGoal) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CategoryAvatar(icon = goal.symbol, colorHex = null, size = 40.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = goal.name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = savedText(goal),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Fields(state: GoalMoneyUiState, goal: SavingsGoal, actions: GoalMoneyActions) {
    val transfer = state.transfer
    val isOut = state.mode == GoalMoneyMode.TAKE_OUT
    WalletDropdown(
        label = stringResource(if (isOut) R.string.transfer_to_label else R.string.transfer_from_label),
        selected = state.wallet,
        wallets = state.wallets,
        onSelected = actions.onWalletSelected,
        modifier = Modifier.fillMaxWidth(),
        error = state.walletError
    )
    if (state.mode == GoalMoneyMode.REGULARLY) FrequencyChips(state.frequency, actions.onFrequencySelected)
    AmountField(
        value = transfer.amount,
        onValueChange = actions.onAmountChanged,
        label = stringResource(R.string.transaction_amount_label),
        unit = transfer.fromWallet?.unit,
        error = transfer.amountError,
        hint = amountHint(state, goal),
        imeAction = if (state.asksWhatArrived) ImeAction.Next else ImeAction.Done
    )
    if (!isOut && transfer.overdraws) {
        transfer.fromWallet?.let {
            WarningText(stringResource(R.string.transfer_overdraw_warning, it.money(it.balance)))
        }
    }
    if (state.asksWhatArrived) ReceivedField(transfer, actions.onReceivedChanged)
    if (state.mode == GoalMoneyMode.REGULARLY) {
        FirstDateField(state, actions.onFirstDatePicked)
        Text(
            text = stringResource(R.string.goal_regular_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

/** Under the amount: what is planned, so that nobody has to remember it. */
@Composable
private fun amountHint(state: GoalMoneyUiState, goal: SavingsGoal): String? {
    val plan = goal.plan
    return when {
        state.mode == GoalMoneyMode.TAKE_OUT || goal.isReached -> null
        state.mode == GoalMoneyMode.REGULARLY -> {
            val date = goal.wallet.goalDate ?: return stringResource(R.string.goal_to_go, goal.wallet.money(goal.missing))
            val part = state.planned ?: return null
            stringResource(R.string.goal_regular_needed, goal.wallet.money(part), dateInText(date))
        }
        else -> plan?.let { partText(it, goal.wallet) }
            ?: stringResource(R.string.goal_to_go, goal.wallet.money(goal.missing))
    }
}

/** What arrives on the other side when the two have different currencies. The user can correct it. */
@Composable
internal fun ReceivedField(transfer: TransferUiState, onChanged: (String) -> Unit) {
    val to = transfer.toWallet ?: return
    val converted = transfer.convertedAmount
    AmountField(
        value = transfer.received,
        onValueChange = onChanged,
        label = stringResource(R.string.transfer_received_label),
        unit = to.unit,
        error = transfer.receivedError,
        hint = when {
            converted == null -> stringResource(R.string.transfer_received_no_rate)
            transfer.receivedInput != null -> stringResource(R.string.transfer_received_rate, formatOpenly(converted, to.unit))
            else -> stringResource(R.string.transfer_received_hint)
        },
        imeAction = ImeAction.Done
    )
}

/** Hardly anybody puts money aside every day or once a year, so those two are left to the general form. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FrequencyChips(selected: RecurrenceFrequency, onSelected: (RecurrenceFrequency) -> Unit) {
    SectionHeading(stringResource(R.string.recurring_frequency_label))
    FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(RecurrenceFrequency.MONTHLY, RecurrenceFrequency.EVERY_TWO_WEEKS, RecurrenceFrequency.WEEKLY).forEach {
            ChoiceChip(selected = it == selected, onClick = { onSelected(it) }, label = stringResource(it.labelRes()))
        }
    }
}

@Composable
private fun FirstDateField(state: GoalMoneyUiState, onPicked: (pickerMillis: Long) -> Unit) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label = stringResource(R.string.recurring_first_label),
        value = formatDate(state.firstDate),
        placeholder = "",
        onClick = { isChoosing = true },
        error = state.firstDateError,
        trailingIcon = Icons.Default.CalendarToday
    )
    if (isChoosing) {
        DayPickerDialog(initial = state.firstDate, onPicked = onPicked, onDismiss = { isChoosing = false })
    }
}
