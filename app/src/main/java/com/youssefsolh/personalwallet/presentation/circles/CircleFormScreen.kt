package com.youssefsolh.personalwallet.presentation.circles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.screen.labelRes
import com.youssefsolh.personalwallet.presentation.ui.window.FieldMenu

/** What the form of a circle can ask for. */
class CircleFormActions(
    val onNameChanged: (String) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onWalletSelected: (Wallet?) -> Unit = {},
    val onRateChanged: (String) -> Unit = {},
    val onFetchRate: () -> Unit = {},
    val onFrequencySelected: (RecurrenceFrequency) -> Unit = {},
    val onStartPicked: (pickerMillis: Long) -> Unit = {},
    val onRoundsChanged: (String) -> Unit = {},
    val onOrganiserChanged: (Boolean) -> Unit = {},
    val onUpToDateChanged: (Boolean) -> Unit = {},
    val onNoteChanged: (String) -> Unit = {},
    val onShareAdded: (isMe: Boolean) -> Unit = {},
    val onShareChanged: (FormShare) -> Unit = {},
    val onShareRemoved: (id: String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Adds a savings circle, or edits [circleId] when one is given. */
@Composable
fun CircleFormScreen(
    onNavigateBack: () -> Unit,
    onSaved: (circleId: String) -> Unit,
    circleId: String? = null,
    onAddOwnCurrency: () -> Unit = {},
    /** A currency that was added on the way, to be chosen now. */
    newCurrencyCode: String? = null,
    onNewCurrencyUsed: () -> Unit = {},
    viewModel: CircleFormViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    val currentOnNewCurrencyUsed by rememberUpdatedState(onNewCurrencyUsed)
    LaunchedEffect(circleId) { viewModel.start(circleId) }
    LaunchedEffect(newCurrencyCode) {
        if (newCurrencyCode != null) {
            viewModel.onCurrencyAdded(newCurrencyCode)
            currentOnNewCurrencyUsed()
        }
    }
    GoOnWhenSaved(state.savedId != null) { state.savedId?.let(onSaved) }

    val actions = remember(viewModel) {
        CircleFormActions(
            onNameChanged = viewModel::onNameChanged,
            onAmountChanged = viewModel::onAmountChanged,
            onWalletSelected = viewModel::onWalletSelected,
            onRateChanged = viewModel::onRateChanged,
            onFetchRate = viewModel::fetchRate,
            onFrequencySelected = viewModel::onFrequencySelected,
            onStartPicked = viewModel::onStartPicked,
            onRoundsChanged = viewModel::onRoundsChanged,
            onOrganiserChanged = viewModel::onOrganiserChanged,
            onUpToDateChanged = viewModel::onUpToDateChanged,
            onNoteChanged = viewModel::onNoteChanged,
            onShareAdded = viewModel::onShareAdded,
            onShareChanged = viewModel::onShareChanged,
            onShareRemoved = viewModel::onShareRemoved,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    val leave = askBeforeLeaving(hasChanges, onNavigateBack)
    WithCurrencyPicker(
        inApp = state.currencies,
        selectedCode = state.currencyCode,
        onSelected = viewModel::onCurrencyChosen,
        onAddOwn = onAddOwnCurrency
    ) { openPicker ->
        CircleFormContent(state.copy(isEditMode = circleId != null), actions, onChooseCurrency = openPicker, onNavigateBack = leave)
    }
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CircleFormContent(state: CircleFormUiState, actions: CircleFormActions, onChooseCurrency: () -> Unit, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var isChoosingStart by rememberSaveable { mutableStateOf(false) }

    FormPage(
        title = stringResource(if (state.isEditMode) R.string.circle_edit else R.string.circle_add),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.circle_add),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.savedId != null
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError
    ) {
        FormTextField(
            value = state.name,
            onValueChange = actions.onNameChanged,
            label = stringResource(R.string.circle_name_label),
            placeholder = stringResource(R.string.circle_name_hint),
            error = state.nameError
        )
        AmountField(
            value = state.amount,
            onValueChange = actions.onAmountChanged,
            label = stringResource(R.string.circle_amount_label),
            unit = state.unit,
            error = state.amountError,
            hint = stringResource(if (state.isMoneyLocked) R.string.circle_amount_locked else R.string.circle_amount_hint),
            enabled = !state.isMoneyLocked
        )
        if (!state.isMoneyLocked) Frequencies(state.frequency, actions.onFrequencySelected)
        WalletDropdown(
            label = stringResource(R.string.circle_wallet_label),
            selected = state.wallet,
            // With payments the currency stays
            wallets = if (state.isMoneyLocked) state.wallets.filter { it.currency == state.currencyCode } else state.wallets,
            onSelected = { actions.onWalletSelected(it) },
            noneLabel = stringResource(R.string.debt_no_wallet),
            onNoneSelected = { actions.onWalletSelected(null) },
            modifier = Modifier.fillMaxWidth()
        )
        if (state.wallet == null && !state.isMoneyLocked) {
            CurrencySection(
                selected = state.currency,
                onChoose = onChooseCurrency,
                new = state.newCurrency,
                defaultCode = state.defaultCurrencyCode,
                onRateChanged = actions.onRateChanged,
                onFetchRate = actions.onFetchRate,
                error = state.currencyError,
                currencies = state.currencies
            )
        }
        PickerField(
            label = stringResource(R.string.circle_start_label),
            value = dayText(state.startDay),
            placeholder = "",
            onClick = { isChoosingStart = true },
            trailingIcon = R.drawable.symbol_calendar_today
        )
        if (state.hasPast) {
            SwitchRow(
                title = stringResource(R.string.circle_past_title),
                subtitle = stringResource(R.string.circle_past_text),
                checked = state.isUpToDate,
                onCheckedChange = actions.onUpToDateChanged
            )
        }
        NumberField(
            value = state.rounds,
            onValueChange = actions.onRoundsChanged,
            label = stringResource(R.string.circle_rounds_label),
            decimals = 0,
            error = state.roundsError,
            hint = stringResource(R.string.circle_rounds_hint)
        )
        SwitchRow(
            title = stringResource(R.string.circle_organiser_title),
            subtitle = stringResource(R.string.circle_organiser_text),
            checked = state.isOrganiser,
            onCheckedChange = actions.onOrganiserChanged
        )
        Shares(state, actions)
        FormTextField(
            value = state.note,
            onValueChange = actions.onNoteChanged,
            label = stringResource(R.string.circle_note_label),
            imeAction = ImeAction.Done
        )
    }

    if (isChoosingStart) {
        DayPickerDialog(
            initial = LocalDays.start(state.startDay), onPicked = actions.onStartPicked, onDismiss = { isChoosingStart = false }
        )
    }
}

/** How often it is paid, of what groups agree on. */
private val FREQUENCIES = listOf(RecurrenceFrequency.WEEKLY, RecurrenceFrequency.EVERY_TWO_WEEKS, RecurrenceFrequency.MONTHLY)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Frequencies(selected: RecurrenceFrequency, onSelected: (RecurrenceFrequency) -> Unit) =
    FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FREQUENCIES.forEach { ChoiceChip(selected = it == selected, onClick = { onSelected(it) }, label = stringResource(it.labelRes())) }
    }

/** The shares with their turns: the user's own, and with a list for all those of everybody. */
@Composable
private fun Shares(state: CircleFormUiState, actions: CircleFormActions) {
    SectionHeading(stringResource(if (state.isOrganiser) R.string.circle_shares else R.string.circle_my_shares))
    state.sharesError?.let { InlineError(it) }
    state.shares.forEachIndexed { index, share ->
        key(share.id) { ShareCard(share, index + 1, state, actions) }
    }
    if (state.isOrganiser) {
        TextButton(onClick = { actions.onShareAdded(false) }) { Text(stringResource(R.string.circle_add_person)) }
    }
    TextButton(onClick = { actions.onShareAdded(true) }) {
        Text(stringResource(if (state.shares.any { it.isMe }) R.string.circle_add_my_share else R.string.circle_add_me))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareCard(share: FormShare, number: Int, state: CircleFormUiState, actions: CircleFormActions) {
    val isLocked = share.id in state.lockedShares
    val who = if (share.isMe) stringResource(R.string.circle_me) else share.name.ifBlank { formatCount(number) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (share.isMe && !state.isOrganiser) {
                    Text(stringResource(R.string.circle_me), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                } else {
                    // The user's own name is only for the message to the group
                    FormTextField(
                        value = share.name,
                        onValueChange = { actions.onShareChanged(share.copy(name = it)) },
                        label = stringResource(if (share.isMe) R.string.circle_my_name_label else R.string.debt_person_label),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (!isLocked && state.shares.size > 1) {
                    IconButton(onClick = { actions.onShareRemoved(share.id) }) {
                        Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.cd_circle_remove_share, who))
                    }
                }
            }
            FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false, true).forEach { isHalf ->
                    ChoiceChip(
                        selected = share.isHalf == isHalf,
                        onClick = { actions.onShareChanged(share.copy(isHalf = isHalf)) },
                        label = stringResource(if (isHalf) R.string.circle_half else R.string.circle_whole),
                        enabled = !isLocked
                    )
                }
            }
            TurnDropdown(share, state, onSelected = { actions.onShareChanged(share.copy(place = it)) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TurnDropdown(share: FormShare, state: CircleFormUiState, onSelected: (Int?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val enabled = share.place !in state.handedOver
    val undecided = stringResource(R.string.circle_turn_open)
    @Composable
    fun name(place: Int?) = if (place == null) undecided else stringResource(R.string.circle_turn_on, formatCount(place), dayText(state.dayOf(place)))
    ExposedDropdownMenuBox(expanded = isOpen, onExpandedChange = { if (enabled) isOpen = it }) {
        OutlinedTextField(
            value = name(share.place),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(stringResource(R.string.circle_turn_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isOpen) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
        )
        FieldMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            (listOf<Int?>(null) + state.placesFor(share)).forEach { place ->
                DropdownMenuItem(
                    text = { Text(name(place)) },
                    onClick = {
                        isOpen = false
                        onSelected(place)
                    }
                )
            }
        }
    }
}
