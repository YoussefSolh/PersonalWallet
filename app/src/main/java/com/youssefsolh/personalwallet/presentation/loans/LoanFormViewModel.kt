package com.youssefsolh.personalwallet.presentation.loans

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.loans.LoanAnswer
import com.youssefsolh.personalwallet.domain.loans.LoanDetails
import com.youssefsolh.personalwallet.domain.loans.LoanPlan
import com.youssefsolh.personalwallet.domain.loans.LoanPlanner
import com.youssefsolh.personalwallet.domain.loans.LoanProblem
import com.youssefsolh.personalwallet.domain.loans.LoanStanding
import com.youssefsolh.personalwallet.domain.loans.LoanTerms
import com.youssefsolh.personalwallet.domain.loans.LoanUseCase
import com.youssefsolh.personalwallet.domain.loans.numberDone
import com.youssefsolh.personalwallet.domain.loans.ObserveLoansUseCase
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.lengthError
import com.youssefsolh.personalwallet.presentation.worth.CurrencyChoice
import com.youssefsolh.personalwallet.presentation.worth.CurrencyChooser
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

/** The form for a loan that is running or new, or for changing one. */
@HiltViewModel
class LoanFormViewModel @Inject constructor(
    private val loans: LoanUseCase,
    private val observeLoans: ObserveLoansUseCase,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val currencyChooser: CurrencyChooser,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoanFormUiState())
    val uiState: StateFlow<LoanFormUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState, notes = setOf(PAYMENTS_DONE)) { state ->
        state.takeUnless { it.isLoading || it.savedId != null }?.let {
            mapOf(
                "name" to it.name, "lender" to it.lender, "note" to it.note, "kind" to it.kind.name, "owed" to it.owed, "borrowed" to it.borrowed,
                "rate_year" to it.rate, "payment" to it.payment, "count" to it.count, "due" to it.nextDue?.toString(), "wallet" to it.walletId,
                "received" to it.isReceived.toString(), PAYMENTS_DONE to stored?.item?.numberDone?.toString()
            ) + it.currency.kept()
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var started = false

    /** The loan being changed, as it was loaded. */
    private var stored: LoanStanding? = null

    /** What the three fields of the terms held then: untouched, the loan keeps exactly what it has. */
    private var storedTerms: List<String> = emptyList()

    /** Loads the form for a new loan, or for [loanId] when editing. Safe to call again. */
    fun start(loanId: String?) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = loanId != null, isLoading = true) }
        viewModelScope.launch {
            resultOf {
                val currencies = currencyRepository.getAllCurrencies().first()
                val wallets = walletRepository.getAllWallets().first().everyday()
                val standing = loanId?.let { id ->
                    observeLoans().first().find { it.id == id }?.standing ?: throw DomainException(DomainError.DEBT_NOT_FOUND)
                }
                val twin = if (loanId == null) paymentOutsideLoans() else null
                stored = standing
                val state = LoanFormUiState(isEditMode = loanId != null, wallets = wallets, currency = CurrencyChoice().with(currencies), existingPayment = twin)
                if (standing == null) state else state.filledFrom(standing).also { storedTerms = it.termTexts }
            }.fold(
                onSuccess = { filled ->
                    form.filledIn { change { filled } }
                    form.kept()?.let { kept -> change { it.restored(kept) } }
                },
                onFailure = { e ->
                    Log.w(TAG, "Loading the form of a loan failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.loans_load_failed)) }
                }
            )
        }
    }

    /** What looks like the payment of a loan, entered before the app knew loans. Both together would count it twice. */
    private suspend fun paymentOutsideLoans(): String? = recurringRepository.getAll().first()
        .firstOrNull { !it.isPaused && !it.hasEnded && it.type == TransactionType.EXPENSE && it.categoryId == DefaultCategories.LOANS && it.description.isNotBlank() }
        ?.description

    private fun LoanFormUiState.filledFrom(standing: LoanStanding): LoanFormUiState {
        val loan = standing.loan
        fun BigDecimal.text() = MoneyFormatter.plain(this, standing.decimals)
        return copy(
            name = loan.name, lender = loan.lender, note = loan.note, kind = loan.kind,
            owed = standing.owed.text(),
            borrowed = loan.borrowed?.text().orEmpty(),
            rate = if (loan.isRateEstimated || loan.kind == LoanKind.NO_INTEREST) "" else loan.ratePerYear.stripTrailingZeros().toPlainString(),
            payment = if (loan.kind == LoanKind.EQUAL_PRINCIPAL) "" else loan.payment.text(),
            count = (standing.terms.paymentsLeft ?: standing.plan?.steps?.size?.takeIf { loan.kind == LoanKind.EQUAL_PRINCIPAL })?.toString().orEmpty(),
            nextDue = LoanPlanner.dueDay(loan.firstDueDay, standing.nextIndex),
            walletId = loan.walletId,
            currency = currency.added(loan.currency)
        )
    }

    private fun LoanFormUiState.restored(kept: Map<String, String?>) = copy(
        name = kept["name"].orEmpty(), lender = kept["lender"].orEmpty(), note = kept["note"].orEmpty(),
        kind = kept["kind"]?.let { LoanKind.valueOf(it) } ?: kind,
        owed = kept["owed"].orEmpty(), borrowed = kept["borrowed"].orEmpty(), rate = kept["rate_year"].orEmpty(), payment = kept["payment"].orEmpty(),
        count = kept["count"].orEmpty(), nextDue = kept["due"]?.toLongOrNull(), walletId = kept["wallet"], isReceived = kept["received"].toBoolean(),
        currency = currency.restored(kept)
    )

    /** How many payments are left. The user counted them when the form was opened, and some may have been answered since. */
    private fun Map<String, String?>.countNow(): String {
        val typed = get("count").orEmpty()
        val count = typed.toIntOrNull()?.takeIf { form.hadChanged("count") } ?: return typed
        val doneThen = get(PAYMENTS_DONE)?.toIntOrNull() ?: return typed
        val doneNow = stored?.item?.numberDone ?: return typed
        return if (doneNow == doneThen) typed else (count + doneThen - doneNow).coerceAtLeast(1).toString()
    }

    /** Every change of the form also changes what it says about the plan. */
    private fun change(change: (LoanFormUiState) -> LoanFormUiState) = _uiState.update { state -> change(state).let { it.copy(preview = previewOf(it)) } }

    private fun previewOf(state: LoanFormUiState): LoanPreview? = when (val answer = termsOf(state)) {
        null -> null
        is LoanAnswer.Problem -> answer.problem.takeIf { it != LoanProblem.TOO_LITTLE_KNOWN }?.let { LoanPreview(problem = it) }
        is LoanAnswer.Terms -> {
            val owed = checkNotNull(state.readOwed())
            LoanPlanner.plan(owed, answer.terms, state.nextDue ?: LocalDays.number(now()), 0, state.currency.decimals)?.let { LoanPreview(answer.terms, it) }
        }
    }

    private fun LoanFormUiState.readOwed(): BigDecimal? =
        // What a loan owes by now has as many decimals as it has
        stored?.takeIf { isEditMode }?.owed ?: MoneyParser.parsePlainOrNull(owed, currency.decimals)

    /** Null as long as the amount is missing. */
    private fun termsOf(state: LoanFormUiState): LoanAnswer? {
        val owed = state.readOwed() ?: return null
        stored?.let { if (it.loan.kind == state.kind && state.termTexts == storedTerms && it.plan != null) return LoanAnswer.Terms(it.terms) }
        return LoanPlanner.terms(
            owed = owed,
            kind = state.kind,
            ratePerYear = state.rateOrNull(),
            payment = MoneyParser.parsePlainOrNull(state.payment, state.currency.decimals).takeIf { state.kind != LoanKind.EQUAL_PRINCIPAL },
            payments = state.count.toIntOrNull(),
            decimals = state.currency.decimals
        )
    }

    private fun LoanFormUiState.rateOrNull(): BigDecimal? = when {
        rate.isBlank() -> null
        // Zero is a rate as well, though not one between currencies
        else -> (MoneyParser.parseRate(rate) as? MoneyParser.Result.Ok)?.value ?: MoneyParser.parsePlainOrNull(rate, decimals = 4, allowZero = true)?.takeIf { it.signum() == 0 }
    }

    fun onNameChanged(text: String) = change { it.copy(name = text.cutTo(Limits.NAME_LENGTH), nameError = lengthError(text, Limits.NAME_LENGTH)) }
    fun onLenderChanged(text: String) = change { it.copy(lender = text.cutTo(Limits.NAME_LENGTH)) }
    fun onNoteChanged(text: String) = change { it.copy(note = text.cutTo(Limits.DESCRIPTION_LENGTH)) }
    fun onKindChanged(kind: LoanKind) = change { it.copy(kind = kind, termsError = null, rateError = null, countError = null) }
    fun onOwedChanged(text: String) = change { it.copy(owed = MoneyParser.shorten(text), owedError = null) }
    fun onBorrowedChanged(text: String) = change { it.copy(borrowed = MoneyParser.shorten(text), borrowedError = null) }
    fun onRateChanged(text: String) = change { it.copy(rate = MoneyParser.shorten(text), rateError = null, termsError = null) }
    fun onPaymentChanged(text: String) = change { it.copy(payment = MoneyParser.shorten(text), termsError = null) }
    fun onCountChanged(text: String) = change { it.copy(count = text.filter(Char::isDigit).take(4), countError = null, termsError = null) }
    fun onDuePicked(pickerMillis: Long) = change { it.copy(nextDue = dayOfPicker(pickerMillis), dueError = null) }
    fun onWalletSelected(wallet: Wallet?) = change { it.copy(walletId = wallet?.id) }
    fun onReceivedChanged(isReceived: Boolean) = change { it.copy(isReceived = isReceived) }

    fun onCurrencyChosen(chosen: CatalogCurrency) = changeCurrency { it.chosen(chosen) }
    fun onCurrencyAdded(code: String) {
        viewModelScope.launch {
            val currencies = currencyRepository.getAllCurrencies().first()
            changeCurrency { it.copy(currencies = currencies).added(code) }
        }
    }
    fun onExchangeRateChanged(text: String) = changeCurrency { it.rateTyped(text) }
    fun fetchExchangeRate() {
        viewModelScope.launch { currencyChooser.fetchRate(_uiState.value.currency) { changeCurrency(it) } }
    }

    private fun changeCurrency(change: (CurrencyChoice) -> CurrencyChoice) = change { state ->
        val currency = change(state.currency)
        // A wallet in another currency can't pay
        state.copy(currency = currency, walletId = state.walletId?.takeIf { id -> state.wallets.any { it.id == id && it.currency == currency.code } })
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        if (state.isLoading || state.isSaving || state.savedId != null) return
        val decimals = state.currency.decimals
        val owed = state.readOwed()
        val borrowed = if (state.borrowed.isBlank()) null else MoneyParser.parsePlain(state.borrowed, decimals)
        val answer = termsOf(state)
        val checked = state.copy(
            nameError = if (state.name.isBlank()) uiText(R.string.error_loan_name) else null,
            owedError = if (owed == null) (MoneyParser.parsePlain(state.owed, decimals) as? MoneyParser.Result.Error)?.toUiText(decimals) else null,
            borrowedError = (borrowed as? MoneyParser.Result.Error)?.toUiText(decimals),
            rateError = when {
                state.kind == LoanKind.NO_INTEREST -> null
                state.rate.isNotBlank() && state.rateOrNull().let { it == null || it > LoanPlanner.HIGHEST_RATE } -> uiText(R.string.error_loan_rate)
                state.rate.isBlank() && state.kind == LoanKind.EQUAL_PRINCIPAL -> uiText(R.string.error_loan_rate)
                else -> null
            },
            countError = when {
                state.count.isNotBlank() && state.count.toIntOrNull() !in 1..LoanPlanner.MOST_PAYMENTS -> uiText(R.string.error_loan_count)
                state.count.isBlank() && state.kind == LoanKind.EQUAL_PRINCIPAL -> uiText(R.string.error_loan_count)
                else -> null
            },
            termsError = (answer as? LoanAnswer.Problem)?.problem?.text(state.kind),
            dueError = if (state.nextDue == null) uiText(R.string.error_loan_due) else null,
            currency = state.currency.checked()
        )
            // One sentence about each mistake is enough
            .let { if (it.rateError != null || it.countError != null) it.copy(termsError = null) else it }
        val terms = (answer as? LoanAnswer.Terms)?.terms
        if (checked.hasErrors || owed == null || terms == null || state.nextDue == null) {
            _uiState.value = checked
            return
        }
        _uiState.value = checked.copy(isSaving = true)
        viewModelScope.launch {
            resultOf {
                val currency = currencyChooser.addNew(checked.currency, now())
                _uiState.update { it.copy(currency = currency) }
                val details = LoanDetails(
                    name = state.name.trim(), lender = state.lender.trim(), note = state.note.trim(), currency = checkNotNull(currency.code), owed = owed,
                    borrowed = (borrowed as? MoneyParser.Result.Ok)?.value, terms = terms, nextDueDay = state.nextDue,
                    // One that was deleted is not on the form any more
                    walletId = state.wallet?.id
                )
                val opened = stored
                if (opened == null) {
                    loans.create(details, now(), state.isReceived && details.walletId != null).getOrThrow()
                } else {
                    loans.edit(opened.loan.id, details, now(), opened).getOrThrow()
                }
            }.fold(
                onSuccess = { change ->
                    savedEntries.announce(uiText(R.string.loan_saved, state.name.trim()), Undo { loans.undo(change, now()).isSuccess })
                    _uiState.update { it.copy(isSaving = false, savedId = change.loanId) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Saving a loan failed", e)
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.loan_save_failed)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "LoanFormViewModel"
        const val PAYMENTS_DONE = "payments_done"
    }
}

internal fun LoanProblem.text(kind: LoanKind): UiText = uiText(
    when (this) {
        LoanProblem.TOO_LITTLE_KNOWN -> if (kind == LoanKind.EQUAL_PAYMENTS) R.string.error_loan_two_of_three else R.string.error_loan_payment_or_count
        LoanProblem.PAYMENT_BELOW_INTEREST -> R.string.error_loan_below_interest
        LoanProblem.PAYMENTS_BELOW_DEBT -> R.string.error_loan_below_debt
        LoanProblem.TOO_LONG -> R.string.error_loan_too_long
    }
)

/** What the form says about the plan while it is being filled in. */
data class LoanPreview(val terms: LoanTerms? = null, val plan: LoanPlan? = null, val problem: LoanProblem? = null)

data class LoanFormUiState(
    val isEditMode: Boolean = false,
    val name: String = "",
    val lender: String = "",
    val note: String = "",
    val kind: LoanKind = LoanKind.EQUAL_PAYMENTS,
    /** Amounts are plain text, see [MoneyParser.parsePlain]. */
    val owed: String = "",
    val borrowed: String = "",
    /** Percent a year. */
    val rate: String = "",
    val payment: String = "",
    /** How many payments are left. */
    val count: String = "",
    /** A number as in LocalDays. */
    val nextDue: Long? = null,
    val walletId: String? = null,
    /** The money of a new loan comes into the wallet now. */
    val isReceived: Boolean = false,
    val currency: CurrencyChoice = CurrencyChoice(),
    val wallets: List<Wallet> = emptyList(),
    /** What a recurring transaction is called that may be the payment of this very loan. */
    val existingPayment: String? = null,
    val preview: LoanPreview? = null,
    val nameError: UiText? = null,
    val owedError: UiText? = null,
    val borrowedError: UiText? = null,
    val rateError: UiText? = null,
    val countError: UiText? = null,
    val termsError: UiText? = null,
    val dueError: UiText? = null,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    /** The screen should close. */
    val savedId: String? = null,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val unit: MoneyUnit? get() = currency.currency?.unit

    /** Those that can pay it. */
    val payingWallets: List<Wallet> get() = wallets.filter { it.currency == currency.code }
    val wallet: Wallet? get() = payingWallets.find { it.id == walletId }
    internal val termTexts: List<String> get() = listOf(rate, payment, count)
    val hasErrors: Boolean
        get() = listOf(nameError, owedError, borrowedError, rateError, countError, termsError, dueError).any { it != null } || currency.hasErrors
}
