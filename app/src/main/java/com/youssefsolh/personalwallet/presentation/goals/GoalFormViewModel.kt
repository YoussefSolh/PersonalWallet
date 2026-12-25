package com.youssefsolh.personalwallet.presentation.goals

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.GoalPlan
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GoalDetails
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Emoji
import com.youssefsolh.personalwallet.domain.util.GoalPlanner
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.isOpenGoal
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.NewCurrency
import com.youssefsolh.personalwallet.presentation.viewmodel.fetchInto
import com.youssefsolh.personalwallet.presentation.viewmodel.lengthError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/** The form for a new savings goal, or for changing one. */
@HiltViewModel
class GoalFormViewModel @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val currencyRepository: CurrencyRepository,
    private val goalUseCase: SavingsGoalUseCase,
    private val addCurrency: AddCurrencyUseCase,
    private val getOnlineRate: GetOnlineRateUseCase,
    private val getPeriods: GetPeriodsUseCase,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(GoalFormUiState())
    val uiState: StateFlow<GoalFormUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isLoading || it.savedId != null }?.let {
            mapOf(
                "symbol" to it.symbol,
                "name" to it.name,
                "target" to it.target,
                "currency" to it.currencyCode,
                "rate" to it.newCurrency?.rate?.text,
                "fetched" to it.newCurrency?.rate?.fetchedAt?.toString(),
                "date" to it.date?.toString(),
                "start" to it.alreadySaved
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false

    /** The goal being changed, as it was loaded. */
    private var stored: Wallet? = null

    /** The months and weeks as the user counts them, once they have been read. */
    private var periods: Periods? = null

    /** Loads the form for a new goal, or for [goalId] when editing. Safe to call again. */
    fun start(goalId: String?) {
        if (started) return
        started = true
        form.filledIn { _uiState.update { it.copy(isEditMode = goalId != null, isLoading = goalId != null) } }
        viewModelScope.launch {
            currencyRepository.getAllCurrencies()
                .catch { emit(emptyList()) }
                .collect { currencies ->
                    form.filledIn {
                        change {
                            it.copy(
                                currencies = currencies,
                                currencyCode = it.currencyCode ?: currencies.firstOrNull { currency -> currency.isDefault }?.code
                            )
                        }
                    }
                }
        }
        viewModelScope.launch {
            resultOf { periods = getPeriods() }
            change { it }
        }
        if (goalId == null) restoreForm() else load(goalId)
    }

    private fun load(goalId: String) {
        viewModelScope.launch {
            resultOf {
                val goal = walletRepository.getWalletById(goalId)?.takeIf { it.isOpenGoal }
                    ?: throw DomainException(DomainError.GOAL_NOT_FOUND)
                goal to transactionRepository.hasTransactions(goalId)
            }.fold(
                onSuccess = { (goal, hasTransactions) ->
                    stored = goal
                    val label = GoalLabel.of(goal.name)
                    form.filledIn {
                        change {
                            it.copy(
                                isLoading = false,
                                symbol = label.symbol,
                                name = label.name,
                                target = targetText(goal),
                                currencyCode = goal.currency,
                                isCurrencyLocked = hasTransactions,
                                date = goal.goalDate,
                                alreadySaved = startText(goal)
                            )
                        }
                    }
                    restoreForm()
                },
                onFailure = { e -> _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.goal_load_failed)) } }
            )
        }
    }

    private fun targetText(goal: Wallet): String =
        goal.goalAmount?.let { MoneyFormatter.plain(it, goal.unit.decimals) }.orEmpty()

    private fun startText(goal: Wallet): String =
        if (goal.openingBalance.signum() == 0) "" else MoneyFormatter.plain(goal.openingBalance, goal.unit.decimals)

    /**
     * What an amount field that nobody has touched stands for. It is not read again, because it may
     * have more decimals than its currency has now.
     */
    private fun GoalFormUiState.untouched(text: String, textOf: (Wallet) -> String, amountOf: (Wallet) -> BigDecimal?): MoneyParser.Result? =
        stored?.takeIf { it.currency == currencyCode && text == textOf(it) }?.let(amountOf)?.let { MoneyParser.Result.Ok(it) }

    private fun GoalFormUiState.readTarget(): MoneyParser.Result =
        untouched(target, ::targetText) { it.goalAmount } ?: MoneyParser.parsePlain(target, decimals)

    private fun GoalFormUiState.readStart(): MoneyParser.Result =
        untouched(alreadySaved, ::startText) { it.openingBalance }
            ?: MoneyParser.parsePlain(alreadySaved.ifBlank { "0" }, decimals, allowZero = true)

    private fun restoreForm() {
        val kept = form.kept() ?: return
        change {
            it.copy(
                symbol = kept["symbol"] ?: it.symbol,
                name = kept["name"].orEmpty(),
                target = kept["target"].orEmpty(),
                currencyCode = kept["currency"],
                newCurrency = NewCurrency.restored(kept["currency"], kept["rate"], kept["fetched"]),
                date = kept["date"]?.toLongOrNull(),
                alreadySaved = kept["start"].orEmpty()
            )
        }
    }

    /** Every change of the form also changes what it says about the months. */
    private fun change(change: (GoalFormUiState) -> GoalFormUiState) =
        _uiState.update { state -> change(state).let { it.copy(preview = previewOf(it)) } }

    private fun previewOf(state: GoalFormUiState): GoalPlan? {
        val target = (state.readTarget() as? MoneyParser.Result.Ok)?.value ?: return null
        val date = state.date ?: return null
        val periods = periods ?: return null
        val goal = stored
        // A plan that is under way is on the page of the goal
        if (goal != null && goal.goalDate == date && goal.goalAmount?.compareTo(target) == 0) return null
        val start = (state.readStart() as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO
        val moved = goal?.let { it.balance - it.openingBalance } ?: BigDecimal.ZERO
        val now = System.currentTimeMillis()
        return GoalPlanner.plan(
            goal = Wallet(
                id = "",
                name = "",
                balance = start + moved,
                currencyDecimals = state.decimals,
                kind = WalletKind.SAVINGS,
                goalAmount = target,
                goalDate = date,
                createdAt = now
            ),
            history = emptyList(),
            now = now,
            periods = periods
        )
    }

    fun onSymbolChosen(symbol: String) = change { it.copy(symbol = symbol) }

    /** Takes over the last emoji that was typed. Anything else leaves the symbol as it is. */
    fun onSymbolTyped(text: String) {
        Emoji.allIn(text).lastOrNull()?.let(::onSymbolChosen)
    }

    fun onNameChanged(name: String) = change {
        it.copy(name = name.cutTo(GoalLabel.MAX_NAME_LENGTH), nameError = lengthError(name, GoalLabel.MAX_NAME_LENGTH))
    }

    fun onTargetChanged(target: String) = change { it.copy(target = MoneyParser.shorten(target), targetError = null) }

    /** A currency of the app, or any other from the list of all. */
    fun onCurrencyChosen(chosen: CatalogCurrency) = change { state ->
        state.copy(
            currencyCode = chosen.code,
            currencyError = null,
            newCurrency = NewCurrency(chosen).takeIf { state.currencies.none { it.code == chosen.code } }
        )
    }

    /** The user has added one of their own on the way, on a screen of its own. */
    fun onCurrencyAdded(code: String) = change { it.copy(currencyCode = code, currencyError = null, newCurrency = null) }

    fun onRateChanged(text: String) = updateNewCurrency { it.copy(rate = it.rate.typed(text)) }

    fun fetchRate() {
        val new = _uiState.value.newCurrency ?: return
        if (new.rate.isFetching) return
        viewModelScope.launch {
            getOnlineRate.fetchInto(new.currency.code) { change ->
                // Unless another currency was chosen while the answer was on its way
                updateNewCurrency { if (it.currency.code == new.currency.code) it.copy(rate = change(it.rate)) else it }
            }
        }
    }

    private fun updateNewCurrency(change: (NewCurrency) -> NewCurrency) =
        _uiState.update { it.copy(newCurrency = it.newCurrency?.let(change)) }

    /** Null for no date. The goal has time until the end of the day. */
    fun onDatePicked(pickerMillis: Long?) =
        change { it.copy(date = pickerMillis?.let { day -> PickerDates.endOfDay(day) }, dateError = null) }

    fun onAlreadySavedChanged(text: String) =
        change { it.copy(alreadySaved = MoneyParser.shorten(text), alreadySavedError = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.savedId != null) return

        val goal = stored
        val name = state.name.trim()
        val target = state.readTarget()
        val start = state.readStart()
        val currencyCode = state.currencyCode
        val today = PickerDates.endOfDay(PickerDates.toPickerMillis(System.currentTimeMillis()))
        val checked = state.copy(
            nameError = if (name.isEmpty()) uiText(R.string.error_goal_name) else null,
            targetError = (target as? MoneyParser.Result.Error)?.toUiText(state.decimals),
            currencyError = if (currencyCode == null) uiText(R.string.error_currency_required) else null,
            // A date that has passed since may stay as it is
            dateError = if (state.date != null && state.date <= today && state.date != goal?.goalDate) {
                uiText(R.string.error_goal_date)
            } else {
                null
            },
            alreadySavedError = (start as? MoneyParser.Result.Error)?.toUiText(state.decimals),
            newCurrency = state.newCurrency?.checked()
        )
        if (checked.hasErrors || target !is MoneyParser.Result.Ok || currencyCode == null) {
            _uiState.value = checked
            return
        }

        _uiState.value = checked.copy(isSaving = true)
        val details = GoalDetails(
            label = GoalLabel(state.symbol, name),
            currency = currencyCode,
            target = target.value,
            date = state.date,
            alreadySaved = (start as? MoneyParser.Result.Ok)?.value
        )
        viewModelScope.launch {
            val result = resultOf {
                // It stays in the app even when the goal cannot be saved: then it can be chosen again
                checked.newCurrency?.let { add(it.toCurrency(now = System.currentTimeMillis())) }
                val saved = if (goal == null) goalUseCase.create(details) else goalUseCase.edit(goal.id, details).map { goal.id }
                saved.getOrThrow()
            }
            result.fold(
                onSuccess = { id -> _uiState.update { it.copy(isSaving = false, savedId = id) } },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.goal_save_failed)) } }
            )
        }
    }

    private suspend fun add(currency: Currency) {
        addCurrency(currency).getOrThrow()
        change { state ->
            state.copy(currencies = state.currencies.filterNot { it.code == currency.code } + currency, newCurrency = null)
        }
    }
}

data class GoalFormUiState(
    val isEditMode: Boolean = false,
    val symbol: String = GoalLabel.DEFAULT_SYMBOL,
    val name: String = "",
    /** The amount to reach, as plain text, see [MoneyParser.parsePlain]. */
    val target: String = "",
    val currencyCode: String? = null,
    /** The currencies of the app. */
    val currencies: List<Currency> = emptyList(),
    /** Set when the chosen currency is not one of them yet. It is added together with the goal. */
    val newCurrency: NewCurrency? = null,
    /** Something was moved already, so the currency can't change. */
    val isCurrencyLocked: Boolean = false,
    /** The last moment of the day to reach the goal by, or null. */
    val date: Long? = null,
    /** What was there at the start and is in no wallet of the app, as plain text. */
    val alreadySaved: String = "",
    /** What the amount and the date come to for each month. */
    val preview: GoalPlan? = null,
    val nameError: UiText? = null,
    val targetError: UiText? = null,
    val currencyError: UiText? = null,
    val dateError: UiText? = null,
    val alreadySavedError: UiText? = null,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    /** The id of the goal once it is saved: the screen should close. */
    val savedId: String? = null,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val currency: Currency?
        get() = currencies.firstOrNull { it.code == currencyCode } ?: newCurrency?.preview(others = currencies)
    val decimals: Int get() = currency?.decimals ?: CurrencyDecimals.DEFAULT

    /** What the rate of a new currency is counted from. Null while there is no currency at all. */
    val defaultCurrencyCode: String? get() = currencies.firstOrNull { it.isDefault }?.code
    val hasErrors: Boolean
        get() = listOf(nameError, targetError, currencyError, dateError, alreadySavedError, newCurrency?.rate?.error).any { it != null }
}
