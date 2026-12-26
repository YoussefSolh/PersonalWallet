package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.cards.InstalmentFacts
import com.youssefsolh.personalwallet.presentation.planning.rememberNotificationPermission
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionFields
import com.youssefsolh.personalwallet.presentation.times.TimesField
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.TypeSelector
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.window.FieldMenu
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringViewModel
import kotlinx.coroutines.launch

/** What the form for a recurring transaction can ask for. */
class EditRecurringActions(
    val onTypeSelected: (TransactionType) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onDescriptionChanged: (String) -> Unit = {},
    val onCategorySelected: (Category) -> Unit = {},
    val onPaidWith: (Wallet, DebitCard?) -> Unit = { _, _ -> },
    val onDestinationSelected: (Wallet) -> Unit = {},
    val onFrequencySelected: (RecurrenceFrequency) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onAsksFirstChanged: (Boolean) -> Unit = {},
    val onSubscriptionChanged: (Boolean) -> Unit = {},
    val onTrialPicked: (pickerMillis: Long?) -> Unit = {},
    val onEndPicked: (pickerMillis: Long?) -> Unit = {},
    val onTimesChanged: (String) -> Unit = {},
    val onPausedChanged: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onBacklogAnswered: (add: Boolean) -> Unit = {},
    val onDelete: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Creates a recurring transaction, which is a subscription at first with [asSubscription], or edits [ruleId] when one is given. */
@Composable
fun EditRecurringScreen(
    onNavigateBack: () -> Unit,
    ruleId: String? = null,
    asSubscription: Boolean = false,
    viewModel: EditRecurringViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)

    LaunchedEffect(ruleId) { viewModel.start(ruleId, asSubscription) }
    GoOnWhenSaved(state.isDone, onNavigateBack)

    val scope = rememberCoroutineScope()
    val askPermission = rememberNotificationPermission { isAllowed -> if (!isAllowed) viewModel.onNotificationsRefused() }
    val actions = remember(viewModel, askPermission) {
        EditRecurringActions(
            onTypeSelected = viewModel::onTypeSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onDescriptionChanged = viewModel::onDescriptionChanged,
            onCategorySelected = viewModel::onCategorySelected,
            onPaidWith = viewModel::onPaidWith,
            onDestinationSelected = viewModel::onDestinationSelected,
            onFrequencySelected = viewModel::onFrequencySelected,
            onDatePicked = viewModel::onDatePicked,
            onAsksFirstChanged = { asksFirst ->
                viewModel.onAsksFirstChanged(asksFirst)
                // Who wants to be asked wants to be told when it is time
                if (asksFirst) scope.launch { if (viewModel.remindsOfBills()) askPermission() }
            },
            onSubscriptionChanged = viewModel::onSubscriptionChanged,
            onTrialPicked = viewModel::onTrialPicked,
            onEndPicked = viewModel::onEndPicked,
            onTimesChanged = viewModel::onTimesChanged,
            onPausedChanged = viewModel::onPausedChanged,
            onSave = viewModel::save,
            onBacklogAnswered = viewModel::onBacklogAnswered,
            onDelete = viewModel::delete,
            onMessageShown = viewModel::clearMessage
        )
    }
    EditRecurringContent(
        state = state.copy(isEditMode = ruleId != null),
        actions = actions,
        onNavigateBack = askBeforeLeaving(hasChanges, onNavigateBack)
    )
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun EditRecurringContent(state: EditRecurringUiState, actions: EditRecurringActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    var choosingEnd by rememberSaveable { mutableStateOf(false) }

    FormPage(
        title = stringResource(if (state.isEditMode) R.string.recurring_edit else R.string.recurring_add),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.recurring_submit),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.isDone
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError,
        actions = {
            if (state.isEditMode && !state.isLoading && state.loadError == null) {
                IconButton(onClick = actions.onDelete) {
                    Icon(painterResource(R.drawable.symbol_delete), contentDescription = stringResource(R.string.action_delete))
                }
            }
        }
    ) {
        if (state.instalments == null) {
            TypeSelector(selected = state.type, onSelected = actions.onTypeSelected)
            AmountField(
                value = state.amount,
                onValueChange = actions.onAmountChanged,
                label = stringResource(R.string.transaction_amount_label),
                unit = state.wallet?.unit,
                error = state.amountError
            )
        } else {
            InstalmentFacts(state.instalments, state.wallet)
        }
        WalletDropdown(
            label = stringResource(
                when (state.type) {
                    TransactionType.TRANSFER -> R.string.transfer_from_label
                    else -> R.string.wallet_title_fallback
                }
            ),
            selected = state.wallet,
            wallets = state.walletChoices,
            onSelected = { actions.onPaidWith(it, null) },
            modifier = Modifier.fillMaxWidth(),
            error = state.walletError,
            selectedCard = state.debitCard,
            cards = state.debitCardChoices,
            onCardSelected = actions.onPaidWith
        )
        state.debitCard?.takeIf { !it.isActive }?.let { card ->
            Text(
                text = stringResource(R.string.recurring_card_off, ownDirection(card.name)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.type == TransactionType.TRANSFER) {
            WalletDropdown(
                label = stringResource(R.string.transaction_destination_label),
                selected = state.destination,
                wallets = state.otherWallets,
                onSelected = actions.onDestinationSelected,
                modifier = Modifier.fillMaxWidth(),
                error = state.destinationError,
                enabled = state.otherWallets.isNotEmpty()
            )
        } else {
            PickerField(
                label = stringResource(R.string.transaction_category_label),
                value = categoryDisplayName(state.categoryId, state.categories.firstOrNull { it.id == state.categoryId }?.name),
                placeholder = "",
                onClick = { choosingCategory = true }
            )
        }
        FormTextField(
            value = state.description,
            onValueChange = actions.onDescriptionChanged,
            label = stringResource(R.string.transaction_description_optional_label),
            placeholder = stringResource(R.string.recurring_description_hint),
            error = state.descriptionError,
            imeAction = ImeAction.Done
        )
        if (state.instalments == null) {
            FrequencyDropdown(selected = state.frequency, onSelected = actions.onFrequencySelected)
            PickerField(
                label = stringResource(
                    if (state.isEditMode) R.string.recurring_next_label else R.string.recurring_first_label
                ),
                value = formatDate(state.nextDate),
                placeholder = "",
                onClick = { choosingDate = true },
                error = state.dateError,
                trailingIcon = R.drawable.symbol_calendar_today
            )
            PickerField(
                label = stringResource(R.string.recurring_end_label),
                value = state.lastDay?.let { formatDate(it) },
                placeholder = stringResource(R.string.recurring_end_none),
                onClick = { choosingEnd = true },
                error = state.endError,
                trailingIcon = R.drawable.symbol_calendar_today
            )
            if (state.endDate != null) {
                TextButton(onClick = { actions.onEndPicked(null) }) {
                    Text(stringResource(R.string.recurring_end_remove))
                }
            }
            TimesField(state, actions.onTimesChanged)
            SwitchRow(
                title = stringResource(R.string.recurring_asks_title),
                subtitle = stringResource(R.string.recurring_asks_message),
                checked = state.asksFirst,
                onCheckedChange = actions.onAsksFirstChanged
            )
            if (state.canBeSubscription) {
                SubscriptionFields(state.isSubscription, state.trialEndsOn, state.nextDate, actions.onSubscriptionChanged, actions.onTrialPicked)
            }
        }
        if (state.isEditMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = state.isPaused,
                        role = Role.Switch,
                        onValueChange = actions.onPausedChanged
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = stringResource(R.string.recurring_pause), modifier = Modifier.weight(1f))
                Switch(checked = state.isPaused, onCheckedChange = null)
            }
        }
    }

    if (choosingCategory) {
        CategoryDialog(
            categories = state.categories,
            selectedId = state.categoryId,
            onSelected = {
                choosingCategory = false
                actions.onCategorySelected(it)
            },
            onDismiss = { choosingCategory = false }
        )
    }
    if (choosingDate) {
        DayPickerDialog(initial = state.nextDate, onPicked = actions.onDatePicked, onDismiss = { choosingDate = false })
    }
    if (choosingEnd) {
        DayPickerDialog(
            initial = state.lastDay ?: state.nextDate,
            onPicked = { actions.onEndPicked(it) },
            onDismiss = { choosingEnd = false }
        )
    }
    state.backlog?.let { count ->
        ConfirmDialog(
            title = stringResource(R.string.recurring_backlog_title),
            message = pluralStringResource(R.plurals.recurring_backlog_message, count, count),
            confirmLabel = stringResource(R.string.recurring_backlog_confirm),
            onConfirm = { actions.onBacklogAnswered(true) },
            onDismiss = { actions.onBacklogAnswered(false) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrequencyDropdown(selected: RecurrenceFrequency, onSelected: (RecurrenceFrequency) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = stringResource(selected.labelRes()),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(stringResource(R.string.recurring_frequency_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true)
        )
        FieldMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            RecurrenceFrequency.entries.forEach { frequency ->
                DropdownMenuItem(
                    text = { Text(stringResource(frequency.labelRes())) },
                    onClick = {
                        expanded = false
                        onSelected(frequency)
                    }
                )
            }
        }
    }
}
