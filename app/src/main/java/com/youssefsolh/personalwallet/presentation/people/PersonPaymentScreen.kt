package com.youssefsolh.personalwallet.presentation.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.PaidDebt
import com.youssefsolh.personalwallet.domain.util.PaymentPlan
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import java.math.BigDecimal

/** What the form for a payment can ask for. */
class PersonPaymentActions(
    val onSideSelected: (PaymentSide) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onWalletSelected: (Wallet?) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Records a payment for the debts with the person of this [name], or with [settlesUp] settles all of them. */
@Composable
fun PersonPaymentScreen(
    name: String,
    settlesUp: Boolean,
    onNavigateBack: () -> Unit,
    viewModel: PersonPaymentViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    LaunchedEffect(name, settlesUp) { viewModel.start(name, settlesUp) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) currentOnNavigateBack()
    }

    val actions = remember(viewModel) {
        PersonPaymentActions(
            onSideSelected = viewModel::onSideSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onWalletSelected = viewModel::onWalletSelected,
            onDatePicked = viewModel::onDatePicked,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    PersonPaymentContent(state = state.copy(settlesUp = settlesUp), actions = actions, onNavigateBack = onNavigateBack)
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonPaymentContent(state: PersonPaymentUiState, actions: PersonPaymentActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val title = stringResource(if (state.settlesUp) R.string.settle_up else R.string.debt_payment_add)

    Scaffold(
        topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { BackButton(onNavigateBack) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(message = state.loadError.asString(), modifier = Modifier.padding(padding))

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
                PersonHeading(state.name)
                if (state.settlesUp) {
                    Text(
                        text = stringResource(R.string.settle_up_message),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.sides.size > 1) Sides(state, actions.onSideSelected)
                val plan = state.plan
                if (state.settlesUp) {
                    if (plan != null) Difference(state, plan)
                } else {
                    AmountField(
                        value = state.amount,
                        onValueChange = actions.onAmountChanged,
                        label = stringResource(R.string.transaction_amount_label),
                        unit = state.unit,
                        error = state.amountError,
                        hint = stringResource(R.string.person_payment_open, formatMoney(state.open, state.unit)),
                        imeAction = ImeAction.Done
                    )
                }
                // Without money that changes hands no wallet is needed
                if (!state.settlesUp || plan != null && plan.amount.signum() > 0) WalletField(state, actions.onWalletSelected)
                DateField(state.date, actions.onDatePicked)
                if (plan != null) Preview(state, plan)
                SubmitButton(
                    text = title,
                    onClick = actions.onSave,
                    busy = state.isSaving || state.isSaved,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun PersonHeading(name: String) = Row(
    modifier = Modifier.padding(bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
) {
    PersonAvatar(name, size = 40.dp)
    Text(text = name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** Which debts the payment is for, when there is more than one possibility. */
@Composable
private fun Sides(state: PersonPaymentUiState, onSelected: (PaymentSide) -> Unit) {
    SectionHeading(stringResource(R.string.person_payment_for))
    FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.sides.forEach { side ->
            val balance = state.balances.first { it.currency == side.currency }
            val amount = if (state.settlesUp) balance.difference.abs() else balance.of(side.direction)
            ChoiceChip(
                selected = side == state.side,
                onClick = { onSelected(side) },
                label = stringResource(
                    R.string.people_label_and_amount,
                    stringResource(if (state.settlesUp) differenceLabel(balance.difference) else side.direction.labelRes()),
                    formatMoney(amount, state.unitOf(side.currency))
                )
            )
        }
    }
}

/** What both owe, and what is left of that for one of them to pay. */
@Composable
private fun Difference(state: PersonPaymentUiState, plan: PaymentPlan) {
    val balance = state.balance ?: return
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                R.string.debts_total_owed_to_you to balance.owedToUser,
                R.string.debts_total_you_owe to balance.owedByUser
            ).forEach { (label, amount) -> Sum(stringResource(label), amount, state, isResult = false) }
            HorizontalDivider()
            Sum(stringResource(R.string.settle_up_difference), plan.amount, state, isResult = true)
            val amount = formatMoney(plan.amount, state.unit)
            Text(
                when {
                    plan.amount.signum() == 0 -> stringResource(R.string.settle_up_even)
                    plan.direction == DebtDirection.LENT -> stringResource(R.string.settle_up_person_pays, state.name, amount)
                    else -> stringResource(R.string.settle_up_you_pay, state.name, amount)
                }
            )
        }
    }
}

@Composable
private fun Sum(label: String, amount: BigDecimal, state: PersonPaymentUiState, isResult: Boolean) {
    val style = if (isResult) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Column(modifier = Modifier.semantics(mergeDescendants = true) { }) {
        LineWithAmount(amount = { Text(text = formatMoney(amount, state.unit), style = style) }) {
            Text(text = label, style = style)
        }
    }
}

@Composable
private fun WalletField(state: PersonPaymentUiState, onSelected: (Wallet?) -> Unit) = WalletDropdown(
    label = stringResource(
        if (state.side?.direction == DebtDirection.LENT) R.string.transfer_to_label else R.string.transfer_from_label
    ),
    selected = state.wallet,
    wallets = state.walletsForPayment,
    onSelected = { onSelected(it) },
    modifier = Modifier.fillMaxWidth(),
    noneLabel = stringResource(R.string.debt_no_wallet),
    onNoneSelected = { onSelected(null) }
)

@Composable
private fun DateField(date: Long, onPicked: (pickerMillis: Long) -> Unit) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label = stringResource(R.string.transaction_date_label),
        value = formatDate(date),
        placeholder = "",
        onClick = { isChoosing = true },
        trailingIcon = Icons.Default.CalendarToday
    )
    if (isChoosing) DayPickerDialog(initial = date, onPicked = onPicked, onDismiss = { isChoosing = false })
}

/** Which debts the payment settles, and what stays open. */
@Composable
private fun Preview(state: PersonPaymentUiState, plan: PaymentPlan) {
    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(stringResource(R.string.person_payment_preview))
        if (plan.debts.size > 1 && !state.settlesUp) {
            Text(
                text = stringResource(R.string.person_payment_order),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                plan.debts.forEachIndexed { index, debt ->
                    if (index > 0) HorizontalDivider()
                    PaidDebtLine(debt, state)
                }
            }
        }
    }
}

@Composable
private fun PaidDebtLine(paid: PaidDebt, state: PersonPaymentUiState) {
    val debt = paid.item.debt
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val date = stringResource(
        if (debt.direction == DebtDirection.LENT) R.string.debt_lent_on else R.string.debt_borrowed_on, formatDate(debt.date)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics(mergeDescendants = true) { }
    ) {
        LineWithAmount(
            amount = {
                if (paid.paid.signum() > 0) {
                    Text(text = formatMoney(paid.paid, state.unit), style = MaterialTheme.typography.titleMedium)
                }
            }
        ) {
            Text(
                text = debt.description.ifBlank { date },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (debt.description.isNotBlank()) Text(text = date, style = MaterialTheme.typography.bodyMedium, color = quiet)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (paid.isSettled) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = if (paid.isSettled) {
                        stringResource(R.string.debt_settled)
                    } else {
                        stringResource(R.string.person_payment_left, formatMoney(paid.left, state.unit))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (paid.isSettled) MaterialTheme.colorScheme.primary else quiet
                )
            }
        }
    }
}
