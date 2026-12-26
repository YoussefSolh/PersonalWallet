package com.youssefsolh.personalwallet.presentation.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.worth.formatDay
import com.youssefsolh.personalwallet.presentation.worth.momentOf
import java.math.BigDecimal

/** What the form of a loan can ask for. */
class LoanFormActions(
    val onNameChanged: (String) -> Unit = {},
    val onLenderChanged: (String) -> Unit = {},
    val onNoteChanged: (String) -> Unit = {},
    val onKindChanged: (LoanKind) -> Unit = {},
    val onOwedChanged: (String) -> Unit = {},
    val onBorrowedChanged: (String) -> Unit = {},
    val onRateChanged: (String) -> Unit = {},
    val onPaymentChanged: (String) -> Unit = {},
    val onCountChanged: (String) -> Unit = {},
    val onDuePicked: (pickerMillis: Long) -> Unit = {},
    val onWalletSelected: (Wallet?) -> Unit = {},
    val onReceivedChanged: (Boolean) -> Unit = {},
    val onCurrencyChosen: (CatalogCurrency) -> Unit = {},
    val onExchangeRateChanged: (String) -> Unit = {},
    val onFetchExchangeRate: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Adds a loan, or edits [loanId] when one is given. */
@Composable
fun LoanFormScreen(
    onNavigateBack: () -> Unit,
    onSaved: (loanId: String) -> Unit,
    loanId: String? = null,
    onAddOwnCurrency: () -> Unit = {},
    /** A currency that was added on the way, to be chosen now. */
    newCurrencyCode: String? = null,
    onNewCurrencyUsed: () -> Unit = {},
    viewModel: LoanFormViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    val currentOnNewCurrencyUsed by rememberUpdatedState(onNewCurrencyUsed)
    LaunchedEffect(loanId) { viewModel.start(loanId) }
    LaunchedEffect(newCurrencyCode, state.isLoading) {
        if (newCurrencyCode != null && !state.isLoading) {
            viewModel.onCurrencyAdded(newCurrencyCode)
            currentOnNewCurrencyUsed()
        }
    }
    GoOnWhenSaved(state.savedId != null) { state.savedId?.let(onSaved) }

    val actions = remember(viewModel) {
        LoanFormActions(
            onNameChanged = viewModel::onNameChanged,
            onLenderChanged = viewModel::onLenderChanged,
            onNoteChanged = viewModel::onNoteChanged,
            onKindChanged = viewModel::onKindChanged,
            onOwedChanged = viewModel::onOwedChanged,
            onBorrowedChanged = viewModel::onBorrowedChanged,
            onRateChanged = viewModel::onRateChanged,
            onPaymentChanged = viewModel::onPaymentChanged,
            onCountChanged = viewModel::onCountChanged,
            onDuePicked = viewModel::onDuePicked,
            onWalletSelected = viewModel::onWalletSelected,
            onReceivedChanged = viewModel::onReceivedChanged,
            onCurrencyChosen = viewModel::onCurrencyChosen,
            onExchangeRateChanged = viewModel::onExchangeRateChanged,
            onFetchExchangeRate = viewModel::fetchExchangeRate,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    val leave = askBeforeLeaving(hasChanges, onNavigateBack)
    WithCurrencyPicker(
        inApp = state.currency.currencies,
        selectedCode = state.currency.code,
        onSelected = actions.onCurrencyChosen,
        onAddOwn = onAddOwnCurrency
    ) { openPicker ->
        LoanFormContent(
            state = if (loanId != null) state.copy(isEditMode = true) else state,
            actions = actions, onChooseCurrency = openPicker, onNavigateBack = leave
        )
    }
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun LoanFormContent(state: LoanFormUiState, actions: LoanFormActions, onChooseCurrency: () -> Unit, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    FormPage(
        title = stringResource(if (state.isEditMode) R.string.loan_edit else R.string.loan_add),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.loan_add),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.savedId != null
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError
    ) {
        state.existingPayment?.let { Note(stringResource(R.string.loan_payment_exists, it)) }
        FormTextField(
            value = state.name,
            onValueChange = actions.onNameChanged,
            label = stringResource(R.string.loan_name_label),
            placeholder = stringResource(R.string.loan_name_hint),
            error = state.nameError
        )
        KindChips(state.kind, actions.onKindChanged)
        if (!state.isEditMode) {
            AmountField(
                value = state.owed,
                onValueChange = actions.onOwedChanged,
                label = stringResource(R.string.loan_owed_label),
                unit = state.unit,
                error = state.owedError,
                hint = stringResource(R.string.loan_owed_hint)
            )
            CurrencySection(
                selected = state.currency.currency,
                onChoose = onChooseCurrency,
                new = state.currency.new,
                defaultCode = state.currency.defaultCode,
                onRateChanged = actions.onExchangeRateChanged,
                onFetchRate = actions.onFetchExchangeRate,
                error = state.currency.error,
                currencies = state.currency.currencies
            )
        }
        TermFields(state, actions)
        DueField(state, actions.onDuePicked)
        PayingWallet(state, actions)
        SectionHeading(stringResource(R.string.loan_more), Modifier.padding(top = 8.dp))
        FormTextField(value = state.lender, onValueChange = actions.onLenderChanged, label = stringResource(R.string.loan_lender_label))
        AmountField(
            value = state.borrowed,
            onValueChange = actions.onBorrowedChanged,
            label = stringResource(R.string.loan_borrowed_label),
            unit = state.unit,
            error = state.borrowedError
        )
        FormTextField(value = state.note, onValueChange = actions.onNoteChanged, label = stringResource(R.string.worth_note_label), onDone = onSave)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KindChips(selected: LoanKind, onSelected: (LoanKind) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    SectionHeading(stringResource(R.string.loan_kind_label))
    FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LoanKind.entries.forEach { kind -> ChoiceChip(selected = kind == selected, onClick = { onSelected(kind) }, label = stringResource(kind.labelRes)) }
    }
    Note(stringResource(selected.explanationRes))
}

internal val LoanKind.labelRes: Int
    get() = when (this) {
        LoanKind.EQUAL_PAYMENTS -> R.string.loan_kind_equal_payments
        LoanKind.EQUAL_PRINCIPAL -> R.string.loan_kind_equal_principal
        LoanKind.NO_INTEREST -> R.string.loan_kind_no_interest
    }

private val LoanKind.explanationRes: Int
    get() = when (this) {
        LoanKind.EQUAL_PAYMENTS -> R.string.loan_kind_equal_payments_message
        LoanKind.EQUAL_PRINCIPAL -> R.string.loan_kind_equal_principal_message
        LoanKind.NO_INTEREST -> R.string.loan_kind_no_interest_message
    }

/** What the user knows of payment, number and rate. The app works out what is missing, and says so while it is typed. */
@Composable
private fun TermFields(state: LoanFormUiState, actions: LoanFormActions) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (state.kind != LoanKind.EQUAL_PRINCIPAL) {
        Note(stringResource(if (state.kind == LoanKind.EQUAL_PAYMENTS) R.string.loan_two_of_three else R.string.loan_one_of_two))
        AmountField(
            value = state.payment,
            onValueChange = actions.onPaymentChanged,
            label = stringResource(R.string.loan_payment_label),
            unit = state.unit,
            error = state.termsError
        )
    }
    NumberField(
        value = state.count,
        onValueChange = actions.onCountChanged,
        label = stringResource(R.string.loan_count_label),
        decimals = 0,
        error = state.countError ?: state.termsError.takeIf { state.kind == LoanKind.EQUAL_PRINCIPAL }
    )
    if (state.kind != LoanKind.NO_INTEREST) {
        NumberField(
            value = state.rate,
            onValueChange = actions.onRateChanged,
            label = stringResource(R.string.loan_rate_label),
            symbol = "%",
            error = state.rateError
        )
    }
    PreviewText(state)
}

@Composable
private fun PreviewText(state: LoanFormUiState) {
    val preview = state.preview ?: return
    val unit = state.unit ?: return
    val plan = preview.plan
    val terms = preview.terms
    // Of a new loan everything here comes of what is typed. Of a running one it comes of the debt, which is not on the form
    fun money(amount: BigDecimal) = if (state.isEditMode) formatMoney(amount, unit) else formatOpenly(amount, unit)
    val lines = if (plan == null || terms == null) {
        listOfNotNull(preview.problem?.takeIf { state.termsError == null }?.text(state.kind)?.asString())
    } else {
        val payment = plan.steps.firstOrNull()?.total ?: return
        listOfNotNull(
            stringResource(R.string.loan_preview_payment, money(payment)),
            pluralStringResource(R.plurals.loan_preview_count, plan.steps.size, plan.steps.size),
            stringResource(R.string.loan_preview_rate, formatRateOf(terms.ratePerYear, isEstimated = true)).takeIf { terms.isRateEstimated },
            stringResource(R.string.loan_preview_interest, money(plan.interest)).takeIf { state.kind != LoanKind.NO_INTEREST },
            // A large rest at the end is agreed on for some cars, and otherwise a sign that something was mistyped
            plan.steps.last().total.takeIf { it > payment * LARGE }?.let { stringResource(R.string.loan_preview_last, money(it)) }
        )
    }
    Column(modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        lines.forEach { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
    }
}

private val LARGE = BigDecimal("1.5")

@Composable
private fun DueField(state: LoanFormUiState, onPicked: (pickerMillis: Long) -> Unit) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label = stringResource(R.string.loan_due_label),
        value = state.nextDue?.let { formatDay(it) },
        placeholder = stringResource(R.string.loan_due_choose),
        onClick = { isChoosing = true },
        error = state.dueError,
        trailingIcon = R.drawable.symbol_calendar_today
    )
    if (isChoosing) {
        DayPickerDialog(initial = state.nextDue?.let { momentOf(it) } ?: System.currentTimeMillis(), onPicked = onPicked, onDismiss = { isChoosing = false })
    }
}

@Composable
private fun PayingWallet(state: LoanFormUiState, actions: LoanFormActions) {
    WalletDropdown(
        label = stringResource(R.string.loan_wallet_label),
        selected = state.wallet,
        wallets = state.payingWallets,
        onSelected = actions.onWalletSelected,
        noneLabel = stringResource(R.string.loan_no_wallet),
        onNoneSelected = { actions.onWalletSelected(null) }
    )
    Note(stringResource(if (state.wallet == null) R.string.loan_no_wallet_message else R.string.loan_wallet_message))
    if (state.wallet != null && !state.isEditMode) {
        SwitchRow(
            title = stringResource(R.string.loan_received_title),
            subtitle = stringResource(R.string.loan_received_message),
            checked = state.isReceived,
            onCheckedChange = actions.onReceivedChanged
        )
    }
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
