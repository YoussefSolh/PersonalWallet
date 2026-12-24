package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Bills and recurring transactions: what is due, what comes next, and what is paused. */
@HiltViewModel
class RecurringListViewModel @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val answerBill: AnswerBillUseCase,
    private val reminderNotifier: ReminderNotifier,
    private val reminderPlanner: ReminderPlanner,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecurringListUiState())
    val uiState: StateFlow<RecurringListUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var watchJob: Job? = null

    init {
        watch()
    }

    /** Reads everything again. The screen calls it when it comes to the front: another day may have begun. */
    fun refresh() {
        if (_uiState.value.loadError != null) _uiState.update { it.copy(isLoading = true, loadError = null) }
        watch()
    }

    private fun watch() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            try {
                combine(
                    recurringRepository.getAll(),
                    categoryRepository.getAllCategoriesIncludingDeleted(),
                    getAllWalletsUseCase()
                ) { rules, categories, wallets ->
                    val moment = now()
                    val categoriesById = categories.associateBy { it.id }
                    val walletsById = wallets.associateBy { it.id }
                    rules.sortedBy { it.nextDate }.map { rule ->
                        RecurringRow(
                            rule = rule,
                            category = categoriesById[rule.categoryId],
                            fromWallet = rule.fromWalletId?.let { walletsById[it] },
                            toWallet = rule.toWalletId?.let { walletsById[it] },
                            openDates = if (rule.isWaiting(moment)) rule.openDates(until = moment).size else 0,
                            daysLeft = (LocalDays.number(rule.nextDate) - LocalDays.number(moment)).toInt()
                        )
                    }
                }.collect { rows ->
                    val (stopped, going) = rows.partition { it.rule.isPaused || it.rule.hasEnded }
                    val (due, next) = going.partition { it.openDates > 0 }
                    _uiState.update { it.copy(due = due, next = next, paused = stopped, isLoading = false, loadError = null) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading recurring transactions failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.recurring_load_failed)) }
            }
        }
    }

    /** Leaves out the bill this time. The message about it can take that back. */
    fun skip(row: RecurringRow) {
        val index = row.rule.nextIndex
        viewModelScope.launch {
            answerBill.skip(row.rule.id, index, now()).fold(
                onSuccess = { isSkipped ->
                    reminderNotifier.removeBill(row.rule.id)
                    _uiState.update {
                        if (isSkipped) {
                            it.copy(message = uiText(R.string.bill_skipped, row.name), skipped = SkippedBill(row.rule.id, index))
                        } else {
                            it.copy(message = uiText(R.string.bill_answered_already), skipped = null)
                        }
                    }
                },
                onFailure = { e -> _uiState.update { it.copy(message = e.toUiText(R.string.bill_skip_failed), skipped = null) } }
            )
        }
    }

    fun undoSkip() {
        val skipped = _uiState.value.skipped ?: return
        viewModelScope.launch {
            val isUndone = answerBill.undoSkip(skipped.ruleId, skipped.index, now()).getOrDefault(false)
            if (!isUndone) _uiState.update { it.copy(message = uiText(R.string.undo_failed), skipped = null) }
        }
    }

    /**
     * For "Later" in a notification while app lock is on: the app is unlocked now, so the reminders
     * of everything that is due can be put off. Only once for each time it was asked for, also when
     * Android closes the app and the screen comes back days later.
     */
    fun putOffReminders() {
        if (savedState.get<Boolean>(PUT_OFF) == true) return
        savedState[PUT_OFF] = true
        viewModelScope.launch {
            val moment = now()
            try {
                val waiting = recurringRepository.getAll().first().filter { it.isWaiting(moment) }
                waiting.forEach {
                    reminderPlanner.remindLater(it.id, it.nextIndex, moment)
                    reminderNotifier.removeBill(it.id)
                }
                if (waiting.isNotEmpty()) _uiState.update { it.copy(message = uiText(R.string.bills_later), skipped = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Putting off the reminders failed", e)
            }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null, skipped = null) }

    private companion object {
        const val TAG = "RecurringListViewModel"
        const val PUT_OFF = "put_off"
    }
}

data class RecurringRow(
    val rule: RecurringTransaction,
    val category: Category?,
    /** The wallets are null when the rule has none, or when it was deleted. */
    val fromWallet: Wallet?,
    val toWallet: Wallet?,
    /** For a bill that is due: how many of its dates have come without an answer. */
    val openDates: Int = 0,
    /** Until the next date: 0 today, below that when it has passed. */
    val daysLeft: Int = 0
) {
    val name: UiText get() = ruleName(rule, category, toWallet)

    /** The wallet the amount is in: the one the money comes out of, or goes into for income. */
    val ownWallet: Wallet? get() = if (rule.fromWalletId != null) fromWallet else toWallet
}

/** A bill that was left out a moment ago. */
data class SkippedBill(val ruleId: String, val index: Int)

data class RecurringListUiState(
    /** Bills whose day has come, the oldest first. */
    val due: List<RecurringRow> = emptyList(),
    val next: List<RecurringRow> = emptyList(),
    /** Paused by the user, or past their last day. */
    val paused: List<RecurringRow> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val message: UiText? = null,
    /** Set together with the message about it. */
    val skipped: SkippedBill? = null
) {
    val rows: List<RecurringRow> get() = due + next + paused
}
