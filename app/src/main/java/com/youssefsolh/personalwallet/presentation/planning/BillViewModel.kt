package com.youssefsolh.personalwallet.presentation.planning

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow
import com.youssefsolh.personalwallet.presentation.viewmodel.keepForm
import com.youssefsolh.personalwallet.presentation.viewmodel.keptForm
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One bill that is due: add it, with another amount or day if need be, or skip it. */
@HiltViewModel
class BillViewModel @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val walletRepository: WalletRepository,
    private val answerBill: AnswerBillUseCase,
    private val reminderNotifier: ReminderNotifier,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(BillUiState())
    val uiState: StateFlow<BillUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var shownRule: String? = null

    /** Shows the bill. Another one can take its place, when a second notification is tapped. */
    fun start(ruleId: String) {
        if (shownRule == ruleId) return
        val isFirst = shownRule == null
        shownRule = ruleId
        if (!isFirst) _uiState.value = BillUiState()
        savedState.keepForm {
            _uiState.value.takeIf { it.row != null && !it.isDone }?.let {
                mapOf("index" to it.index.toString(), "amount" to it.amount, "date" to it.date.toString())
            }
        }
        viewModelScope.launch {
            resultOf { load(ruleId) }.fold(
                onSuccess = { state -> _uiState.value = if (isFirst) state.restored() else state },
                onFailure = { e ->
                    Log.w(TAG, "Loading a bill failed", e)
                    _uiState.value = BillUiState(isLoading = false, loadError = e.toUiText(R.string.recurring_load_failed))
                }
            )
        }
    }

    private suspend fun load(ruleId: String): BillUiState {
        val moment = now()
        val rule = recurringRepository.getById(ruleId)
        val daysLeft = rule?.let { (LocalDays.number(it.nextDate) - LocalDays.number(moment)).toInt() }
        // Its next date is further away than any reminder: this one was answered somewhere else
        if (rule == null || daysLeft == null || rule.isPaused || rule.hasEnded || daysLeft > ReminderSettings.DAYS_BEFORE.max()) {
            return BillUiState(isLoading = false, isAnswered = true)
        }
        val wallets = walletRepository.getAllWallets().first().associateBy { it.id }
        val categories = categoryRepository.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
        val row = RecurringRow(
            rule = rule,
            category = categories[rule.categoryId],
            fromWallet = wallets[rule.fromWalletId],
            toWallet = wallets[rule.toWalletId],
            openDates = rule.openDates(until = moment).size,
            daysLeft = daysLeft
        )
        return BillUiState(
            row = row,
            index = rule.nextIndex,
            amount = MoneyFormatter.plain(rule.amount, row.decimals),
            // One that is paid early leaves the wallet today
            date = minOf(rule.nextDate, moment),
            isLoading = false
        )
    }

    /** What was typed before Android closed the app, unless the bill has been answered since. */
    private fun BillUiState.restored(): BillUiState {
        val form = savedState.keptForm()?.takeIf { it["index"] == index.toString() } ?: return this
        return copy(amount = form["amount"].orEmpty(), date = form["date"]?.toLongOrNull() ?: date)
    }

    fun onAmountChanged(amount: String) =
        _uiState.update { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    fun onDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(date = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.date))
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun add() {
        val state = _uiState.value
        val row = state.row ?: return
        val amount = readAmount(state.amount, row.decimals, stored = row.rule.amount)
        if (amount !is MoneyParser.Result.Ok) {
            _uiState.update { it.copy(amountError = (amount as? MoneyParser.Result.Error)?.toUiText(row.decimals)) }
            return
        }
        answer(R.string.bill_add_failed) { ruleId -> answerBill.add(ruleId, state.index, now(), amount.value, state.date) }
    }

    fun skip() = answer(R.string.bill_skip_failed) { ruleId -> answerBill.skip(ruleId, _uiState.value.index, now()) }

    private fun answer(failure: Int, act: suspend (ruleId: String) -> Result<Boolean>) {
        val state = _uiState.value
        val ruleId = state.row?.rule?.id ?: return
        if (state.isSaving || state.isDone) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            act(ruleId).fold(
                onSuccess = {
                    // Also when it had been answered already: there is nothing left to do here
                    reminderNotifier.removeBill(ruleId)
                    _uiState.update { it.copy(isSaving = false, isDone = true) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Answering a bill failed", e)
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(failure)) }
                }
            )
        }
    }

    private val RecurringRow.decimals: Int get() = ownWallet?.unit?.decimals ?: CurrencyDecimals.DEFAULT

    private companion object {
        const val TAG = "BillViewModel"
    }
}

data class BillUiState(
    val row: RecurringRow? = null,
    /** The number of the date that is answered here. */
    val index: Int = 0,
    /** As plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    val date: Long = 0L,
    val amountError: UiText? = null,
    val isLoading: Boolean = true,
    /** It was dealt with somewhere else, or is gone. */
    val isAnswered: Boolean = false,
    val isSaving: Boolean = false,
    /** Added or skipped: the screen should close. */
    val isDone: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
)
