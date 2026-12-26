package com.youssefsolh.personalwallet.presentation.loans

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.loans.LoanOverview
import com.youssefsolh.personalwallet.domain.loans.LoanUseCase
import com.youssefsolh.personalwallet.domain.loans.ObserveLoansUseCase
import com.youssefsolh.personalwallet.domain.loans.PaymentSplit
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.worth.dayOfPicker
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The payment that is due, with the figures of the bank if they are known, or an extra payment. */
@HiltViewModel
class LoanPaymentViewModel @Inject constructor(
    private val loans: LoanUseCase,
    private val observeLoans: ObserveLoansUseCase,
    private val walletRepository: WalletRepository,
    private val reminderNotifier: ReminderNotifier,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoanPaymentUiState())
    val uiState: StateFlow<LoanPaymentUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState, notes = setOf("due")) { state ->
        state.takeUnless { it.loan == null || it.isSaved }?.let {
            mapOf("amount" to it.amount, "interest" to it.interest, "day" to it.day.toString(), "wallet" to it.walletId, "due" to it.dueDay?.toString())
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var started = false

    /** Loads the form. Safe to call again. */
    fun start(loanId: String, isExtra: Boolean) {
        if (started) return
        started = true
        _uiState.update { it.copy(isExtra = isExtra) }
        viewModelScope.launch {
            resultOf {
                val loan = observeLoans().first().find { it.id == loanId } ?: throw DomainException(DomainError.DEBT_NOT_FOUND)
                loan to walletRepository.getAllWallets().first().everyday().filter { it.currency == loan.standing.loan.currency }
            }.fold(
                onSuccess = { (loan, wallets) ->
                    val next = loan.standing.next
                    val today = LocalDays.number(now())
                    val dueDay = loan.standing.nextDueDay.takeUnless { isExtra }
                    fun BigDecimal?.text() = this?.takeIf { it.signum() > 0 && !isExtra }?.let { MoneyFormatter.plain(it, loan.unit.decimals) }.orEmpty()
                    form.filledIn {
                        _uiState.update {
                            it.copy(
                                loan = loan, wallets = wallets, walletId = loan.wallet?.id, amount = next?.total.text(), interest = next?.interest.text(),
                                // One that is paid early leaves the wallet today
                                day = if (isExtra || next == null) today else minOf(next.day, today),
                                dueDay = dueDay, daysLeft = dueDay?.let { day -> (day - today).toInt() } ?: 0
                            )
                        }
                    }
                    form.kept()?.let { kept ->
                        _uiState.update {
                            it.copy(
                                amount = kept["amount"].orEmpty(), interest = kept["interest"].orEmpty(), day = kept["day"]?.toLongOrNull() ?: it.day,
                                walletId = kept["wallet"], dueDay = kept["due"]?.toLongOrNull() ?: it.dueDay
                            )
                        }
                    }
                },
                onFailure = { e ->
                    Log.w(TAG, "Loading a loan failed", e)
                    _uiState.update { it.copy(loadError = e.toUiText(R.string.loans_load_failed)) }
                }
            )
        }
    }

    fun onAmountChanged(text: String) = _uiState.update { it.copy(amount = MoneyParser.shorten(text), amountError = null) }
    fun onInterestChanged(text: String) = _uiState.update { it.copy(interest = MoneyParser.shorten(text), interestError = null) }
    fun onDatePicked(pickerMillis: Long) = _uiState.update { it.copy(day = dayOfPicker(pickerMillis), dateError = null) }
    fun onWalletSelected(wallet: Wallet?) = _uiState.update { it.copy(walletId = wallet?.id) }
    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        val loan = state.loan ?: return
        if (state.isSaving || state.isSaved || state.isAnswered) return
        val decimals = loan.unit.decimals
        val amount = MoneyParser.parsePlain(state.amount, decimals)
        val interest = MoneyParser.parsePlain(state.interest.ifBlank { "0" }, decimals, allowZero = true)
        val split = state.split
        val checked = state.copy(
            amountError = when {
                amount is MoneyParser.Result.Error -> amount.toUiText(decimals)
                split != null && split.principal > loan.standing.owed -> uiText(R.string.error_payment_too_large)
                else -> null
            },
            interestError = when {
                interest is MoneyParser.Result.Error -> interest.toUiText(decimals)
                split != null && split.principal.signum() < 0 -> uiText(R.string.error_loan_interest_above)
                else -> null
            },
            // Something that has not happened is no payment yet
            dateError = if (state.day > LocalDays.number(now())) uiText(R.string.error_loan_day) else null
        )
        if (checked.hasErrors || split == null) {
            _uiState.value = checked
            return
        }
        _uiState.value = checked.copy(isSaving = true)
        viewModelScope.launch {
            val result = if (state.dueDay == null) {
                loans.payExtra(loan.id, split.principal, state.day, state.wallet?.id, now())
            } else {
                loans.payDue(loan.id, state.dueDay, split, state.day, state.wallet?.id, now())
            }
            result.fold(
                onSuccess = { change ->
                    if (change == null) {
                        // Answered in its notification while this was open: then there is nothing left to do
                        savedEntries.announce(uiText(R.string.bill_answered_already))
                    } else {
                        savedEntries.announce(uiText(R.string.debt_payment_saved), Undo { loans.undo(change, now()).isSuccess })
                    }
                    if (!state.isExtra) loan.standing.loan.recurringId?.let { reminderNotifier.removeBill(it) }
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Saving the payment of a loan failed", e)
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.debt_payment_failed)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "LoanPaymentViewModel"
    }
}

data class LoanPaymentUiState(
    val isExtra: Boolean = false,
    /** Null until it is loaded. */
    val loan: LoanOverview? = null,
    val wallets: List<Wallet> = emptyList(),
    val walletId: String? = null,
    /** Amounts are plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    /** How much of it the bank takes for interest, and perhaps for fees. */
    val interest: String = "",
    /** A number as in LocalDays. */
    val day: Long = 0,
    /** The date of the plan that the form was opened for. Null for an extra payment. */
    val dueDay: Long? = null,
    val daysLeft: Int = 0,
    val amountError: UiText? = null,
    val interestError: UiText? = null,
    val dateError: UiText? = null,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val wallet: Wallet? get() = wallets.find { it.id == walletId }

    /** Dealt with in its notification, while Android had closed the app with this form open. */
    val isAnswered: Boolean get() = dueDay != null && loan != null && (loan.standing.isPaidOff || dueDay != loan.standing.nextDueDay)
    val asksForInterest: Boolean get() = !isExtra && loan != null && loan.standing.loan.kind != LoanKind.NO_INTEREST

    /** What the two fields come to. Null while one of them can't be read. */
    val split: PaymentSplit?
        get() {
            val decimals = loan?.unit?.decimals ?: return null
            val total = MoneyParser.parsePlainOrNull(amount, decimals) ?: return null
            val part = if (asksForInterest) MoneyParser.parsePlainOrNull(interest.ifBlank { "0" }, decimals, allowZero = true) ?: return null else BigDecimal.ZERO
            return PaymentSplit(principal = total - part, interest = part)
        }

    /** What is owed afterwards. Null when that can't be. */
    val leftAfter: BigDecimal? get() = split?.let { (loan?.standing?.owed ?: return null) - it.principal }?.takeIf { it.signum() >= 0 }
    val hasErrors: Boolean get() = amountError != null || interestError != null || dateError != null
}
