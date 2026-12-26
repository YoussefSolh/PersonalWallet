package com.youssefsolh.personalwallet.presentation.ui.screen

import com.youssefsolh.personalwallet.presentation.people.withSetOffs
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotos
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormDialog
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.TickWhenChanged
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.viewmodel.PaymentForm
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtRow
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtViewModel

/** What the screen of one debt can ask for. */
class PersonDebtActions(
    val onStartPayment: () -> Unit = {},
    val onClosePayment: () -> Unit = {},
    val onPaymentAmountChanged: (String) -> Unit = {},
    val onPaymentWalletSelected: (Wallet?) -> Unit = {},
    val onPaymentDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSavePayment: () -> Unit = {},
    val onDeletePayment: (paymentId: String) -> Unit = {},
    val onDelete: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun PersonDebtScreen(
    debtId: String,
    onNavigateBack: () -> Unit,
    onEdit: (debtId: String) -> Unit,
    onOpenPerson: (name: String) -> Unit,
    onOpenExpense: (expenseId: String) -> Unit = {},
    viewModel: PersonDebtViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasPaymentChanges by viewModel.hasPaymentChanges.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(debtId) { viewModel.start(debtId) }
    GoOnWhenSaved(state.isDeleted, onNavigateBack)

    val actions = remember(viewModel) {
        PersonDebtActions(
            onStartPayment = viewModel::startPayment,
            onClosePayment = viewModel::closePayment,
            onPaymentAmountChanged = viewModel::onPaymentAmountChanged,
            onPaymentWalletSelected = viewModel::onPaymentWalletSelected,
            onPaymentDatePicked = viewModel::onPaymentDatePicked,
            onSavePayment = viewModel::savePayment,
            onDeletePayment = viewModel::deletePayment,
            onDelete = viewModel::delete,
            onMessageShown = viewModel::clearMessage
        )
    }
    PersonDebtContent(
        state = state,
        actions = actions,
        onNavigateBack = onNavigateBack,
        onEdit = { onEdit(debtId) },
        onOpenPerson = onOpenPerson,
        onOpenExpense = onOpenExpense,
        hasPaymentChanges = hasPaymentChanges,
        photos = { RecordPhotos(debtId) }
    )
}

/** One debt, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonDebtContent(
    state: PersonDebtUiState,
    actions: PersonDebtActions,
    onNavigateBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenPerson: (name: String) -> Unit = {},
    onOpenExpense: (expenseId: String) -> Unit = {},
    /** Something on the form for a payment would be lost. */
    hasPaymentChanges: Boolean = false,
    photos: (@Composable () -> Unit)? = null
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    val row = state.row
    TickWhenChanged(row?.item?.payments?.size)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = row?.item?.debt?.person ?: stringResource(R.string.debts_untitled),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    if (row != null && state.loadError == null) {
                        IconButton(onClick = onEdit) {
                            Icon(painterResource(R.drawable.symbol_edit), contentDescription = stringResource(R.string.action_edit))
                        }
                        // Of a bill only what is open can be let go. The rest is deleted with the expense
                        if (row.item.debt.expenseId == null || !row.item.isSettled) {
                            IconButton(onClick = { confirmingDelete = true }) {
                                Icon(painterResource(R.drawable.symbol_delete), contentDescription = stringResource(R.string.action_delete))
                            }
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

            row == null -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .inTheMiddle()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                DebtSummary(row)
                if (!row.item.isSettled) {
                    Button(
                        onClick = actions.onStartPayment,
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.debt_payment_add)) }
                }
                row.item.debt.expenseId?.let { id -> FromExpense(state.expenseName) { onOpenExpense(id) } }
                TextButton(onClick = { onOpenPerson(row.item.debt.person) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.person_all_debts, row.item.debt.person),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                if (photos != null) {
                    SectionHeading(stringResource(R.string.photos_title))
                    photos()
                }
                SectionHeading(stringResource(R.string.debt_payments_title))
                if (row.item.payments.isEmpty()) {
                    Text(
                        text = stringResource(R.string.debt_payments_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                row.item.payments.forEach { payment ->
                    PaymentRow(payment, row.unit, enabled = !state.isBusy) { actions.onDeletePayment(payment.id) }
                }
            }
        }
    }

    if (row != null && state.payment != null) {
        FormDialog(
            title = stringResource(R.string.debt_payment_add),
            hasChanges = hasPaymentChanges,
            isBusy = state.isBusy,
            onSave = actions.onSavePayment,
            onClose = actions.onClosePayment
        ) { PaymentFields(state.payment, row, state.wallets, actions) }
    }
    if (confirmingDelete && row?.item?.debt?.expenseId != null) {
        GiveUpDialog(
            row = row,
            onConfirm = {
                confirmingDelete = false
                actions.onDelete()
            },
            onDismiss = { confirmingDelete = false }
        )
    } else if (confirmingDelete) {
        ConfirmDialog(
            title = stringResource(R.string.debt_delete_title),
            message = withSetOffs(stringResource(R.string.debt_delete_message), row?.item?.payments.orEmpty()),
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

/** Which bill the debt came from. There it is changed and deleted. */
@Composable
private fun FromExpense(name: UiText?, onOpen: () -> Unit) = Column {
    if (name != null) Text(stringResource(R.string.share_debt_from, name.asString()), color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(onClick = onOpen) { Text(stringResource(R.string.share_debt_open)) }
}

/** Deleting a debt of a bill does not undo what was spent, so the question is another one. */
@Composable
private fun GiveUpDialog(row: PersonDebtRow, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val isLent = row.item.debt.direction == DebtDirection.LENT
    ConfirmDialog(
        title = stringResource(if (isLent) R.string.share_give_up_lent_title else R.string.share_give_up_borrowed_title),
        message = stringResource(
            if (isLent) R.string.share_give_up_lent_message else R.string.share_give_up_borrowed_message,
            row.item.debt.person,
            formatMoney(row.item.remaining, row.unit)
        ),
        confirmLabel = stringResource(if (isLent) R.string.share_give_up_lent else R.string.share_give_up_borrowed),
        destructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

@Composable
private fun DebtSummary(row: PersonDebtRow) {
    val debt = row.item.debt
    val lent = debt.direction == DebtDirection.LENT
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) { },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(
                    when {
                        row.item.isSettled -> R.string.debt_settled
                        lent -> R.string.debt_owes_you
                        else -> R.string.debt_you_owe
                    }
                ),
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = formatMoney(row.item.remaining, row.unit),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            LinearProgressIndicator(
                progress = { (row.item.paid.toDouble() / debt.amount.toDouble()).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clearAndSetSemantics { },
                drawStopIndicator = {}
            )
            Text(
                stringResource(
                    R.string.debt_paid_of,
                    formatMoney(row.item.paid, row.unit),
                    formatMoney(debt.amount, row.unit)
                )
            )
            if (debt.description.isNotEmpty()) Text(debt.description)
            Text(
                text = stringResource(if (lent) R.string.debt_lent_on else R.string.debt_borrowed_on, formatDate(debt.date)),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            DueText(row)
        }
    }
}

/** "Due Mar 20" or "Overdue since Mar 20"; nothing without a due date or once settled. */
@Composable
fun DueText(row: PersonDebtRow) {
    val due = row.item.debt.dueDate
    if (due == null || row.item.isSettled) return
    Text(
        text = stringResource(if (row.isOverdue) R.string.debt_overdue else R.string.debt_due_on, formatDate(due)),
        style = MaterialTheme.typography.bodyMedium,
        color = if (row.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun PaymentRow(payment: DebtPayment, unit: MoneyUnit, enabled: Boolean, onDelete: () -> Unit) {
    val amount = formatMoney(payment.amount, unit)
    val date = formatDate(payment.date)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = amount, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = if (payment.transactionId == null) {
                    stringResource(R.string.debt_payment_no_wallet, date)
                } else {
                    date
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onDelete, enabled = enabled) {
            Icon(painterResource(R.drawable.symbol_delete), contentDescription = stringResource(R.string.cd_debt_payment_delete, amount, date))
        }
    }
}

/** What a payment consists of. In a dialog on the page of the debt. */
@Composable
internal fun PaymentFields(form: PaymentForm, row: PersonDebtRow, wallets: List<Wallet>, actions: PersonDebtActions) {
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    val lent = row.item.debt.direction == DebtDirection.LENT
    AmountField(
        value = form.amount,
        onValueChange = actions.onPaymentAmountChanged,
        label = stringResource(R.string.transaction_amount_label),
        unit = row.unit,
        error = form.amountError,
        imeAction = ImeAction.Done
    )
    WalletDropdown(
        label = stringResource(if (lent) R.string.transfer_to_label else R.string.transfer_from_label),
        selected = wallets.firstOrNull { it.id == form.walletId },
        wallets = wallets,
        onSelected = { actions.onPaymentWalletSelected(it) },
        noneLabel = stringResource(R.string.debt_no_wallet),
        onNoneSelected = { actions.onPaymentWalletSelected(null) }
    )
    PickerField(
        label = stringResource(R.string.transaction_date_label),
        value = formatDate(form.date),
        placeholder = "",
        onClick = { choosingDate = true },
        trailingIcon = R.drawable.symbol_calendar_today
    )
    if (choosingDate) {
        DayPickerDialog(initial = form.date, onPicked = actions.onPaymentDatePicked, onDismiss = { choosingDate = false })
    }
}
