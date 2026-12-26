package com.youssefsolh.personalwallet.presentation.worth

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.worth.toHolding
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormDialog
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatNumber
import com.youssefsolh.personalwallet.presentation.ui.common.unlessHidden
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu

/** What the page of a thing can ask for. */
class BelongingActions(
    val onBack: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onStartValue: () -> Unit = {},
    val onValueChanged: (String) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSaveValue: () -> Unit = {},
    val onStopValue: () -> Unit = {},
    val onMarkGone: () -> Unit = {},
    val onDeleteValue: (BelongingValue) -> Unit = {},
    val onDelete: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun BelongingScreen(belongingId: String, onNavigateBack: () -> Unit, onEdit: () -> Unit, viewModel: BelongingViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.watch(belongingId) }
    GoOnWhenSaved(state.isGone, onNavigateBack)
    BelongingContent(
        state = state,
        actions = BelongingActions(
            onBack = onNavigateBack,
            onEdit = onEdit,
            onStartValue = viewModel::startValue,
            onValueChanged = viewModel::onValueChanged,
            onDatePicked = viewModel::onDatePicked,
            onSaveValue = viewModel::saveValue,
            onStopValue = viewModel::stopValue,
            onMarkGone = viewModel::markGone,
            onDeleteValue = viewModel::delete,
            onDelete = viewModel::delete,
            onRetry = { viewModel.watch(belongingId) },
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** One thing, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BelongingContent(state: BelongingUiState, actions: BelongingActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val item = state.item
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(item?.belonging?.name.orEmpty()) },
                navigationIcon = { BackButton(actions.onBack) },
                actions = { if (item != null) BelongingMenu(actions, isThere = item.valueOn(state.today)?.value?.signum() == 1) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val page = Modifier.padding(padding)
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), page, actions.onRetry)

            item == null -> LoadingState(page)

            else -> PageList(
                modifier = page,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "now") { NowCard(item, state) }
                item(key = "new") {
                    Button(onClick = actions.onStartValue, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.worth_value_new))
                    }
                }
                item(key = "values") { SectionHeading(stringResource(R.string.worth_values_title), Modifier.padding(top = 8.dp)) }
                // The last one that is left can't go: then nobody would know what the thing is worth
                items(item.values.reversed(), key = { it.id }) { ValueLine(it, state, canGo = item.values.size > 1, onDelete = { actions.onDeleteValue(it) }) }
            }
        }
    }
    state.newValue?.let { ValueDialog(it, state, actions) }
}

@Composable
private fun BelongingMenu(actions: BelongingActions, isThere: Boolean) {
    var isOpen by remember { mutableStateOf(false) }

    @Composable
    fun Item(text: String, @DrawableRes icon: Int, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = {
            isOpen = false
            onClick()
        }
    )

    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(painterResource(R.drawable.symbol_more_vert), contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            Item(stringResource(R.string.action_edit), R.drawable.symbol_edit, actions.onEdit)
            if (isThere) Item(stringResource(R.string.worth_gone), R.drawable.symbol_sell, actions.onMarkGone)
            Item(stringResource(R.string.action_delete), R.drawable.symbol_delete, actions.onDelete)
        }
    }
}

@Composable
private fun NowCard(item: BelongingWithValues, state: BelongingUiState) = Card(modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val holding = item.toHolding(state.today)
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        val thing = item.belonging
        Text(text = stringResource(thing.kind.labelRes), style = MaterialTheme.typography.titleMedium)
        if (holding.amount.signum() == 0) {
            Text(text = stringResource(R.string.worth_gone_line), style = MaterialTheme.typography.titleLarge)
        } else {
            Text(text = stringResource(R.string.forecast_about, formatMoney(holding.amount, state.unit)), style = MaterialTheme.typography.headlineMedium)
        }
        holding.valuedOn?.let {
            Text(
                text = stringResource(if (holding.isOld) R.string.worth_old_value else R.string.worth_value_from, formatDay(it)),
                style = MaterialTheme.typography.bodyMedium,
                color = if (holding.isOld) MaterialTheme.colorScheme.tertiary else quiet
            )
        }
        thing.quantity?.let {
            // So much gold tells what it is worth
            Text(text = listOfNotNull(unlessHidden { formatNumber(it) }, thing.unit).joinToString(" "), style = MaterialTheme.typography.bodyLarge)
        }
        if (thing.note.isNotEmpty()) Text(text = thing.note, style = MaterialTheme.typography.bodyMedium, color = quiet)
    }
}

@Composable
private fun ValueLine(value: BelongingValue, state: BelongingUiState, canGo: Boolean, onDelete: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val day = formatDay(value.day)
        Column(modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics(mergeDescendants = true) { }) {
            Text(
                text = if (value.value.signum() == 0) stringResource(R.string.worth_gone_line) else formatMoney(value.value, state.unit),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(text = day, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (canGo) {
            IconButton(onClick = onDelete, enabled = !state.isBusy) {
                Icon(painterResource(R.drawable.symbol_delete), contentDescription = stringResource(R.string.cd_worth_value_delete, day))
            }
        }
    }

@Composable
private fun ValueDialog(new: NewValue, state: BelongingUiState, actions: BelongingActions) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    FormDialog(
        title = stringResource(R.string.worth_value_new),
        hasChanges = new.text.isNotEmpty(),
        isBusy = state.isBusy,
        onSave = actions.onSaveValue,
        onClose = actions.onStopValue
    ) {
        AmountField(
            value = new.text,
            onValueChange = actions.onValueChanged,
            label = stringResource(R.string.worth_value_label),
            unit = state.unit,
            error = new.error,
            hint = stringResource(R.string.worth_value_hint),
            onDone = actions.onSaveValue
        )
        PickerField(
            label = stringResource(R.string.transaction_date_label),
            value = formatDay(new.day),
            placeholder = "",
            onClick = { isChoosing = true },
            error = new.dateError,
            trailingIcon = R.drawable.symbol_calendar_today
        )
    }
    if (isChoosing) DayPickerDialog(initial = momentOf(new.day), onPicked = actions.onDatePicked, onDismiss = { isChoosing = false })
}
