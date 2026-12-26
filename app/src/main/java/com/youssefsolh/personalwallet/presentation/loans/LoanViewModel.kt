package com.youssefsolh.personalwallet.presentation.loans

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.loans.ExtraEffect
import com.youssefsolh.personalwallet.domain.loans.LoanChange
import com.youssefsolh.personalwallet.domain.loans.LoanOverview
import com.youssefsolh.personalwallet.domain.loans.LoanUseCase
import com.youssefsolh.personalwallet.domain.loans.ObserveLoansUseCase
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One loan: how it stands, how it goes on, and what paying more would change. */
@HiltViewModel
class LoanViewModel @Inject constructor(
    private val loans: LoanUseCase,
    private val observeLoans: ObserveLoansUseCase,
    private val belongings: BelongingRepository,
    private val savedEntries: SavedEntries
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoanUiState())
    val uiState: StateFlow<LoanUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var job: Job? = null

    /** Follows the loan. The screen calls it each time it comes to the front, when another day may have begun. */
    fun watch(loanId: String) {
        job?.cancel()
        _uiState.update { it.copy(today = LocalDays.number(now()), loadError = null) }
        job = viewModelScope.launch {
            combine(observeLoans(), belongings.observeAll()) { loans, things -> loans to things.map { it.belonging.name.trim().lowercase() } }
                .catch { e ->
                    Log.w(TAG, "Loading a loan failed", e)
                    _uiState.update { it.copy(loadError = e.toUiText(R.string.loans_load_failed)) }
                }
                .collect { (all, things) ->
                    val loan = all.find { it.id == loanId }
                    // Deleted, here or by an undo: there is nothing left to show
                    _uiState.update {
                        if (loan == null) {
                            it.copy(isGone = true)
                        } else {
                            // Only at the beginning, and only until it is there
                            val offersThing = loan.standing.item.payments.isEmpty() && loan.standing.loan.name.trim().lowercase() !in things
                            it.copy(loan = loan, offersThing = offersThing, isGone = false).withEffect()
                        }
                    }
                }
        }
    }

    fun onExtraEachChanged(text: String) = _uiState.update { it.copy(extraEach = MoneyParser.shorten(text)).withEffect() }
    fun onExtraOnceChanged(text: String) = _uiState.update { it.copy(extraOnce = MoneyParser.shorten(text)).withEffect() }

    private fun LoanUiState.withEffect(): LoanUiState {
        val loan = loan ?: return this
        fun read(text: String) = MoneyParser.parsePlainOrNull(text, loan.unit.decimals) ?: BigDecimal.ZERO
        val each = read(extraEach)
        val once = read(extraOnce)
        return copy(effect = if (each.signum() == 0 && once.signum() == 0) null else loan.standing.effect(each, once))
    }

    fun startCorrecting() = _uiState.update { state ->
        val loan = state.loan ?: return@update state
        // Nobody has typed it yet, so it is hidden with all others
        val owed = if (areAmountsHidden) "" else MoneyFormatter.plain(loan.standing.owed, loan.unit.decimals)
        state.copy(correction = Correction(owed, atFirst = owed))
    }

    fun onCorrectionChanged(text: String) = _uiState.update { it.copy(correction = it.correction?.copy(text = MoneyParser.shorten(text), error = null)) }
    fun stopCorrecting() = _uiState.update { it.copy(correction = null) }

    fun correct() {
        val state = _uiState.value
        val loan = state.loan ?: return
        val correction = state.correction ?: return
        // What is left may have changed below the dialog, and nobody has said anything against it
        if (correction.atFirst.isNotEmpty() && correction.text == correction.atFirst) return stopCorrecting()
        when (val owed = MoneyParser.parsePlain(correction.text, loan.unit.decimals, allowZero = true)) {
            is MoneyParser.Result.Error -> _uiState.update { it.copy(correction = correction.copy(error = owed.toUiText(loan.unit.decimals))) }
            is MoneyParser.Result.Ok -> act(R.string.loan_corrected, R.string.loan_save_failed) {
                loans.correct(loan.id, owed.value, LocalDays.number(now()), now())
            }
        }
    }

    fun delete(payment: LoanPayment) =
        act(R.string.debt_payment_deleted, R.string.debt_payment_delete_failed) { loans.removePayment(payment.loanId, payment.id, now()) }

    fun delete() {
        val loan = _uiState.value.loan ?: return
        act(R.string.loan_deleted, R.string.loan_delete_failed) { loans.delete(loan.id, now()) }
    }

    private fun act(@StringRes done: Int, @StringRes failed: Int, act: suspend () -> Result<LoanChange>) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            act().fold(
                onSuccess = { change ->
                    savedEntries.announce(uiText(done), Undo { loans.undo(change, now()).isSuccess })
                    _uiState.update { it.copy(isBusy = false, correction = null) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Changing a loan failed", e)
                    _uiState.update { it.copy(isBusy = false, message = e.toUiText(failed)) }
                }
            )
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val TAG = "LoanViewModel"
    }
}

/** What the bank says is left, while it is typed. */
data class Correction(val text: String, val atFirst: String = "", val error: UiText? = null)

data class LoanUiState(
    /** Null until it is loaded. */
    val loan: LoanOverview? = null,
    val today: Long = 0,
    /** Plain text, see [MoneyParser.parsePlain]. */
    val extraEach: String = "",
    val extraOnce: String = "",
    val effect: ExtraEffect? = null,
    /** What was bought with a new loan is not among the things the user owns, as far as the app can tell. */
    val offersThing: Boolean = false,
    val correction: Correction? = null,
    val isBusy: Boolean = false,
    /** The screen should close. */
    val isGone: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
)
