package com.youssefsolh.personalwallet.presentation.goals

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsGoal
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.util.GoalPlanner
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.forTransfers
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.savedEntryText
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.TransferUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID
import javax.inject.Inject

/** What the form does with the goal's money. */
enum class GoalMoneyMode { PUT_ASIDE, TAKE_OUT, REGULARLY }

/**
 * Moves money between a goal and an everyday wallet, now or regularly.
 *
 * The wallet used last is chosen already, and the amount is the part that is planned for this
 * month. It follows the choice of the wallet and the dates until the user types another one.
 */
@HiltViewModel
class GoalMoneyViewModel @Inject constructor(
    private val observeGoals: ObserveGoalsUseCase,
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val currencyRepository: CurrencyRepository,
    private val goalUseCase: SavingsGoalUseCase,
    private val saveRecurringTransactionUseCase: SaveRecurringTransactionUseCase,
    private val addDueTransactionsUseCase: AddDueTransactionsUseCase,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(GoalMoneyUiState())
    val uiState: StateFlow<GoalMoneyUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.transfer.isLoading || it.isSaved }?.let {
            mapOf(
                "wallet" to it.wallet?.id,
                "amount" to it.transfer.amount.takeUnless { _ -> it.isSuggested },
                "received" to it.transfer.receivedInput,
                "frequency" to it.frequency.name,
                "date" to it.firstDate.toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false

    /** Loads the form. Safe to call again. */
    fun start(goalId: String, mode: GoalMoneyMode) {
        if (started) return
        started = true
        _uiState.update { it.copy(mode = mode, firstDate = System.currentTimeMillis()) }
        var isPutBack = false
        viewModelScope.launch {
            flow {
                val last = lastTransfer(goalId)
                emitAll(
                    combine(
                        observeGoals(), walletRepository.getAllWallets(), currencyRepository.getAllCurrencies()
                    ) { overview, wallets, currencies ->
                        val goal = overview.open.firstOrNull { it.id == goalId }
                            ?: throw DomainException(DomainError.GOAL_NOT_FOUND)
                        Loaded(goal, wallets, currencies, last)
                    }
                )
            }
                .catch { e ->
                    Log.w(TAG, "Loading a savings goal failed", e)
                    updateTransfer { it.copy(isLoading = false, loadError = e.toUiText(R.string.goal_load_failed)) }
                }
                .collect { loaded ->
                    form.filledIn { _uiState.update { it.filledFrom(loaded).withSuggestion() } }
                    if (!isPutBack) form.kept()?.let { kept -> _uiState.update { it.restored(kept).withSuggestion() } }
                    isPutBack = true
                }
        }
    }

    private fun GoalMoneyUiState.restored(kept: Map<String, String?>) = copy(
        transfer = transfer.with(kept["wallet"], mode).copy(amount = kept["amount"].orEmpty(), receivedInput = kept["received"]),
        isSuggested = kept["amount"] == null,
        frequency = kept["frequency"]?.let { RecurrenceFrequency.valueOf(it) } ?: frequency,
        firstDate = kept["date"]?.toLongOrNull() ?: firstDate
    )

    /** The last transfer with this goal, or with any other one while this one is new. */
    private suspend fun lastTransfer(goalId: String): Transaction? {
        val own = transactionRepository.getTransactionsByWallet(goalId).first().firstOrNull()
        if (own != null) return own
        val goals = observeGoals().first().let { it.open + it.finished }.map { it.id }.toSet()
        return transactionRepository.search(TransactionFilter(type = TransactionType.TRANSFER), RECENT).first()
            .firstOrNull { it.toWalletId in goals || it.fromWalletId in goals }
    }

    private fun GoalMoneyUiState.filledFrom(loaded: Loaded): GoalMoneyUiState {
        val everyday = loaded.wallets.everyday()
        val chosen = if (mode == GoalMoneyMode.TAKE_OUT) transfer.toWalletId else transfer.fromWalletId
        val walletId = chosen?.takeIf { id -> everyday.any { it.id == id } }
            ?: everyday.firstOrNull { it.id == loaded.last?.fromWalletId || it.id == loaded.last?.toWalletId }?.id
            ?: everyday.firstOrNull()?.id
        return copy(
            goal = loaded.goal,
            last = loaded.last,
            transfer = transfer.copy(
                wallets = loaded.wallets.forTransfers(),
                currencies = loaded.currencies,
                isLoading = false
            ).withGoal(loaded.goal.id, mode).with(walletId, mode)
        )
    }

    private fun TransferUiState.withGoal(goalId: String, mode: GoalMoneyMode) =
        if (mode == GoalMoneyMode.TAKE_OUT) copy(fromWalletId = goalId) else copy(toWalletId = goalId)

    private fun TransferUiState.with(wallet: String?, mode: GoalMoneyMode) =
        if (mode == GoalMoneyMode.TAKE_OUT) copy(toWalletId = wallet) else copy(fromWalletId = wallet)

    /** Fills in the amount, as long as the user has not typed one. */
    private fun GoalMoneyUiState.withSuggestion(): GoalMoneyUiState {
        if (!isSuggested) return this
        val amount = planned?.let(::inWallet)
            // Without a plan the same as last time is the best guess
            ?: last?.takeIf { mode != GoalMoneyMode.TAKE_OUT && it.fromWalletId == transfer.fromWalletId }?.amount
        val decimals = transfer.sentDecimals
        // Never more decimals than the field takes, and never a little short
        val text = amount?.setScale(decimals, RoundingMode.CEILING)?.let { MoneyFormatter.plain(it, decimals) }
        return copy(transfer = transfer.copy(amount = text.orEmpty(), receivedInput = null))
    }

    fun onWalletSelected(wallet: Wallet) = _uiState.update {
        it.copy(
            transfer = it.transfer.with(wallet.id, it.mode)
                .copy(receivedInput = null, fromError = null, toError = null, receivedError = null)
        ).withSuggestion()
    }

    fun onAmountChanged(amount: String) = _uiState.update {
        it.copy(isSuggested = false, transfer = it.transfer.copy(amount = MoneyParser.shorten(amount), amountError = null))
    }

    /** What actually arrived, when it differs from the saved rate. It belongs to the amount, which stays as it is from now on. */
    fun onReceivedChanged(text: String) = _uiState.update {
        it.copy(isSuggested = false, transfer = it.transfer.copy(receivedInput = MoneyParser.shorten(text), receivedError = null))
    }

    fun onFrequencySelected(frequency: RecurrenceFrequency) =
        _uiState.update { it.copy(frequency = frequency).withSuggestion() }

    fun onFirstDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(
            firstDate = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.firstDate),
            firstDateError = null
        ).withSuggestion()
    }

    fun clearMessage() = updateTransfer { it.copy(message = null) }

    private fun updateTransfer(change: (TransferUiState) -> TransferUiState) =
        _uiState.update { it.copy(transfer = change(it.transfer)) }

    /** Checks the form and moves the money, or sets up the recurring transfer. */
    fun save() {
        val state = _uiState.value
        val transfer = state.transfer
        val goal = state.goal ?: return
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (transfer.isLoading || transfer.isSaving || state.isSaved) return

        val wallet = state.wallet
        val amount = MoneyParser.parsePlain(transfer.amount, transfer.sentDecimals)
        val received = if (state.asksWhatArrived) MoneyParser.parsePlain(transfer.received, transfer.receivedDecimals) else null
        val now = System.currentTimeMillis()
        val isPast = PickerDates.toPickerMillis(state.firstDate) < PickerDates.toPickerMillis(now)
        val checked = state.copy(
            walletError = when {
                wallet == null -> uiText(R.string.error_wallet_required)
                // Every time the saved rate would be asked for
                state.mode == GoalMoneyMode.REGULARLY && amount is MoneyParser.Result.Ok &&
                    transfer.isCrossCurrency && transfer.convertedAmount == null -> uiText(R.string.error_currency_no_rate)
                else -> null
            },
            firstDateError = if (state.mode == GoalMoneyMode.REGULARLY && isPast) uiText(R.string.error_goal_first_date) else null,
            transfer = transfer.copy(
                amountError = when {
                    amount is MoneyParser.Result.Error -> amount.toUiText(transfer.sentDecimals)
                    amount is MoneyParser.Result.Ok && state.mode == GoalMoneyMode.TAKE_OUT && amount.value > goal.saved ->
                        uiText(R.string.error_goal_more_than_in_it)
                    else -> null
                },
                // Without an amount there is nothing to convert yet
                receivedError = (received as? MoneyParser.Result.Error)
                    ?.takeUnless { transfer.receivedInput == null && amount is MoneyParser.Result.Error }
                    ?.toUiText(transfer.receivedDecimals)
            )
        )
        if (checked.hasErrors || wallet == null || amount !is MoneyParser.Result.Ok || received is MoneyParser.Result.Error) {
            _uiState.value = checked
            return
        }

        _uiState.value = checked.copy(transfer = checked.transfer.copy(isSaving = true))
        viewModelScope.launch {
            val arrived = (received as? MoneyParser.Result.Ok)?.value
            val result = when (state.mode) {
                GoalMoneyMode.PUT_ASIDE -> goalUseCase.putAside(goal.id, wallet.id, amount.value, arrived)
                    .onSuccess { savedEntries.announce(savedEntryText(it, category = null, wallet, goal.wallet), SavedEntry(it)) }
                GoalMoneyMode.TAKE_OUT -> goalUseCase.takeOut(goal.id, wallet.id, amount.value, arrived)
                    .onSuccess { savedEntries.announce(savedEntryText(it, category = null, goal.wallet, wallet), SavedEntry(it)) }
                GoalMoneyMode.REGULARLY -> repeat(goal, wallet, amount.value, state, now)
            }
            result.fold(
                onSuccess = { _uiState.update { it.copy(isSaved = true, transfer = it.transfer.copy(isSaving = false)) } },
                onFailure = { e ->
                    updateTransfer { it.copy(isSaving = false, message = e.toUiText(R.string.goal_money_failed)) }
                }
            )
        }
    }

    /** The app's own recurring transactions do the rest, also for a first date that is today. */
    private suspend fun repeat(goal: SavingsGoal, wallet: Wallet, amount: BigDecimal, state: GoalMoneyUiState, now: Long): Result<Unit> {
        val rule = RecurringTransaction(
            id = UUID.randomUUID().toString(),
            amount = amount,
            type = TransactionType.TRANSFER,
            description = "",
            categoryId = SystemCategories.TRANSFER,
            fromWalletId = wallet.id,
            toWalletId = goal.id,
            frequency = state.frequency,
            startDate = state.firstDate,
            createdAt = now,
            updatedAt = now
        )
        return saveRecurringTransactionUseCase.create(rule).onSuccess {
            // If that fails it is tried again at the next start
            addDueTransactionsUseCase(now).onFailure { Log.w(TAG, "Adding due transactions failed", it) }
        }
    }

    private class Loaded(val goal: SavingsGoal, val wallets: List<Wallet>, val currencies: List<Currency>, val last: Transaction?)

    private companion object {
        const val TAG = "GoalMoneyViewModel"

        /** Among so many transfers one with a goal should be found, if there was any lately. */
        const val RECENT = 200
    }
}

data class GoalMoneyUiState(
    val mode: GoalMoneyMode = GoalMoneyMode.PUT_ASIDE,
    val goal: SavingsGoal? = null,
    /** The transfer between the goal and a wallet, as far as it is filled in. */
    val transfer: TransferUiState = TransferUiState(),
    /** The last transfer with a goal, for the wallet and the amount to start with. */
    val last: Transaction? = null,
    /** The amount comes from the app and may still change with the other fields. */
    val isSuggested: Boolean = true,
    /** For a recurring transfer. */
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    val firstDate: Long = 0L,
    val walletError: UiText? = null,
    val firstDateError: UiText? = null,
    val isSaved: Boolean = false
) {
    val wallets: List<Wallet> get() = transfer.wallets.everyday()

    /** The everyday wallet on the other side. */
    val wallet: Wallet?
        get() {
            val id = if (mode == GoalMoneyMode.TAKE_OUT) transfer.toWalletId else transfer.fromWalletId
            return wallets.firstOrNull { it.id == id }
        }

    /** A recurring transfer is converted at the rate of each day. */
    val asksWhatArrived: Boolean get() = transfer.isCrossCurrency && mode != GoalMoneyMode.REGULARLY

    /** What the plan asks for, in the currency of the goal. */
    val planned: BigDecimal?
        get() {
            val goal = goal ?: return null
            val date = goal.wallet.goalDate
            return when (mode) {
                GoalMoneyMode.PUT_ASIDE -> goal.plan?.suggestion?.min(goal.missing)
                GoalMoneyMode.TAKE_OUT -> null
                GoalMoneyMode.REGULARLY -> date?.takeIf { goal.missing.signum() > 0 }
                    ?.let { GoalPlanner.regularPart(goal.wallet, goal.missing, it, firstDate, frequency) }
            }
        }

    /** An amount of the goal in the currency of the wallet, or null when there is no rate. */
    internal fun inWallet(amount: BigDecimal): BigDecimal? {
        val goal = goal ?: return null
        val wallet = wallet ?: return amount
        if (wallet.currency == goal.wallet.currency) return amount
        val byCode = transfer.currencies.associateBy { it.code }
        return byCode[wallet.currency]?.let { byCode[goal.wallet.currency]?.convert(amount, it) }
    }

    val hasErrors: Boolean
        get() = walletError != null || firstDateError != null || transfer.amountError != null || transfer.receivedError != null
}
