package com.youssefsolh.personalwallet.presentation.loans

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.loans.LoanOverview
import com.youssefsolh.personalwallet.domain.loans.LoanStep
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormDialog
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu
import com.youssefsolh.personalwallet.presentation.worth.formatDay
import java.math.BigDecimal

/** What the page of a loan can ask for. */
class LoanActions(
    val onBack: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onPay: () -> Unit = {},
    val onPayExtra: () -> Unit = {},
    val onAddThing: () -> Unit = {},
    val onExtraEachChanged: (String) -> Unit = {},
    val onExtraOnceChanged: (String) -> Unit = {},
    val onStartCorrecting: () -> Unit = {},
    val onCorrectionChanged: (String) -> Unit = {},
    val onCorrect: () -> Unit = {},
    val onStopCorrecting: () -> Unit = {},
    val onDeletePayment: (LoanPayment) -> Unit = {},
    val onDelete: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun LoanScreen(
    loanId: String, onNavigateBack: () -> Unit, onEdit: () -> Unit, onPay: () -> Unit, onPayExtra: () -> Unit,
    onAddThing: (name: String, currency: String) -> Unit, viewModel: LoanViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.watch(loanId) }
    GoOnWhenSaved(state.isGone, onNavigateBack)
    LoanContent(
        state = state,
        actions = LoanActions(
            onBack = onNavigateBack,
            onEdit = onEdit,
            onPay = onPay,
            onPayExtra = onPayExtra,
            onAddThing = { state.loan?.standing?.loan?.let { onAddThing(it.name, it.currency) } },
            onExtraEachChanged = viewModel::onExtraEachChanged,
            onExtraOnceChanged = viewModel::onExtraOnceChanged,
            onStartCorrecting = viewModel::startCorrecting,
            onCorrectionChanged = viewModel::onCorrectionChanged,
            onCorrect = viewModel::correct,
            onStopCorrecting = viewModel::stopCorrecting,
            onDeletePayment = viewModel::delete,
            onDelete = viewModel::delete,
            onRetry = { viewModel.watch(loanId) },
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** One loan, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanContent(state: LoanUiState, actions: LoanActions, startsWithPlan: Boolean = false) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var isDeleting by rememberSaveable { mutableStateOf(false) }
    var showsPlan by rememberSaveable { mutableStateOf(startsWithPlan) }
    val loan = state.loan
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(loan?.standing?.loan?.name.orEmpty()) },
                navigationIcon = { BackButton(actions.onBack) },
                actions = { if (loan != null) LoanMenu(actions, onDelete = { isDeleting = true }) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val page = Modifier.padding(padding)
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), page, actions.onRetry)

            loan == null -> LoadingState(page)

            else -> PageList(
                modifier = page,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "standing") { StandingCard(loan, state.today) }
                if (!loan.standing.isPaidOff) {
                    item(key = "pay") { PayButtons(actions) }
                    if (state.offersThing) item(key = "thing") { ThingCard(actions.onAddThing) }
                    item(key = "plan") { PlanCard(loan, showsPlan, onShowPlan = { showsPlan = !showsPlan }) }
                    if (showsPlan) plan(loan)
                    if (loan.standing.plan != null) item(key = "more") { MoreCard(state, loan, actions) }
                }
                payments(loan, actions, isBusy = state.isBusy)
                item(key = "details") { Details(loan) }
            }
        }
    }
    if (isDeleting) {
        ConfirmDialog(
            title = stringResource(R.string.loan_delete_title),
            message = stringResource(R.string.loan_delete_message),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                isDeleting = false
                actions.onDelete()
            },
            onDismiss = { isDeleting = false },
            destructive = true
        )
    }
    if (loan != null) state.correction?.let { CorrectionDialog(it, loan, state.isBusy, actions) }
}

@Composable
private fun LoanMenu(actions: LoanActions, onDelete: () -> Unit) {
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
            Item(stringResource(R.string.loan_edit), R.drawable.symbol_edit, actions.onEdit)
            Item(stringResource(R.string.loan_correct), R.drawable.symbol_balance, actions.onStartCorrecting)
            Item(stringResource(R.string.loan_delete), R.drawable.symbol_delete, onDelete)
        }
    }
}

@Composable
private fun PartCard(content: @Composable ColumnScope.() -> Unit) = Card(modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun StandingCard(loan: LoanOverview, today: Long) = PartCard {
    val standing = loan.standing
    if (standing.isPaidOff) {
        Text(text = stringResource(R.string.loan_paid_off), style = MaterialTheme.typography.titleLarge)
    } else {
        Text(text = stringResource(R.string.loan_left_title), style = MaterialTheme.typography.titleMedium)
        Text(text = formatMoney(standing.owed, loan.unit), style = MaterialTheme.typography.headlineMedium)
        LoanBar(loan)
        NextPayment(loan, today)
    }
    if (standing.interestPaid.signum() > 0) {
        Text(text = stringResource(R.string.loan_interest_paid, formatMoney(standing.interestPaid, loan.unit)), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PayButtons(actions: LoanActions) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val size = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Button(onClick = actions.onPay, modifier = size) { Text(stringResource(R.string.loan_pay)) }
    QuietButton(onClick = actions.onPayExtra, modifier = size) { Text(stringResource(R.string.loan_extra)) }
}

/** Without the car a loan for a car looks like nothing but a debt on the page about everything the user owns. */
@Composable
private fun ThingCard(onAdd: () -> Unit) = PartCard {
    Note(stringResource(R.string.loan_thing_message, stringResource(R.string.worth_title)))
    TextButton(onClick = onAdd, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.loan_thing_add)) }
}

/** How it goes on, if nothing changes. */
@Composable
private fun PlanCard(loan: LoanOverview, showsPlan: Boolean, onShowPlan: () -> Unit) = PartCard {
    val plan = loan.standing.plan
    SectionHeading(stringResource(R.string.loan_plan_title))
    if (plan == null) {
        Text(stringResource(R.string.loan_no_plan), style = MaterialTheme.typography.bodyMedium)
        return@PartCard
    }
    val last = plan.lastDay ?: return@PartCard
    Text(stringResource(R.string.loan_plan_end, formatDay(last)), style = MaterialTheme.typography.bodyLarge)
    Text(pluralStringResource(R.plurals.loan_preview_count, plan.steps.size, plan.steps.size), style = MaterialTheme.typography.bodyMedium)
    if (loan.standing.loan.kind != LoanKind.NO_INTEREST) {
        Text(stringResource(R.string.loan_preview_interest, formatMoney(plan.interest, loan.unit)), style = MaterialTheme.typography.bodyMedium)
    }
    Note(stringResource(R.string.loan_plan_uncertain))
    TextButton(onClick = onShowPlan, modifier = Modifier.align(Alignment.End)) {
        Text(stringResource(if (showsPlan) R.string.loan_plan_hide else R.string.loan_plan_show))
    }
}

private fun LazyListScope.plan(loan: LoanOverview) = itemsIndexed(loan.standing.plan?.steps.orEmpty(), key = { index, _ -> "step/$index" }) { index, step ->
    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(bottom = 12.dp))
    StepLines(step, loan)
}

/** A row that a screen reader reads as a whole: the day and the amount, and below them what it is made of and what is left. */
@Composable
private fun StepLines(step: LoanStep, loan: LoanOverview) = Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }) {
    fun money(amount: BigDecimal) = formatMoney(amount, loan.unit)
    DayAndAmount(formatDay(step.day), about(step.total, loan))
    if (step.interest.signum() > 0) Note(stringResource(R.string.loan_step_parts, money(step.principal), money(step.interest)))
    Note(stringResource(R.string.loan_step_left, money(step.left)))
}

/** The amount keeps its line, and the day goes on in a second one when the text is large. */
@Composable
private fun DayAndAmount(day: String, amount: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(text = day, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).alignByBaseline())
    Text(text = amount, style = MaterialTheme.typography.titleSmall, modifier = Modifier.alignByBaseline())
}

/** What paying more would change. Only the numbers: what to do about it is up to the user. */
@Composable
private fun MoreCard(state: LoanUiState, loan: LoanOverview, actions: LoanActions) = PartCard {
    SectionHeading(stringResource(R.string.loan_more_title))
    AmountField(
        value = state.extraEach,
        onValueChange = actions.onExtraEachChanged,
        label = stringResource(R.string.loan_more_each),
        unit = loan.unit
    )
    AmountField(
        value = state.extraOnce,
        onValueChange = actions.onExtraOnceChanged,
        label = stringResource(R.string.loan_more_once),
        unit = loan.unit,
        onDone = {}
    )
    val effect = state.effect
    Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (effect == null) {
            Note(stringResource(R.string.loan_more_hint))
        } else {
            val fewer = effect.paymentsFewer
            Text(
                text = if (fewer > 0) pluralStringResource(R.plurals.loan_more_fewer, fewer, fewer) else stringResource(R.string.loan_more_same),
                style = MaterialTheme.typography.bodyLarge
            )
            effect.with.lastDay?.let { Text(stringResource(R.string.loan_plan_end, formatDay(it)), style = MaterialTheme.typography.bodyMedium) }
            if (loan.standing.loan.kind != LoanKind.NO_INTEREST) {
                // It comes of the debt as much as of what is typed
                Text(stringResource(R.string.loan_more_interest, formatMoney(effect.interestLess, loan.unit)), style = MaterialTheme.typography.bodyMedium)
            }
            Note(stringResource(R.string.loan_more_fee))
        }
    }
}

private fun LazyListScope.payments(loan: LoanOverview, actions: LoanActions, isBusy: Boolean) {
    item(key = "payments") { SectionHeading(stringResource(R.string.debt_payments_title), Modifier.padding(top = 8.dp)) }
    val payments = loan.standing.item.payments.reversed()
    if (payments.isEmpty()) item(key = "none") { Note(stringResource(R.string.debt_payments_empty)) }
    items(payments, key = { it.id }) { PaymentLine(it, loan, isBusy, onDelete = { actions.onDeletePayment(it) }) }
}

@Composable
private fun PaymentLine(payment: LoanPayment, loan: LoanOverview, isBusy: Boolean, onDelete: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        fun money(amount: BigDecimal) = formatMoney(amount, loan.unit)
        val day = formatDay(payment.day)
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
            if (payment.isCorrection && payment.dueDay != null) {
                Text(text = stringResource(R.string.bill_skipped, formatDay(payment.dueDay)), style = MaterialTheme.typography.bodyLarge)
            } else if (payment.isCorrection) {
                Text(text = stringResource(R.string.loan_correction_line), style = MaterialTheme.typography.bodyLarge)
                Note(
                    listOf(
                        day,
                        stringResource(if (payment.principal.signum() < 0) R.string.loan_correction_more else R.string.loan_correction_less, money(payment.principal.abs()))
                    ).joinToString(" · ")
                )
            } else {
                Text(text = money(payment.paidOff + payment.interest), style = MaterialTheme.typography.bodyLarge)
                Note(if (payment.dueDay == null) listOf(day, stringResource(R.string.loan_extra)).joinToString(" · ") else day)
                if (payment.interest.signum() > 0) Note(stringResource(R.string.loan_step_parts, money(payment.paidOff), money(payment.interest)))
            }
        }
        IconButton(onClick = onDelete, enabled = !isBusy) {
            Icon(painterResource(R.drawable.symbol_delete), contentDescription = stringResource(R.string.cd_loan_payment_delete, day))
        }
    }

/** What was agreed on, and the note. */
@Composable
private fun Details(loan: LoanOverview) = Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val terms = loan.standing.loan
    SectionHeading(stringResource(R.string.loan_details_title))
    if (terms.lender.isNotEmpty()) Note(stringResource(R.string.loan_from, terms.lender))
    Note(stringResource(terms.kind.labelRes))
    if (terms.kind != LoanKind.NO_INTEREST) {
        Note(stringResource(if (terms.isRateEstimated) R.string.loan_preview_rate else R.string.loan_rate_line, formatRateOf(terms.ratePerYear, terms.isRateEstimated)))
    }
    terms.borrowed?.let { Note(stringResource(R.string.loan_borrowed_line, formatMoney(it, loan.unit))) }
    Note(
        when {
            loan.wallet != null -> stringResource(R.string.loan_paid_from, loan.wallet.displayName())
            terms.walletId != null -> stringResource(R.string.loan_paid_from, stringResource(R.string.wallet_deleted_name))
            else -> stringResource(R.string.loan_no_wallet_message)
        }
    )
    if (terms.note.isNotEmpty()) Note(terms.note)
}

@Composable
private fun CorrectionDialog(correction: Correction, loan: LoanOverview, isBusy: Boolean, actions: LoanActions) = FormDialog(
    title = stringResource(R.string.loan_correct),
    hasChanges = correction.text != correction.atFirst,
    isBusy = isBusy,
    onSave = actions.onCorrect,
    onClose = actions.onStopCorrecting
) {
    Text(stringResource(R.string.loan_correct_message))
    AmountField(
        value = correction.text,
        onValueChange = actions.onCorrectionChanged,
        label = stringResource(R.string.loan_owed_label),
        unit = loan.unit,
        error = correction.error,
        onDone = actions.onCorrect
    )
}
