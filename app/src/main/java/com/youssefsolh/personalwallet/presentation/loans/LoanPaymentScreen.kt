package com.youssefsolh.personalwallet.presentation.loans

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.worth.formatDay
import com.youssefsolh.personalwallet.presentation.worth.momentOf

/** What the form of a payment can ask for. */
class LoanPaymentActions(
    val onAmountChanged: (String) -> Unit = {},
    val onInterestChanged: (String) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onWalletSelected: (Wallet?) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Records the payment that is due next, or one on top of the plan when it [isExtra]. */
@Composable
fun LoanPaymentScreen(loanId: String, isExtra: Boolean, onNavigateBack: () -> Unit, viewModel: LoanPaymentViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(loanId, isExtra) { viewModel.start(loanId, isExtra) }
    GoOnWhenSaved(state.isSaved, onNavigateBack)
    val actions = remember(viewModel) {
        LoanPaymentActions(
            onAmountChanged = viewModel::onAmountChanged,
            onInterestChanged = viewModel::onInterestChanged,
            onDatePicked = viewModel::onDatePicked,
            onWalletSelected = viewModel::onWalletSelected,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    LoanPaymentContent(state.copy(isExtra = isExtra), actions, askBeforeLeaving(hasChanges && !state.isAnswered, onNavigateBack))
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun LoanPaymentContent(state: LoanPaymentUiState, actions: LoanPaymentActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var isChoosingDate by rememberSaveable { mutableStateOf(false) }
    val loan = state.loan
    FormPage(
        title = stringResource(if (state.isExtra) R.string.loan_extra else R.string.loan_pay),
        onNavigateBack = onNavigateBack,
        button = FormButton(text = stringResource(R.string.action_save), onClick = actions.onSave, isBusy = state.isSaving || state.isSaved),
        messages = snackbarHostState,
        isLoading = loan == null,
        loadError = state.loadError,
        insteadOfForm = if (state.isAnswered) {
            { modifier ->
                EmptyState(
                    icon = R.drawable.symbol_task_alt,
                    title = stringResource(R.string.bill_answered_title),
                    message = stringResource(R.string.bill_answered_already),
                    modifier = modifier
                )
            }
        } else {
            null
        }
    ) {
        if (loan == null) return@FormPage
        SectionHeading(loan.standing.loan.name)
        state.dueDay?.let { Text(text = dueText(momentOf(it), state.daysLeft).asString(), style = MaterialTheme.typography.bodyMedium) }
        Text(
            text = stringResource(R.string.loan_left, formatMoney(loan.standing.owed, loan.unit)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        AmountField(
            value = state.amount,
            onValueChange = actions.onAmountChanged,
            label = stringResource(if (state.isExtra) R.string.transaction_amount_label else R.string.loan_total_label),
            unit = loan.unit,
            error = state.amountError,
            hint = if (state.isExtra) stringResource(R.string.loan_extra_hint) else null
        )
        if (state.asksForInterest) {
            AmountField(
                value = state.interest,
                onValueChange = actions.onInterestChanged,
                label = stringResource(R.string.loan_interest_label),
                unit = loan.unit,
                error = state.interestError,
                hint = stringResource(R.string.loan_interest_hint)
            )
        }
        val split = state.split
        val left = state.leftAfter
        if (split != null && left != null && split.principal.signum() >= 0) {
            Text(
                // What is left tells of the debt, and not only of what is being typed
                text = stringResource(R.string.loan_pays_back, formatOpenly(split.principal, loan.unit), formatMoney(left, loan.unit)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        PickerField(
            label = stringResource(R.string.transaction_date_label),
            value = formatDay(state.day),
            placeholder = "",
            onClick = { isChoosingDate = true },
            error = state.dateError,
            trailingIcon = R.drawable.symbol_calendar_today
        )
        WalletDropdown(
            label = stringResource(R.string.loan_wallet_label),
            selected = state.wallet,
            wallets = state.wallets,
            onSelected = actions.onWalletSelected,
            noneLabel = stringResource(R.string.loan_no_wallet),
            onNoneSelected = { actions.onWalletSelected(null) }
        )
    }
    if (isChoosingDate) {
        DayPickerDialog(initial = momentOf(state.day), onPicked = actions.onDatePicked, onDismiss = { isChoosingDate = false })
    }
}
