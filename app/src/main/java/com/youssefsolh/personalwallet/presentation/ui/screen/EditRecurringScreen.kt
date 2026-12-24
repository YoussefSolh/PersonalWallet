package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.planning.rememberNotificationPermission
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.TypeSelector
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringViewModel
import kotlinx.coroutines.launch

/** What the form for a recurring transaction can ask for. */
class EditRecurringActions(
    val onTypeSelected: (TransactionType) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onDescriptionChanged: (String) -> Unit = {},
    val onCategorySelected: (Category) -> Unit = {},
    val onWalletSelected: (Wallet) -> Unit = {},
    val onDestinationSelected: (Wallet) -> Unit = {},
    val onFrequencySelected: (RecurrenceFrequency) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onAsksFirstChanged: (Boolean) -> Unit = {},
    val onEndPicked: (pickerMillis: Long?) -> Unit = {},
    val onPausedChanged: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onBacklogAnswered: (add: Boolean) -> Unit = {},
    val onDelete: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Creates a recurring transaction, or edits [ruleId] when one is given. */
@Composable
fun EditRecurringScreen(
    onNavigateBack: () -> Unit,
    ruleId: String? = null,
    viewModel: EditRecurringViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(ruleId) { viewModel.start(ruleId) }
    LaunchedEffect(state.isDone) {
        if (state.isDone) currentOnNavigateBack()
    }

    val scope = rememberCoroutineScope()
    val askPermission = rememberNotificationPermission { isAllowed -> if (!isAllowed) viewModel.onNotificationsRefused() }
    val actions = remember(viewModel, askPermission) {
        EditRecurringActions(
            onTypeSelected = viewModel::onTypeSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onDescriptionChanged = viewModel::onDescriptionChanged,
            onCategorySelected = viewModel::onCategorySelected,
            onWalletSelected = viewModel::onWalletSelected,
            onDestinationSelected = viewModel::onDestinationSelected,
            onFrequencySelected = viewModel::onFrequencySelected,
            onDatePicked = viewModel::onDatePicked,
            onAsksFirstChanged = { asksFirst ->
                viewModel.onAsksFirstChanged(asksFirst)
                // Who wants to be asked wants to be told when it is time
                if (asksFirst) scope.launch { if (viewModel.remindsOfBills()) askPermission() }
            },
            onEndPicked = viewModel::onEndPicked,
            onPausedChanged = viewModel::onPausedChanged,
            onSave = viewModel::save,
            onBacklogAnswered = viewModel::onBacklogAnswered,
            onDelete = viewModel::delete,
            onMessageShown = viewModel::clearMessage
        )
    }
    EditRecurringContent(state = state.copy(isEditMode = ruleId != null), actions = actions, onNavigateBack = onNavigateBack)
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditRecurringContent(state: EditRecurringUiState, actions: EditRecurringActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    var choosingEnd by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.isEditMode) R.string.recurring_edit else R.string.recurring_add))
                },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    if (state.isEditMode && !state.isLoading && state.loadError == null) {
                        IconButton(onClick = { confirmingDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding)
            )

            state.isLoading -> LoadingState(Modifier.padding(padding))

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
                TypeSelector(selected = state.type, onSelected = actions.onTypeSelected)
                AmountField(
                    value = state.amount,
                    onValueChange = actions.onAmountChanged,
                    label = stringResource(R.string.transaction_amount_label),
                    unit = state.wallet?.unit,
                    error = state.amountError
                )
                WalletDropdown(
                    label = stringResource(
                        when (state.type) {
                            TransactionType.TRANSFER -> R.string.transfer_from_label
                            else -> R.string.wallet_title_fallback
                        }
                    ),
                    selected = state.wallet,
                    wallets = state.walletChoices,
                    onSelected = actions.onWalletSelected,
                    modifier = Modifier.fillMaxWidth(),
                    error = state.walletError
                )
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
                        value = state.categoryId?.let { id ->
                            categoryDisplayName(id, state.categories.firstOrNull { it.id == id }?.name)
                        },
                        placeholder = stringResource(R.string.transaction_category_select),
                        onClick = { choosingCategory = true },
                        error = state.categoryError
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
                FrequencyDropdown(selected = state.frequency, onSelected = actions.onFrequencySelected)
                PickerField(
                    label = stringResource(
                        if (state.isEditMode) R.string.recurring_next_label else R.string.recurring_first_label
                    ),
                    value = formatDate(state.nextDate),
                    placeholder = "",
                    onClick = { choosingDate = true },
                    error = state.dateError,
                    trailingIcon = Icons.Default.CalendarToday
                )
                PickerField(
                    label = stringResource(R.string.recurring_end_label),
                    value = state.endDate?.let { formatDate(it) },
                    placeholder = stringResource(R.string.recurring_end_none),
                    onClick = { choosingEnd = true },
                    error = state.endError,
                    trailingIcon = Icons.Default.CalendarToday
                )
                if (state.endDate != null) {
                    TextButton(onClick = { actions.onEndPicked(null) }) {
                        Text(stringResource(R.string.recurring_end_remove))
                    }
                }
                SwitchRow(
                    title = stringResource(R.string.recurring_asks_title),
                    subtitle = stringResource(R.string.recurring_asks_message),
                    checked = state.asksFirst,
                    onCheckedChange = actions.onAsksFirstChanged
                )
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
                SubmitButton(
                    text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.recurring_submit),
                    onClick = actions.onSave,
                    busy = state.isSaving || state.isDone
                )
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
            initial = state.endDate ?: state.nextDate,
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
    if (confirmingDelete) {
        ConfirmDialog(
            title = stringResource(R.string.recurring_delete_title),
            message = stringResource(R.string.recurring_delete_message),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmingDelete = false
                actions.onDelete()
            },
            onDismiss = { confirmingDelete = false }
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
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
