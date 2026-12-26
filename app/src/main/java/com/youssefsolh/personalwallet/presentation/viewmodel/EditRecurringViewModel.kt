package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.subscriptions.SubscriptionRules
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.BacklogRule
import com.youssefsolh.personalwallet.domain.usecase.DebitCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.forTransfers
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** The form for a recurring transaction: what to add, how often, and when next. */
@HiltViewModel
class EditRecurringViewModel @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val getCategoriesUseCase: GetCategoriesUseCase,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val debitCards: DebitCardsUseCase,
    private val saveRecurringTransactionUseCase: SaveRecurringTransactionUseCase,
    private val addDueTransactionsUseCase: AddDueTransactionsUseCase,
    private val reminderStore: ReminderStore,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditRecurringUiState())
    val uiState: StateFlow<EditRecurringUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isLoading || it.isDone }?.let {
            mapOf(
                "type" to it.type.name,
                "amount" to it.amount,
                "description" to it.description,
                "category" to it.categoryId,
                "wallet" to it.walletId,
                "debit_card" to it.debitCard?.id,
                "destination" to it.destinationId,
                "frequency" to it.frequency.name,
                "date" to it.nextDate.toString(),
                "paused" to it.isPaused.toString(),
                "asks" to it.asksFirst.toString(),
                "end" to it.endDate?.toString(),
                "times" to it.times,
                "subscription" to it.isSubscription.toString(),
                "trial" to it.trialEndsOn?.toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private val selectedType = MutableStateFlow(TransactionType.EXPENSE)
    private var started = false
    private var stored: RecurringTransaction? = null

    /** Loads the form for a new rule, [asSubscription] when it is meant to be one, or for [ruleId] when editing. Safe to call again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(ruleId: String?, asSubscription: Boolean = false) {
        if (started) return
        started = true
        _uiState.update { it.copy(isEditMode = ruleId != null) }

        viewModelScope.launch {
            resultOf {
                val wallets = getAllWalletsUseCase().first()
                val rule = ruleId?.let {
                    recurringRepository.getById(it) ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND)
                }
                val cards = debitCards.usable()
                // It stays with the rule until the user changes something about it
                val own = rule?.debitCardId?.takeIf { id -> cards.none { it.id == id } }?.let { debitCards.find(it) }
                stored = rule
                form.filledIn { _uiState.update { it.copy(wallets = wallets, debitCards = cards, unusableCard = own, isLoading = false, isSubscription = asSubscription).filledFrom(rule, wallets) } }
                form.kept()?.let { kept -> _uiState.update { it.restored(kept) } }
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

    private fun EditRecurringUiState.restored(kept: Map<String, String?>) = copy(
        type = kept["type"]?.let { TransactionType.valueOf(it) } ?: type,
        amount = kept["amount"].orEmpty(),
        description = kept["description"].orEmpty(),
        categoryId = kept["category"] ?: categoryId,
        walletId = kept["wallet"],
        debitCardId = kept["debit_card"],
        destinationId = kept["destination"],
        frequency = kept["frequency"]?.let { RecurrenceFrequency.valueOf(it) } ?: frequency,
        nextDate = kept["date"]?.toLongOrNull() ?: nextDate,
        isPaused = kept["paused"].toBoolean(),
        asksFirst = kept["asks"].toBoolean(),
        endDate = kept["end"]?.toLongOrNull(),
        times = kept["times"].orEmpty(),
        isSubscription = kept["subscription"].toBoolean(),
        trialEndsOn = kept["trial"]?.toLongOrNull()
    )

    private fun EditRecurringUiState.filledFrom(rule: RecurringTransaction?, wallets: List<Wallet>): EditRecurringUiState {
        if (rule == null) return copy(walletId = wallets.everyday().firstOrNull()?.id, nextDate = System.currentTimeMillis())
        val isTransfer = rule.type == TransactionType.TRANSFER
        return copy(
            type = rule.type,
            amount = MoneyFormatter.plain(rule.amount, wallets.find { it.id == rule.ownWalletId }.decimals),
            description = rule.description,
            categoryId = if (isTransfer) categoryId else rule.categoryId,
            walletId = rule.ownWalletId,
            debitCardId = rule.debitCardId,
            destinationId = if (isTransfer) rule.toWalletId else null,
            frequency = rule.frequency,
            nextDate = rule.nextDate,
            isPaused = rule.isPaused,
            asksFirst = rule.asksFirst,
            endDate = rule.endDate.takeUnless { rule.runsNumberOfTimes },
            times = rule.times?.takeIf { rule.runsNumberOfTimes }?.toString().orEmpty(),
            storedSchedule = RuleSchedule(rule.startDate, rule.frequency, rule.nextIndex),
            isBehind = (rule.isPaused || rule.hasEnded) && rule.nextDate < System.currentTimeMillis(),
            instalments = rule.takeIf { it.instalmentTotal != null },
            isSubscription = rule.isSubscription,
            trialEndsOn = rule.trialEndsOn
        )
    }

    fun onTypeSelected(type: TransactionType) {
        if (_uiState.value.type == type) return
        selectedType.value = type
        _uiState.update {
            val changed = it.copy(type = type, categoryId = DefaultCategories.otherFor(type), destinationError = null)
            // Only a transfer can come out of a savings goal
            val hasToChange = type != TransactionType.TRANSFER && changed.wallet?.isGoal == true
            if (hasToChange) changed.copy(walletId = changed.walletChoices.firstOrNull()?.id) else changed
        }
    }

    fun onAmountChanged(amount: String) =
        _uiState.update { it.copy(amount = MoneyParser.shorten(amount), amountError = null) }

    fun onDescriptionChanged(description: String) = _uiState.update {
        it.copy(
            description = description.cutTo(Limits.DESCRIPTION_LENGTH),
            descriptionError = lengthError(description, Limits.DESCRIPTION_LENGTH)
        )
    }

    fun onCategorySelected(category: Category) = _uiState.update { it.copy(categoryId = category.id) }

    /** With the [card] it is paid with, or from the [wallet] itself. */
    fun onPaidWith(wallet: Wallet, card: DebitCard?) = _uiState.update {
        it.copy(
            walletId = wallet.id,
            debitCardId = card?.id,
            walletError = null,
            destinationId = it.destinationId.takeIf { id -> id != wallet.id }
        )
    }

    fun onDestinationSelected(wallet: Wallet) = _uiState.update { it.copy(destinationId = wallet.id, destinationError = null) }

    fun onFrequencySelected(frequency: RecurrenceFrequency) =
        _uiState.update { it.copy(frequency = frequency, dateError = null, timesError = null) }

    fun onDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(
            nextDate = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.nextDate),
            dateError = null,
            endError = null
        )
    }

    fun onAsksFirstChanged(asksFirst: Boolean) = _uiState.update { it.copy(asksFirst = asksFirst, dateError = null) }

    fun onSubscriptionChanged(isSubscription: Boolean) = _uiState.update { it.copy(isSubscription = isSubscription, dateError = null) }

    /** The first payment comes after the last free day. Null when there is no free trial. */
    fun onTrialPicked(pickerMillis: Long?) = _uiState.update {
        val lastDay = pickerMillis?.floorDiv(LocalDays.DAY_MILLIS)
        val isPaidTooEarly = lastDay != null && LocalDays.number(it.nextDate) <= lastDay
        it.copy(
            trialEndsOn = lastDay,
            nextDate = if (isPaidTooEarly) PickerDates.fromPickerMillis(pickerMillis + LocalDays.DAY_MILLIS, timeOfDayFrom = it.nextDate) else it.nextDate,
            dateError = null,
            endError = null
        )
    }

    /** Whether the app would remind of this bill, so that Android has to be asked for the permission. */
    suspend fun remindsOfBills(): Boolean = reminderStore.settings.first().bills

    fun onNotificationsRefused() = _uiState.update { it.copy(message = uiText(R.string.recurring_asks_refused)) }

    /** Null lets it go on for good. */
    fun onEndPicked(pickerMillis: Long?) = _uiState.update {
        it.copy(
            endDate = pickerMillis?.let { day -> PickerDates.fromPickerMillis(day, timeOfDayFrom = it.nextDate) },
            times = "",
            dateError = null,
            endError = null,
            timesError = null
        )
    }

    /** Instead of a last day. An empty text lets it go on for good. */
    fun onTimesChanged(times: String) = _uiState.update {
        it.copy(times = MoneyParser.shorten(times), endDate = null, dateError = null, endError = null, timesError = null)
    }

    fun onPausedChanged(paused: Boolean) = _uiState.update { it.copy(isPaused = paused, dateError = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() = save(backlogConfirmed = false)

    private fun save(backlogConfirmed: Boolean) {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.isDone) return

        val now = System.currentTimeMillis()
        val existing = stored
        val isDateKept = existing?.nextDate == state.nextDate
        val keepSchedule = isDateKept && existing?.frequency == state.frequency

        val decimals = state.wallet.decimals
        val amount = readAmount(
            state.amount,
            decimals,
            stored = existing?.takeIf { it.ownWalletId == state.walletId }?.amount
        )
        val isTransfer = state.type == TransactionType.TRANSFER
        val checked = state.copy(
            amountError = (amount as? MoneyParser.Result.Error)?.toUiText(decimals),
            walletError = if (state.wallet == null) uiText(R.string.error_wallet_required) else null,
            destinationError = if (isTransfer && state.destination == null) {
                uiText(R.string.error_destination_required)
            } else {
                null
            },
            dateError = when {
                isTooLongAgo(state, keepSchedule, now) -> uiText(R.string.error_recurring_too_long_ago, BacklogRule.MAX_DATES)
                state.trial.let { it != null && LocalDays.number(state.nextDate) <= it } -> uiText(R.string.subs_trial_error)
                else -> null
            },
            endError = if (endsTooEarly(state)) uiText(R.string.error_recurring_end) else null,
            timesError = if (hasWrongTimes(state)) {
                uiText(R.string.error_recurring_times, state.fewestTimes, state.mostTimes)
            } else {
                null
            }
        )
        if (checked.hasErrors || amount !is MoneyParser.Result.Ok) {
            _uiState.value = checked
            return
        }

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
            description = state.description.trim().cutTo(Limits.DESCRIPTION_LENGTH),
            categoryId = if (isTransfer) SystemCategories.TRANSFER else state.categoryId,
            fromWalletId = if (outOf) state.walletId else null,
            toWalletId = if (isTransfer) state.destinationId else if (outOf) null else state.walletId,
            frequency = state.frequency,
            startDate = state.nextDate,
            isPaused = state.isPaused,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            endDate = state.endDate,
            asksFirst = state.asksFirst,
            instalmentTotal = state.instalments?.instalmentTotal,
            debitCardId = state.debitCard?.id,
            isSubscription = state.isSubscription && state.canBeSubscription,
            trialEndsOn = state.trial
        )
        val isSameCurrency = state.wallets.find { it.id == existing?.ownWalletId }?.currency == state.wallet?.currency
        val times = state.times.toIntOrNull()
        write(R.string.recurring_save_failed) {
            if (existing == null) {
                saveRecurringTransactionUseCase.create(rule, times = times).getOrThrow()
            } else {
                saveRecurringTransactionUseCase.update(rule, keepSchedule, now, times, isDateKept, isSameCurrency).getOrThrow()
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

    /** The same for a number: one that is over is only right as long as nothing about it is changed. A thousand days are fine, a thousand years are not. */
    private fun hasWrongTimes(state: EditRecurringUiState): Boolean {
        val isUnchanged = stored?.let { it.runsNumberOfTimes && it.times.toString() == state.times && it.nextDate == state.nextDate && it.frequency == state.frequency } ?: false
        return state.times.isNotEmpty() && state.typedTimes == null && !isUnchanged
    }

    /** Whether saving would add far too many transactions. A bill starts with the last date that has come. */
    private fun isTooLongAgo(state: EditRecurringUiState, keepSchedule: Boolean, now: Long): Boolean =
        !keepSchedule && !state.isPaused && !state.asksFirst &&
            BacklogRule.isTooLong(state.nextDate, state.frequency, nextIndex = 0, now, state.lastDay)

    /** How many transactions saving would add at once. A bill is asked about instead. */
    private fun countAddedRightAway(state: EditRecurringUiState, keepSchedule: Boolean, now: Long): Int {
        val existing = stored
        return when {
            state.isPaused || state.asksFirst -> 0
            !keepSchedule -> {
                val today = LocalDays.number(now)
                val lastDay = state.lastDay?.let { minOf(LocalDays.number(it), today) } ?: today
                Recurrence.firstIndexAfter(LocalDays.end(lastDay), state.nextDate, state.frequency, from = 0)
            }
            // Its dates have not been answered yet, and nobody is asked any more
            existing != null && existing.asksFirst ->
                existing.copy(endDate = state.lastDay).openDates(until = now, limit = BacklogRule.MAX_DATES).size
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
        write(R.string.recurring_delete_failed) {
            // As it is by now: the app may have added a transaction for it while this was open
            val latest = recurringRepository.getById(rule.id) ?: rule
            recurringRepository.delete(rule.id)
            savedEntries.announce(
                uiText(
                    R.string.deleted_notice,
                    ruleName(rule, state.categories.find { it.id == rule.categoryId }, state.wallets.find { it.id == rule.toWalletId })
                ),
                Undo { resultOf { recurringRepository.insert(latest) }.isSuccess }
            )
        }
    }

    private fun write(failure: Int, work: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { work() }.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, isDone = true) } },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, message = e.toUiText(failure)) } }
            )
        }
    }

    private val Wallet?.decimals: Int get() = this?.unit?.decimals ?: CurrencyDecimals.DEFAULT

    /** The wallet the money comes out of, or goes into for income. The amount is in its currency. */
    private val RecurringTransaction.ownWalletId: String?
        get() = if (type == TransactionType.INCOME) toWalletId else fromWalletId

    private companion object {
        const val TAG = "EditRecurringViewModel"
    }
}

data class EditRecurringUiState(
    val isEditMode: Boolean = false,
    val type: TransactionType = TransactionType.EXPENSE,
    /** As plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    val description: String = "",
    /** Goes under "Other" until the user chooses one, like any transaction. */
    val categoryId: String = DefaultCategories.otherFor(TransactionType.EXPENSE),
    /** The wallet the money comes out of, or goes into for income. */
    val walletId: String? = null,
    /** See [debitCard]. */
    val debitCardId: String? = null,
    /** For a transfer, the wallet it goes to. */
    val destinationId: String? = null,
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    val nextDate: Long = 0L,
    val isPaused: Boolean = false,
    /** A bill: the app asks on its day instead of adding it. */
    val asksFirst: Boolean = false,
    /** The last day the user has picked. Null when it runs a number of [times], or goes on for good. */
    val endDate: Long? = null,
    /** How many times it runs in all, as typed. Mostly empty. */
    val times: String = "",
    /** The dates of the rule that is edited, as they are stored. */
    val storedSchedule: RuleSchedule? = null,
    /** The next of them is over already, because the rule was paused or had ended. */
    val isBehind: Boolean = false,
    /**
     * The purchase in instalments that is edited. What it costs and when it is paid was agreed on when it was bought, so
     * the form leaves that alone.
     */
    val instalments: RecurringTransaction? = null,
    val isSubscription: Boolean = false,
    /** The last day of its free trial, a number as in LocalDays. */
    val trialEndsOn: Long? = null,
    val categories: List<Category> = emptyList(),
    val wallets: List<Wallet> = emptyList(),
    /** Those that can be paid with. Each stands below its account. */
    val debitCards: List<DebitCard> = emptyList(),
    /** The card of the rule that is edited, when it is switched off, or when its account is a credit card now. */
    val unusableCard: DebitCard? = null,
    val amountError: UiText? = null,
    val walletError: UiText? = null,
    val destinationError: UiText? = null,
    val descriptionError: UiText? = null,
    /** The date is so long ago that saving would add far too many transactions. */
    val dateError: UiText? = null,
    val endError: UiText? = null,
    val timesError: UiText? = null,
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

    /** What it is paid with, when that is a card of the wallet. A deleted one is none. */
    val debitCard: DebitCard? get() = (debitCards + listOfNotNull(unusableCard)).find { it.id == debitCardId && it.walletId == walletId }

    /** The cards to choose from. One that can't be used is only there as long as it is the chosen one. */
    val debitCardChoices: List<DebitCard> get() = debitCards + listOfNotNull(unusableCard?.takeIf { it == debitCard })
    val destination: Wallet? get() = wallets.firstOrNull { it.id == destinationId }

    /** What the money can come out of, or go into for income. */
    val walletChoices: List<Wallet>
        get() = when {
            type == TransactionType.TRANSFER -> wallets.forTransfers()
            // In another currency the same number would be another price
            instalments != null -> wallets.everyday().filter { it.currency == (wallet?.currency ?: it.currency) }
            else -> wallets.everyday()
        }
    val otherWallets: List<Wallet> get() = walletChoices.filterNot { it.id == walletId }

    /** The amount typed, when it is a valid one. */
    val parsedAmount: BigDecimal? get() = MoneyParser.parsePlainOrNull(amount, wallet?.unit?.decimals ?: CurrencyDecimals.DEFAULT)

    /** Only something that is paid again and again can be one, and no loan. */
    val canBeSubscription: Boolean
        get() = type == TransactionType.EXPENSE && instalments == null && SubscriptionRules.canBeIn(categoryId)

    /** What is typed about the free trial, as long as it is about a subscription. */
    val trial: Long? get() = trialEndsOn?.takeIf { isSubscription && canBeSubscription }

    /** How many dates are over already. */
    val done: Int get() = storedSchedule?.done ?: 0
    val fewestTimes: Int get() = done + 1
    val mostTimes: Int get() = RuleSchedule.mostTimes(frequency).let { if (done < it) it else done + it }

    /** The number typed, when it is a valid one. */
    val typedTimes: Int? get() = times.toIntOrNull()?.takeIf { it in fewestTimes..mostTimes }

    /** The dates as they are with what is on the form. Null while nobody knows with which one it goes on after a pause. */
    private val schedule: RuleSchedule?
        get() = when {
            storedSchedule?.next != nextDate || storedSchedule.frequency != frequency ->
                RuleSchedule.goingOnWith(nextDate, frequency, done)
            isBehind && !isPaused -> null
            else -> storedSchedule
        }

    /** The last day, picked or worked out from the number of times. */
    val lastDay: Long?
        get() = when {
            endDate != null -> endDate
            typedTimes != null -> typedTimes?.let { schedule?.lastOf(it) }
            // All of them are over, and that is what is stored
            else -> times.toIntOrNull()?.takeIf { it in 1..done }?.let { storedSchedule?.lastOf(it) }
        }

    /** How many times it runs in all, typed or worked out from the last day. */
    val timesInAll: Int?
        get() = typedTimes ?: endDate?.let { end ->
            schedule?.let { it.doneBefore + Recurrence.count(it.start, frequency, end) }?.takeIf { it >= fewestTimes }
        }

    val hasErrors: Boolean
        get() = amountError != null || walletError != null || destinationError != null ||
            dateError != null || endError != null || timesError != null
}
