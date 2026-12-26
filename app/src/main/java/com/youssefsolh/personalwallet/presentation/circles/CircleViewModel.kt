package com.youssefsolh.personalwallet.presentation.circles

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.HowPaid
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.circles.SwapTarget
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.unitOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One savings circle: how it stands, who has paid, whose turn it is. */
@HiltViewModel
class CircleViewModel @Inject constructor(
    private val circles: CircleRepository,
    private val currencyRepository: CurrencyRepository,
    private val useCase: SavingsCircleUseCase,
    private val savedEntries: SavedEntries,
    private val notifications: CircleNotifications
) : ViewModel() {

    private val _uiState = MutableStateFlow(CircleUiState())
    val uiState: StateFlow<CircleUiState> = _uiState.asStateFlow()

    private var watchJob: Job? = null

    /** Reads the circle again. The screen calls it each time it comes to the front, because all of it depends on the day. */
    fun refresh(circleId: String) {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            flow {
                emitAll(combine(circles.observeAll(), currencyRepository.getAllCurrencies()) { all, currencies ->
                    all.firstOrNull { it.circle.id == circleId }
                        ?.let { CircleRow(it.book(), currencies.associateBy { currency -> currency.code }.unitOf(it.circle.currency)) }
                })
            }.catch { e ->
                Log.w(TAG, "Loading a circle failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.circle_load_failed)) }
            }.collect(::show)
        }
    }

    private fun show(row: CircleRow?) = _uiState.update { state ->
        if (row == null) {
            // Gone because this screen deleted it is not an error
            val isExpected = state.isDeleted || state.isBusy
            return@update state.copy(isLoading = false, loadError = if (isExpected) null else uiText(R.string.error_circle_not_found))
        }
        val today = LocalDays.number(System.currentTimeMillis())
        state.copy(
            book = row.book,
            unit = row.unit,
            today = today,
            shownRound = state.shownRound ?: row.book.roundOn(today).coerceAtLeast(1),
            isLoading = false,
            loadError = null
        )
    }

    fun onRoundShown(round: Int) = _uiState.update { state ->
        state.copy(shownRound = round.takeIf { it in 1..(state.book?.circle?.rounds ?: 1) } ?: state.shownRound)
    }

    // The list of an organiser. The user's own money has a form, which asks for the wallet

    fun markPaid(members: Set<String>) {
        val round = _uiState.value.shownRound ?: return
        act(R.string.circle_payment_failed) { id ->
            val paid = useCase.payIn(id, round, members, HowPaid(_uiState.value.today)).getOrThrow()
            announce(R.string.circle_paid_notice, id, paid)
        }
    }

    fun handOver(members: Set<String>) = act(R.string.circle_payment_failed) { id ->
        val handed = useCase.getPot(id, members, HowPaid(_uiState.value.today)).getOrThrow()
        announce(R.string.circle_handed_over_notice, id, handed)
    }

    fun correct(payments: Set<String>, day: Long, method: CirclePaymentMethod?) =
        act(R.string.circle_payment_failed) { id -> useCase.correct(id, payments, day, method).getOrThrow() }

    fun takeBack(payments: Set<String>) = act(R.string.circle_payment_failed) { id ->
        val removed = useCase.undo(id, payments).getOrThrow() ?: return@act
        savedEntries.announce(uiText(R.string.circle_taken_back), Undo { useCase.putBack(removed).isSuccess })
    }

    private fun announce(@StringRes text: Int, circleId: String, payments: List<CirclePayment>) {
        if (payments.isEmpty()) return
        val ids = payments.mapTo(HashSet()) { it.id }
        savedEntries.announce(uiText(text), Undo { useCase.undo(circleId, ids).isSuccess })
    }

    // The order of turns, and the end

    fun move(member: CircleMember, target: SwapTarget) = act(R.string.circle_move_failed) { id ->
        val before = useCase.move(id, member.id, target, _uiState.value.today).getOrThrow()
        savedEntries.announce(uiText(R.string.circle_turn_changed), Undo { useCase.undoMove(before).isSuccess })
    }

    fun stop() = act(R.string.circle_save_failed) { id ->
        useCase.stop(id, _uiState.value.today).getOrThrow()
        savedEntries.announce(uiText(R.string.circle_stopped_notice), Undo { useCase.goOn(id).isSuccess })
    }

    fun goOn() = act(R.string.circle_save_failed) { id -> useCase.goOn(id).getOrThrow() }

    fun settle() = act(R.string.circle_save_failed) { id ->
        useCase.settle(id, _uiState.value.today).getOrThrow()
        savedEntries.announce(uiText(R.string.circle_settled_notice), Undo { useCase.unsettle(id).isSuccess })
    }

    fun unsettle() = act(R.string.circle_save_failed) { id -> useCase.unsettle(id).getOrThrow() }

    fun delete() = act(R.string.circle_delete_failed) { id ->
        val deleted = useCase.delete(id).getOrThrow()
        savedEntries.announce(uiText(R.string.deleted_notice, UiText.Plain(deleted.circle.name)), Undo { useCase.restore(deleted).isSuccess })
        _uiState.update { it.copy(isDeleted = true) }
    }

    private fun act(@StringRes failure: Int, what: suspend (circleId: String) -> Unit) {
        val state = _uiState.value
        val id = state.book?.circle?.id ?: return
        if (state.isBusy || state.isDeleted) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val result = resultOf { what(id) }
            result.onFailure { Log.w(TAG, "Changing a circle failed", it) }
            notifications.tidyUp(id)
            _uiState.update { it.copy(isBusy = false, message = result.exceptionOrNull()?.toUiText(failure) ?: it.message) }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val TAG = "CircleViewModel"
    }
}

data class CircleUiState(
    val book: CircleBook? = null,
    val unit: MoneyUnit = MoneyUnit(symbol = ""),
    /** A number as in LocalDays. */
    val today: Long = 0L,
    /** The round whose list an organiser looks at. */
    val shownRound: Int? = null,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    /** It was deleted from this screen, which should now close. */
    val isDeleted: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
)
