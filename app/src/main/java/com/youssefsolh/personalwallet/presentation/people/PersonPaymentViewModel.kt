package com.youssefsolh.personalwallet.presentation.people

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.PersonWithDebts
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.withPerson
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.OpenBalance
import com.youssefsolh.personalwallet.domain.util.PaymentPlan
import com.youssefsolh.personalwallet.domain.util.PaymentPlanner
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.openBalances
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/**
 * The form for one payment that can go to several debts with a person. It says what the payment does
 * before it is recorded. For settling up there is no amount to type: it is the difference between
 * what both owe each other.
 */
@HiltViewModel
class PersonPaymentViewModel @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val personDebtUseCase: PersonDebtUseCase,
    private val savedEntries: SavedEntries,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(PersonPaymentUiState())
    val uiState: StateFlow<PersonPaymentUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        // Not while it is being saved: it would come back as a second payment
        state.takeUnless { it.isLoading || it.isSaving || it.isSaved || it.loadError != null }?.let {
            mapOf(
                "currency" to it.side?.currency,
                "direction" to it.side?.direction?.name,
                "amount" to it.amount,
                "wallet" to it.wallet?.id,
                "date" to it.date.toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false
    private var latest: Loaded? = null

    /** Loads the form for the person of this [name]. Safe to call again. */
    fun start(name: String, settlesUp: Boolean) {
        if (started) return
        started = true
        _uiState.update { it.copy(name = name, settlesUp = settlesUp, date = System.currentTimeMillis()) }
        viewModelScope.launch {
            try {
                combine(
                    debtRepository.getAll(), currencyRepository.getAllCurrencies(), getAllWalletsUseCase()
                ) { debts, currencies, wallets -> Loaded(debts.withPerson(name), currencies, wallets.everyday()) }
                    .collect(::show)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading the debts with a person failed", e)
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.debts_load_failed)) }
            }
        }
    }

    private class Loaded(val person: PersonWithDebts?, val currencies: List<Currency>, val wallets: List<Wallet>)

    private fun show(loaded: Loaded) {
        latest = loaded
        val state = _uiState.value
        // The debts are paid before the form is gone, and it must not change before the user's eyes then
        if (state.isSaving || state.isSaved) return
        form.filledIn { _uiState.update { it.filledFrom(loaded) } }
        if (state.isLoading) form.kept()?.let { kept -> _uiState.update { it.with(kept) } }
    }

    private fun PersonPaymentUiState.filledFrom(loaded: Loaded): PersonPaymentUiState {
        val open = loaded.person?.open.orEmpty()
        val filled = copy(
            debts = open,
            balances = open.openBalances(),
            units = loaded.currencies.associate { it.code to it.unit },
            wallets = loaded.wallets,
            isLoading = false
        )
        return filled.copy(loadError = if (filled.sides.isEmpty()) uiText(R.string.error_debt_not_open) else null)
    }

    /** Puts back what the user had chosen. What the form suggests by itself stays a suggestion. */
    private fun PersonPaymentUiState.with(kept: Map<String, String?>): PersonPaymentUiState {
        val currency = kept["currency"]
        val direction = kept["direction"]
        val filled = copy(
            chosenSide = if (currency != null && direction != null) PaymentSide(currency, DebtDirection.valueOf(direction)) else null,
            date = kept["date"]?.toLongOrNull() ?: date
        )
        return filled.copy(
            typedAmount = kept["amount"].takeIf { it != filled.amount },
            walletChoice = WalletChoice(kept["wallet"]).takeIf { it.id != filled.wallet?.id }
        )
    }

    /** What is typed already stays: it was the amount that counted, not the currency. */
    fun onSideSelected(side: PaymentSide) = _uiState.update { it.copy(chosenSide = side, walletChoice = null, amountError = null) }

    fun onAmountChanged(text: String) = _uiState.update {
        val changed = it.copy(typedAmount = MoneyParser.shorten(text), amountError = null)
        // More digits don't make it smaller, so there is no reason to wait with this one
        changed.copy(amountError = changed.tooLarge)
    }

    /** Null when the money does not go through a wallet of the app. */
    fun onWalletSelected(wallet: Wallet?) = _uiState.update { it.copy(walletChoice = WalletChoice(wallet?.id)) }

    fun onDatePicked(pickerMillis: Long) =
        _uiState.update { it.copy(date = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.date)) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not pay again
        if (state.isLoading || state.isSaving || state.isSaved) return
        val plan = state.plan
        if (plan == null) {
            _uiState.update { it.copy(amountError = it.wrongAmount ?: it.tooLarge) }
            return
        }
        _uiState.update { it.copy(isSaving = true, amountError = null) }
        viewModelScope.launch {
            personDebtUseCase.addPayments(plan.parts, state.date, state.wallet?.id).fold(
                onSuccess = { parts ->
                    val text = if (state.settlesUp) R.string.settle_up_done else R.string.debt_payment_saved
                    savedEntries.announce(
                        uiText(text),
                        Undo { personDebtUseCase.undoPayments(parts).isSuccess }
                    )
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Recording a payment failed", e)
                    val failure = if (state.settlesUp) R.string.settle_up_failed else R.string.debt_payment_failed
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(failure)) }
                    // What has changed meanwhile
                    latest?.let(::show)
                }
            )
        }
    }

    private companion object {
        const val TAG = "PersonPaymentViewModel"
    }
}

/** What a payment is for: the debts in one currency, of the person or of the user. */
data class PaymentSide(val currency: String, val direction: DebtDirection)

/** The user has chosen the wallet, or none with a null in it. */
data class WalletChoice(val id: String?)

data class PersonPaymentUiState(
    val name: String = "",
    val settlesUp: Boolean = false,
    /** The open debts with the person. */
    val debts: List<PersonDebtWithPayments> = emptyList(),
    val balances: List<OpenBalance> = emptyList(),
    /** How amounts are written, by the code of the currency. */
    val units: Map<String, MoneyUnit> = emptyMap(),
    /** The everyday wallets in all currencies. */
    val wallets: List<Wallet> = emptyList(),
    val chosenSide: PaymentSide? = null,
    /** Null as long as the form offers to pay everything that is open. */
    val typedAmount: String? = null,
    /** Null as long as the form suggests one. */
    val walletChoice: WalletChoice? = null,
    val date: Long = 0L,
    val amountError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    /** What can be paid. When settling up there is one for each currency in which both owe something. */
    val sides: List<PaymentSide>
        get() = if (settlesUp) {
            balances.filter { it.isBothWays }.map {
                PaymentSide(it.currency, if (it.difference.signum() < 0) DebtDirection.BORROWED else DebtDirection.LENT)
            }
        } else {
            balances.flatMap { balance ->
                DebtDirection.entries.filter { balance.of(it).signum() > 0 }.map { PaymentSide(balance.currency, it) }
            }
        }

    /** The one with the debt that is due first, until the user chooses another one. */
    val side: PaymentSide?
        get() = sides.firstOrNull { it == chosenSide }
            ?: sides.firstOrNull { settlesUp && it.currency == chosenSide?.currency }
            ?: debts.firstOrNull()?.debt?.let { first -> sides.firstOrNull { it == PaymentSide(first.currency, first.direction) } }
            ?: sides.firstOrNull()

    val balance: OpenBalance? get() = balances.firstOrNull { it.currency == side?.currency }

    /** How much is open on this side. */
    val open: BigDecimal get() = side?.let { balance?.of(it.direction) } ?: BigDecimal.ZERO

    val unit: MoneyUnit get() = side?.let { unitOf(it.currency) } ?: MoneyUnit(symbol = "")

    fun unitOf(currency: String): MoneyUnit = units[currency] ?: MoneyUnit.ofCode(currency)

    /** What the amount field shows: everything that is open, until something is typed. */
    val amount: String get() = typedAmount ?: MoneyFormatter.plain(open, unit.decimals)

    private val parsedAmount: MoneyParser.Result get() = readAmount(amount, unit.decimals, stored = open)

    /** What is wrong with the amount as a number. */
    internal val wrongAmount: UiText? get() = (parsedAmount as? MoneyParser.Result.Error)?.toUiText(unit.decimals)

    internal val tooLarge: UiText?
        get() = uiText(R.string.error_person_payment_too_large, formatMoney(open, unit))
            .takeIf { (parsedAmount as? MoneyParser.Result.Ok)?.let { it.value > open } == true }

    /** What the payment would do. Null as long as the amount makes no sense. */
    val plan: PaymentPlan?
        get() {
            val side = side ?: return null
            if (settlesUp) return PaymentPlanner.settlement(debts, side.currency)
            val amount = (parsedAmount as? MoneyParser.Result.Ok)?.value ?: return null
            return if (amount > open) null else PaymentPlanner.payment(debts, side.currency, side.direction, amount)
        }

    /** Only a wallet in the currency of the debts can take the money, or give it. */
    val walletsForPayment: List<Wallet> get() = wallets.filter { it.currency == side?.currency }

    /** A debt that went through a wallet is probably paid back through one as well. */
    val wallet: Wallet?
        get() = when {
            walletChoice != null -> walletsForPayment.firstOrNull { it.id == walletChoice.id }
            debts.any { it.debt.transactionId != null && it.debt.currency == side?.currency } -> walletsForPayment.firstOrNull()
            else -> null
        }
}
