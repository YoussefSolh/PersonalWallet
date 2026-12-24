package com.youssefsolh.personalwallet.presentation.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.presentation.home.FittingText
import com.youssefsolh.personalwallet.presentation.home.MoneyList
import com.youssefsolh.personalwallet.presentation.home.isTextLarge
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.TickWhenChanged
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.screen.DueText
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtRow
import java.math.BigDecimal

/** Where the page of a person leads. Each gets the name as it is now, which can have been corrected here. */
class PersonNavigation(
    val onBack: () -> Unit = {},
    val onOpenDebt: (debtId: String) -> Unit = {},
    val onAddDebt: (name: String) -> Unit = {},
    val onPay: (name: String) -> Unit = {},
    val onSettleUp: (name: String) -> Unit = {},
    val onSendStatement: (name: String) -> Unit = {}
)

/** What the page can ask for, beyond going to another screen. */
class PersonActions(
    val onStartRenaming: () -> Unit = {},
    val onNewNameChanged: (String) -> Unit = {},
    val onSaveName: () -> Unit = {},
    val onStopRenaming: () -> Unit = {},
    val onJoin: () -> Unit = {},
    val onDontJoin: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

@Composable
fun PersonScreen(name: String, navigation: PersonNavigation, viewModel: PersonViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasNewName by viewModel.hasNewName.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(name) { viewModel.start(name) }
    val actions = remember(viewModel) {
        PersonActions(
            onStartRenaming = viewModel::startRenaming,
            onNewNameChanged = viewModel::onNewNameChanged,
            onSaveName = viewModel::saveName,
            onStopRenaming = viewModel::stopRenaming,
            onJoin = viewModel::join,
            onDontJoin = viewModel::dontJoin,
            onMessageShown = viewModel::onMessageShown,
            onRetry = viewModel::retry
        )
    }
    PersonContent(state = state, actions = actions, navigation = navigation, hasNewName = hasNewName)
}

/** One person, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonContent(
    state: PersonUiState,
    actions: PersonActions,
    navigation: PersonNavigation,
    /** A corrected name that is not saved would be lost. */
    hasNewName: Boolean = false
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val person = state.person
    TickWhenChanged(person?.name)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(state.name) },
                navigationIcon = { BackButton(navigation.onBack) },
                actions = {
                    if (person != null) {
                        IconButton(onClick = actions.onStartRenaming) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.person_rename))
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (!state.isLoading && state.loadError == null) {
                AddButton(label = stringResource(R.string.debt_add), onClick = { navigation.onAddDebt(state.name) })
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when {
                state.isLoading -> LoadingState()

                state.loadError != null -> ErrorState(message = state.loadError.asString(), onRetry = actions.onRetry)

                person == null -> EmptyState(
                    icon = Icons.Default.Handshake,
                    title = stringResource(R.string.person_gone_title, state.name),
                    message = stringResource(R.string.person_gone_message),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )

                else -> MoneyList {
                    part(key = "summary") { SummaryCard(state) }
                    part(key = "actions") { ActionButtons(state, navigation) }
                    debts(R.string.person_open_title, person.open, state, navigation.onOpenDebt)
                    debts(R.string.person_settled_title, person.settled, state, navigation.onOpenDebt)
                }
            }
        }
    }
    state.rename?.let { RenameDialogs(it, hasNewName = hasNewName, isBusy = state.isBusy, actions) }
}

private fun LazyListScope.part(key: Any, content: @Composable () -> Unit) = item(key = key) {
    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { content() }
}

private fun LazyListScope.debts(
    title: Int,
    debts: List<PersonDebtWithPayments>,
    state: PersonUiState,
    onOpen: (debtId: String) -> Unit
) {
    if (debts.isEmpty()) return
    part(key = title) { SectionHeading(stringResource(title), Modifier.padding(top = 12.dp)) }
    items(debts, key = { it.debt.id }) { item ->
        DebtCard(item, state, onOpen = { onOpen(item.debt.id) })
    }
}

/** What is open all in all, and what that is made of when it is not one sum in one direction. */
@Composable
private fun SummaryCard(state: PersonUiState) {
    val total = state.total
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                state.balances.isEmpty() ->
                    Text(text = stringResource(R.string.person_nothing_open), style = MaterialTheme.typography.titleLarge)

                !total.isUnknown -> LabeledAmount(
                    label = stringResource(
                        when {
                            !total.isBothWays || total.difference.signum() == 0 -> differenceLabel(total.difference)
                            total.difference.signum() > 0 -> R.string.person_difference_owes_you
                            else -> R.string.person_difference_you_owe
                        }
                    ),
                    amount = formatMoney(total.difference.abs(), total.unit),
                    style = MaterialTheme.typography.headlineLarge,
                    note = total.convertedTo?.let { stringResource(R.string.dashboard_total_balance_in, it) }
                )
            }
            val single = state.balances.singleOrNull()
            if (state.balances.size > 1) {
                Balances(state)
            } else if (single?.isBothWays == true) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = if (isTextLarge()) 1 else 2
                ) {
                    DebtDirection.entries.forEach { direction ->
                        LabeledAmount(
                            label = stringResource(direction.labelRes()),
                            amount = formatMoney(single.of(direction), total.unit),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            WithoutRateNote(names = total.withoutRate, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** Every currency on its own, exactly as it is owed. */
@Composable
private fun Balances(state: PersonUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        state.balances.forEach { balance ->
            DebtDirection.entries.filter { balance.of(it).signum() > 0 }.forEach { direction ->
                Text(
                    text = stringResource(
                        R.string.people_label_and_amount,
                        stringResource(direction.labelRes()),
                        formatMoney(balance.of(direction), state.unitOf(balance.currency))
                    ),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

/** Read out as one: "Owes you, $75.00". */
@Composable
private fun LabeledAmount(label: String, amount: String, style: TextStyle, modifier: Modifier = Modifier, note: String? = null) {
    Column(modifier = modifier.semantics(mergeDescendants = true) { }) {
        Text(text = label, style = MaterialTheme.typography.titleSmall)
        FittingText(text = amount, style = style)
        if (note != null) Text(text = note, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ActionButtons(state: PersonUiState, navigation: PersonNavigation) {
    val settleUp = @Composable { modifier: Modifier ->
        QuietButton(stringResource(R.string.settle_up), modifier, enabled = !state.isBusy) { navigation.onSettleUp(state.name) }
    }
    val send = @Composable { modifier: Modifier ->
        QuietButton(stringResource(R.string.statement_send), modifier, icon = Icons.Default.Share) {
            navigation.onSendStatement(state.name)
        }
    }
    val wide = Modifier.fillMaxWidth()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.balances.isNotEmpty()) {
            Button(onClick = { navigation.onPay(state.name) }, enabled = !state.isBusy, modifier = wide.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.debt_payment_add))
            }
        }
        if (state.canSettleUp && !isTextLarge()) {
            // Of one height, also in a language in which one of them takes two lines
            Row(modifier = Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val half = Modifier.weight(1f).fillMaxHeight()
                settleUp(half)
                send(half)
            }
        } else {
            if (state.canSettleUp) settleUp(wide)
            send(wide)
        }
    }
}

@Composable
private fun QuietButton(
    text: String,
    modifier: Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit
) = FilledTonalButton(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp),
    enabled = enabled,
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
) {
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    }
    Text(text = text, textAlign = TextAlign.Center)
}

/** So many payments of a debt are listed. The page of the debt has all of them. */
private const val MOST_PAYMENTS = 3

/** One debt with its payments. A tap opens its page, where it can be changed and where its photos are. */
@Composable
private fun DebtCard(item: PersonDebtWithPayments, state: PersonUiState, onOpen: () -> Unit) {
    val debt = item.debt
    val unit = state.unitOf(debt.currency)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val date = stringResource(
        if (debt.direction == DebtDirection.LENT) R.string.debt_lent_on else R.string.debt_borrowed_on, formatDate(debt.date)
    )
    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .asButton()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LineWithAmount(
                amount = {
                    Text(
                        text = formatMoney(if (item.isSettled) debt.amount else item.remaining, unit),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(if (item.isSettled) R.string.debt_settled else debt.direction.labelRes()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = quiet
                    )
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = debt.description.ifBlank { date },
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (debt.id in state.withPhotos) PhotoMark()
                }
                if (debt.description.isNotBlank()) {
                    Text(text = date, style = MaterialTheme.typography.bodyMedium, color = quiet)
                }
                DueText(PersonDebtRow(item, unit, isOverdue = item.isOverdue(state.now)))
            }
            if (item.payments.isNotEmpty()) Payments(item, state)
        }
    }
}

@Composable
private fun PhotoMark() {
    val label = stringResource(R.string.cd_transaction_with_photo)
    Icon(
        imageVector = Icons.Default.AttachFile,
        contentDescription = null,
        modifier = Modifier
            .size(16.dp)
            .semantics { contentDescription = label },
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** The last payments, the newest first, and what came before them. */
@Composable
private fun Payments(item: PersonDebtWithPayments, state: PersonUiState) {
    val unit = state.unitOf(item.debt.currency)
    val earlier = item.payments.drop(MOST_PAYMENTS)
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!item.isSettled) {
            Text(
                text = stringResource(R.string.debt_paid_of, formatMoney(item.paid, unit), formatMoney(item.debt.amount, unit)),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        item.payments.take(MOST_PAYMENTS).forEach { payment ->
            PaymentLine(stringResource(R.string.statement_paid_back, formatDate(payment.date)), formatMoney(payment.amount, unit))
        }
        if (earlier.isNotEmpty()) {
            PaymentLine(
                label = pluralStringResource(R.plurals.person_earlier_payments, earlier.size, earlier.size),
                amount = formatMoney(earlier.fold(BigDecimal.ZERO) { sum, payment -> sum + payment.amount }, unit)
            )
        }
    }
}

@Composable
private fun PaymentLine(label: String, amount: String) = LineWithAmount(
    amount = { Text(text = amount, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
) {
    Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The [amount] stands at the end of the line, or below the text when that is large. */
@Composable
internal fun LineWithAmount(amount: @Composable () -> Unit, text: @Composable () -> Unit) {
    if (isTextLarge()) {
        Column {
            text()
            amount()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) { text() }
            Column(horizontalAlignment = Alignment.End) { amount() }
        }
    }
}

@Composable
internal fun RenameDialogs(form: RenameForm, hasNewName: Boolean, isBusy: Boolean, actions: PersonActions) {
    if (form.joinsWith != null) {
        ConfirmDialog(
            title = stringResource(R.string.person_join_title),
            message = stringResource(R.string.person_join_message, form.joinsWith),
            confirmLabel = stringResource(R.string.person_join),
            onConfirm = actions.onJoin,
            onDismiss = actions.onDontJoin
        )
    } else {
        FormDialog(
            title = stringResource(R.string.person_rename),
            hasChanges = hasNewName,
            isBusy = isBusy,
            onSave = actions.onSaveName,
            onClose = actions.onStopRenaming
        ) { RenameFields(form, actions) }
    }
}

/** The name, to be corrected. In a dialog on the page of the person. */
@Composable
internal fun RenameFields(form: RenameForm, actions: PersonActions) {
    Text(text = stringResource(R.string.person_rename_message), modifier = Modifier.padding(bottom = 4.dp))
    FormTextField(
        value = form.text,
        onValueChange = actions.onNewNameChanged,
        label = stringResource(R.string.debt_person_label),
        error = form.error,
        onDone = actions.onSaveName
    )
}
