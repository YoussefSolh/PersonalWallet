package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.RoundingMode
import java.util.UUID
import javax.inject.Inject

/** The form for a recurring transaction: what to add, how often, and when next. */
@HiltViewModel
class EditRecurringViewModel @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val getCategoriesUseCase: GetCategoriesUseCase,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val saveRecurringTransactionUseCase: SaveRecurringTransactionUseCase,
    private val addDueTransactionsUseCase: AddDueTransactionsUseCase,
    private val reminderStore: ReminderStore,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditRecurringUiState())
    val uiState: StateFlow<EditRecurringUiState> = _uiState.asStateFlow()

    private val selectedType = MutableStateFlow(TransactionType.EXPENSE)
    private var started = false
    private var stored: RecurringTransaction? = null

    /** Loads the form for a new rule, or for [ruleId] when editing. Safe to call again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(ruleId: String?) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = ruleId != null) }
        savedState.keepForm {
            _uiState.value.takeUnless { it.isLoading || it.isDone }?.let {
                mapOf(
                    "type" to it.type.name,
                    "amount" to it.amount,
                    "description" to it.description,
                    "category" to it.categoryId,
                    "wallet" to it.walletId,
                    "destination" to it.destinationId,
                    "frequency" to it.frequency.name,
                    "date" to it.nextDate.toString(),
                    "paused" to it.isPaused.toString(),
                    "asks" to it.asksFirst.toString(),
                    "end" to it.endDate?.toString()
                )
            }
        }

        viewModelScope.launch {
            resultOf {
                val wallets = getAllWalletsUseCase().first()
                val rule = ruleId?.let {
                    recurringRepository.getById(it) ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND)
                }
                stored = rule
                _uiState.update { it.copy(wallets = wallets, isLoading = false).filledFrom(rule, wallets).restored() }
                selectedType.value = _uiState.value.type
            }.onFailure { e ->
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.transaction_load_failed)) }
            }
        }
        viewModelScope.launch {
            selectedType.flatMapLatest { type ->
                if (type == TransactionType.TRANSFER) {
                    flowOf(emptyList())
                } else {
                    flow { emitAll(getCategoriesUseCase(type)) }.catch { emit(emptyList()) }
                }
            }.collect { categories -> _uiState.update { it.copy(categories = categories) } }
        }
    }

    private fun EditRecurringUiState.restored(): EditRecurringUiState {
        val form = savedState.keptForm() ?: return this
        return copy(
            type = form["type"]?.let { TransactionType.valueOf(it) } ?: type,
            amount = form["amount"].orEmpty(),
            description = form["description"].orEmpty(),
            categoryId = form["category"],
            walletId = form["wallet"],
            destinationId = form["destination"],
            frequency = form["frequency"]?.let { RecurrenceFrequency.valueOf(it) } ?: frequency,
            nextDate = form["date"]?.toLongOrNull() ?: nextDate,
            isPaused = form["paused"].toBoolean(),
            asksFirst = form["asks"].toBoolean(),
            endDate = form["end"]?.toLongOrNull()
        )
    }

    private fun EditRecurringUiState.filledFrom(rule: RecurringTransaction?, wallets: List<Wallet>): EditRecurringUiState {
        if (rule == null) return copy(walletId = wallets.firstOrNull()?.id, nextDate = System.currentTimeMillis())
        val isTransfer = rule.type == TransactionType.TRANSFER
        return copy(
            type = rule.type,
            amount = rule.amount.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            description = rule.description,
            categoryId = if (isTransfer) null else rule.categoryId,
            walletId = if (rule.type == TransactionType.INCOME) rule.toWalletId else rule.fromWalletId,
            destinationId = if (isTransfer) rule.toWalletId else null,
            frequency = rule.frequency,
            nextDate = rule.nextDate,
            isPaused = rule.isPaused,
            asksFirst = rule.asksFirst,
            endDate = rule.endDate
        )
    }

    fun onTypeSelected(type: TransactionType) {
        if (_uiState.value.type == type) return
        selectedType.value = type
        _uiState.update { it.copy(type = type, categoryId = null, categoryError = null, destinationError = null) }
    }

    fun onAmountChanged(amount: String) = _uiState.update { it.copy(amount = amount, amountError = null) }

    fun onDescriptionChanged(description: String) = _uiState.update { it.copy(description = description) }

    fun onCategorySelected(category: Category) = _uiState.update { it.copy(categoryId = category.id, categoryError = null) }

    fun onWalletSelected(wallet: Wallet) = _uiState.update {
        it.copy(walletId = wallet.id, walletError = null, destinationId = it.destinationId.takeIf { id -> id != wallet.id })
    }

    fun onDestinationSelected(wallet: Wallet) = _uiState.update { it.copy(destinationId = wallet.id, destinationError = null) }

    fun onFrequencySelected(frequency: RecurrenceFrequency) = _uiState.update { it.copy(frequency = frequency) }

    fun onDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(nextDate = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.nextDate), endError = null)
    }

    fun onAsksFirstChanged(asksFirst: Boolean) = _uiState.update { it.copy(asksFirst = asksFirst) }

    /** Whether the app would remind of this bill, so that Android has to be asked for the permission. */
    suspend fun remindsOfBills(): Boolean = reminderStore.settings.first().bills

    fun onNotificationsRefused() = _uiState.update { it.copy(message = uiText(R.string.recurring_asks_refused)) }

    /** Null lets it go on for good. */
    fun onEndPicked(pickerMillis: Long?) = _uiState.update {
        it.copy(
            endDate = pickerMillis?.let { day -> PickerDates.fromPickerMillis(day, timeOfDayFrom = it.nextDate) },
            endError = null
        )
    }

    fun onPausedChanged(paused: Boolean) = _uiState.update { it.copy(isPaused = paused) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() = save(backlogConfirmed = false)

    private fun save(backlogConfirmed: Boolean) {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.isDone) return

        val amount = MoneyParser.parse(state.amount)
        val isTransfer = state.type == TransactionType.TRANSFER
        val checked = state.copy(
            amountError = (amount as? MoneyParser.Result.Error)?.toUiText(),
            walletError = if (state.wallet == null) uiText(R.string.error_wallet_required) else null,
            categoryError = if (!isTransfer && state.categoryId == null) uiText(R.string.error_category_required) else null,
            destinationError = if (isTransfer && state.destination == null) {
                uiText(R.string.error_destination_required)
            } else {
                null
            },
            endError = if (endsTooEarly(state)) uiText(R.string.error_recurring_end) else null
        )
        if (checked.hasErrors || amount !is MoneyParser.Result.Ok) {
            _uiState.value = checked
            return
        }

        val now = System.currentTimeMillis()
        val existing = stored
        val keepSchedule = existing != null &&
            existing.frequency == state.frequency && existing.nextDate == state.nextDate
        val dueNow = countAddedRightAway(state, keepSchedule, now)
        // One that is due today is what people expect; a date years ago may be a slip in the calendar
        if (dueNow > 1 && !backlogConfirmed) {
            _uiState.value = checked.copy(backlog = dueNow)
            return
        }

        _uiState.value = checked.copy(isSaving = true, backlog = null)
        val outOf = state.type != TransactionType.INCOME
        val rule = RecurringTransaction(
            id = existing?.id ?: UUID.randomUUID().toString(),
            amount = amount.value,
            type = state.type,
            description = state.description.trim(),
            categoryId = if (isTransfer) SystemCategories.TRANSFER else state.categoryId.orEmpty(),
            fromWalletId = if (outOf) state.walletId else null,
            toWalletId = if (isTransfer) state.destinationId else if (outOf) null else state.walletId,
            frequency = state.frequency,
            startDate = state.nextDate,
            isPaused = state.isPaused,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            endDate = state.endDate,
            asksFirst = state.asksFirst
        )
        write(R.string.recurring_save_failed) {
            if (existing == null) {
                saveRecurringTransactionUseCase.create(rule).getOrThrow()
            } else {
                saveRecurringTransactionUseCase.update(rule, keepSchedule, now).getOrThrow()
            }
            // One that is due today is added right away. If that fails it is tried at the next start
            addDueTransactionsUseCase(now).onFailure { Log.w(TAG, "Adding due transactions failed", it) }
        }
    }

    /**
     * Whether the last day is before the next date. For a rule that has ended that is right, as
     * long as neither of the two is changed.
     */
    private fun endsTooEarly(state: EditRecurringUiState): Boolean {
        val end = state.endDate ?: return false
        val isUnchanged = stored?.let { it.endDate == end && it.nextDate == state.nextDate } ?: false
        return !isUnchanged && LocalDays.number(end) < LocalDays.number(state.nextDate)
    }

    /** How many transactions saving would add at once. A bill is asked about instead. */
    private fun countAddedRightAway(state: EditRecurringUiState, keepSchedule: Boolean, now: Long): Int {
        val existing = stored
        return when {
            state.isPaused || state.asksFirst -> 0
            !keepSchedule -> Recurrence.firstIndexAfter(now, state.nextDate, state.frequency, from = 0)
            // Its dates have not been answered yet, and nobody is asked any more
            existing != null && existing.asksFirst -> existing.openDates(until = now).size
            else -> 0
        }
    }

    /** The answer to whether the dates that have passed already should be added too. */
    fun onBacklogAnswered(add: Boolean) {
        _uiState.update { it.copy(backlog = null) }
        if (add) save(backlogConfirmed = true)
    }

    fun delete() {
        val rule = stored ?: return
        val state = _uiState.value
        if (state.isSaving || state.isDone) return
        _uiState.update { it.copy(isSaving = true) }
        write(R.string.recurring_delete_failed) { recurringRepository.delete(rule.id) }
    }

    private fun write(failure: Int, work: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { work() }.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isDone = true) } },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, message = e.toUiText(failure)) } }
            )
        }
    }

    private companion object {
        const val TAG = "EditRecurringViewModel"
    }
}

data class EditRecurringUiState(
    val isEditMode: Boolean = false,
    val type: TransactionType = TransactionType.EXPENSE,
    val amount: String = "",
    val description: String = "",
    val categoryId: String? = null,
    /** The wallet the money comes out of, or goes into for income. */
    val walletId: String? = null,
    /** For a transfer, the wallet it goes to. */
    val destinationId: String? = null,
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    val nextDate: Long = 0L,
    val isPaused: Boolean = false,
    /** A bill: the app asks on its day instead of adding it. */
    val asksFirst: Boolean = false,
    /** The last day, or null when it goes on for good. */
    val endDate: Long? = null,
    val categories: List<Category> = emptyList(),
    val wallets: List<Wallet> = emptyList(),
    val amountError: UiText? = null,
    val categoryError: UiText? = null,
    val walletError: UiText? = null,
    val destinationError: UiText? = null,
    val endError: UiText? = null,
    /** Set while asking whether to add the transactions of dates that have passed: how many there are. */
    val backlog: Int? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    /** Saved or deleted: the screen should close. */
    val isDone: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val wallet: Wallet? get() = wallets.firstOrNull { it.id == walletId }
    val destination: Wallet? get() = wallets.firstOrNull { it.id == destinationId }
    val otherWallets: List<Wallet> get() = wallets.filterNot { it.id == walletId }
    val hasErrors: Boolean
        get() = amountError != null || categoryError != null || walletError != null || destinationError != null ||
            endError != null
}
