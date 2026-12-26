package com.youssefsolh.personalwallet.presentation.cards

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CardOverview
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.savedEntryText
import com.youssefsolh.personalwallet.presentation.goals.GoalTransfer
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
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

/** How much is paid. */
enum class CardPayment {
    /** What the bills that were made still ask for. */
    BILL,

    /** All that is owed, also what the next bill will ask for. */
    EVERYTHING,

    /** What the user has typed. */
    OTHER
}

/**
 * Pays a credit card: a transfer from one of the wallets to the card, filled in with what the bill asks for. It
 * is never an expense, because what was bought has been one already.
 */
@HiltViewModel
class PayCardViewModel @Inject constructor(
    private val observeCard: ObserveCardUseCase,
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val currencyRepository: CurrencyRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val savedEntries: SavedEntries,
    private val alerts: AlertStore,
    private val notifier: ReminderNotifier,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(PayCardUiState())
    val uiState: StateFlow<PayCardUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.transfer.isLoading || it.isSaved }?.let {
            mapOf(
                "wallet" to it.transfer.fromWalletId,
                "payment" to it.payment.name,
                "amount" to it.transfer.amount.takeIf { _ -> it.payment == CardPayment.OTHER },
                "received" to it.transfer.receivedByHand.takeIf { _ -> it.payment == CardPayment.OTHER },
                "date" to it.date?.toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false

    /** The bill it was opened for, see [PayCardRoute.closingDay]. */
    private var billKey: String? = null

    /** Loads the form. Safe to call again. */
    fun start(cardId: String, closingDay: Long? = null) {
        if (started) return
        started = true
        billKey = closingDay?.let { Reminder.CardBill.keyOf(cardId, it) }
        var isPutBack = false
        viewModelScope.launch {
            flow {
                val lastWalletId = lastPayment(cardId)?.fromWalletId
                emitAll(
                    combine(observeCard(cardId), walletRepository.getAllWallets(), currencyRepository.getAllCurrencies()) { card, wallets, currencies ->
                        val overview = card ?: throw DomainException(DomainError.WALLET_NOT_FOUND)
                        val transfer = GoalTransfer(wallets = wallets, currencies = currencies, toWalletId = cardId, isLoading = false)
                        Loaded(overview, transfer, lastWalletId)
                    }
                )
            }
                .catch { e ->
                    Log.w(TAG, "Loading a card failed", e)
                    updateTransfer { it.copy(isLoading = false, loadError = e.toUiText(R.string.wallet_load_failed)) }
                }
                .collect { loaded ->
                    // Once it is paid, there may be nothing left to fill in
                    if (_uiState.value.isSaved || _uiState.value.transfer.isSaving) return@collect
                    form.filledIn { _uiState.update { it.filledFrom(loaded).withSuggestion() } }
                    if (!isPutBack) form.kept()?.let { kept -> _uiState.update { it.restored(kept).withSuggestion() } }
                    isPutBack = true
                }
        }
    }

    private suspend fun lastPayment(cardId: String): Transaction? =
        transactionRepository.search(TransactionFilter(walletId = cardId, type = TransactionType.TRANSFER), RECENT).first()
            .firstOrNull { it.toWalletId == cardId }

    private fun PayCardUiState.filledFrom(loaded: Loaded): PayCardUiState {
        val isFirst = overview == null
        val filled = copy(
            overview = loaded.overview,
            transfer = transfer.copy(
                wallets = loaded.transfer.wallets,
                currencies = loaded.transfer.currencies,
                toWalletId = loaded.transfer.toWalletId,
                isLoading = false
            )
        )
        val card = loaded.overview.card
        val choices = filled.wallets
        val walletId = transfer.fromWalletId?.takeIf { id -> choices.any { it.id == id } }
            ?: choices.firstOrNull { it.id == loaded.lastWalletId }?.id
            // Another card is seldom what a card is paid with
            ?: choices.firstOrNull { !it.isCard && it.currency == card.currency }?.id
            ?: choices.firstOrNull { !it.isCard }?.id
            ?: choices.firstOrNull()?.id
        val payment = if (isFirst && loaded.overview.standing.due.signum() == 0) CardPayment.EVERYTHING else payment
        return filled.copy(transfer = filled.transfer.copy(fromWalletId = walletId), payment = payment)
    }

    private fun PayCardUiState.restored(kept: Map<String, String?>): PayCardUiState = copy(
        transfer = transfer.copy(fromWalletId = kept["wallet"], amount = kept["amount"].orEmpty()).withReceivedByHand(kept["received"]),
        payment = kept["payment"]?.let { CardPayment.valueOf(it) } ?: payment,
        date = kept["date"]?.toLongOrNull()
    )

    /** Fills in what is owed, unless the user has typed an amount. In another currency, just that much arrives. */
    private fun PayCardUiState.withSuggestion(): PayCardUiState {
        val wanted = wanted ?: return this
        val wallet = transfer.fromWallet
        val card = overview?.card ?: return this
        val isSame = wallet == null || wallet.currency == card.currency
        val byCode = transfer.currencies.associateBy { it.code }
        val sent = if (isSame) wanted else byCode[wallet?.currency]?.let { byCode[card.currency]?.convert(wanted, it) }
        return copy(
            transfer = transfer.copy(
                amount = sent?.takeIf { it.signum() > 0 }?.let { plain(it, transfer.sentDecimals) }.orEmpty(),
                receivedInput = if (isSame) null else plain(wanted, card.unit.decimals),
                receivedRate = null,
                amountError = null,
                receivedError = null
            )
        )
    }

    /** With no more decimals than the field takes, and never a little short. */
    private fun plain(amount: BigDecimal, decimals: Int): String =
        MoneyFormatter.plain(if (amount.stripTrailingZeros().scale() > decimals) amount.setScale(decimals, RoundingMode.CEILING) else amount, decimals)

    fun onPaymentChosen(payment: CardPayment) = _uiState.update { it.copy(payment = payment).withSuggestion() }

    fun onWalletSelected(wallet: Wallet) = _uiState.update {
        it.copy(transfer = it.transfer.withoutReceived().copy(fromWalletId = wallet.id), walletError = null).withSuggestion()
    }

    fun onAmountChanged(amount: String) = _uiState.update {
        // What was filled in as arriving belonged to the other amount
        val transfer = if (it.payment == CardPayment.OTHER) it.transfer else it.transfer.withoutReceived()
        it.copy(
            payment = CardPayment.OTHER,
            transfer = transfer.copy(amount = MoneyParser.shorten(amount), amountError = null, receivedError = null)
        )
    }

    fun onReceivedChanged(text: String) = _uiState.update {
        it.copy(payment = CardPayment.OTHER, transfer = it.transfer.withReceived(MoneyParser.shorten(text)))
    }

    fun onDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(date = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = System.currentTimeMillis()))
    }

    fun clearMessage() = updateTransfer { it.copy(message = null) }

    private fun updateTransfer(change: (GoalTransfer) -> GoalTransfer) = _uiState.update { it.copy(transfer = change(it.transfer)) }

    /** Checks the form and books the transfer. */
    fun save() {
        val state = _uiState.value
        val transfer = state.transfer
        val card = state.overview?.card ?: return
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (transfer.isLoading || transfer.isSaving || state.isSaved) return

        val wallet = transfer.fromWallet
        val amount = MoneyParser.parsePlain(transfer.amount, transfer.sentDecimals)
        val received = if (transfer.isCrossCurrency) MoneyParser.parsePlain(transfer.received, transfer.receivedDecimals) else null
        val checked = state.copy(
            walletError = if (wallet == null) uiText(R.string.error_wallet_required) else null,
            transfer = transfer.copy(
                amountError = (amount as? MoneyParser.Result.Error)?.toUiText(transfer.sentDecimals),
                // Without an amount there is nothing to convert yet
                receivedError = (received as? MoneyParser.Result.Error)
                    ?.takeUnless { !transfer.isReceivedByHand && amount is MoneyParser.Result.Error }
                    ?.toUiText(transfer.receivedDecimals)
            )
        )
        if (wallet == null || amount !is MoneyParser.Result.Ok || received is MoneyParser.Result.Error) {
            _uiState.value = checked
            return
        }

        val now = System.currentTimeMillis()
        // Who pays a part of a bill that is due already has to hear of the rest, also without having come from a reminder
        val today = LocalDays.number(now)
        val overdueKey = state.overview.standing.bills
            .lastOrNull { bill -> bill.isMade(today) && !bill.isPaid && bill.dueDay.let { it != null && it <= today } }
            ?.let { Reminder.CardBill.keyOf(card.id, it.closingDay) }
        _uiState.value = checked.copy(transfer = checked.transfer.copy(isSaving = true))
        val payment = Transaction(
            id = UUID.randomUUID().toString(),
            amount = amount.value,
            type = TransactionType.TRANSFER,
            description = "",
            categoryId = SystemCategories.TRANSFER,
            fromWalletId = wallet.id,
            toWalletId = card.id,
            timestamp = state.date ?: now,
            createdAt = now,
            updatedAt = now,
            destinationAmount = (received as? MoneyParser.Result.Ok)?.value
        )
        viewModelScope.launch {
            addTransactionUseCase(payment).fold(
                onSuccess = {
                    // The payment is written down. Without this the worst that can happen is another reminder
                    (billKey ?: overdueKey)?.let { key ->
                        resultOf { alerts.setAnswered(key, payment.id) }.onFailure { Log.w(TAG, "Remembering the answer failed", it) }
                    }
                    // It asks for an amount that is not open any more. What is left comes back on its day
                    notifier.removeCard(card.id)
                    val stored = transactionRepository.getTransactionById(payment.id) ?: payment
                    savedEntries.announce(savedEntryText(stored, category = null, wallet, card), SavedEntry(stored))
                    _uiState.update { it.copy(isSaved = true, transfer = it.transfer.copy(isSaving = false)) }
                },
                onFailure = { e ->
                    updateTransfer { it.copy(isSaving = false, message = e.toUiText(R.string.transaction_save_failed)) }
                }
            )
        }
    }

    private class Loaded(val overview: CardOverview, val transfer: GoalTransfer, val lastWalletId: String?)

    private companion object {
        const val TAG = "PayCardViewModel"
        const val RECENT = 20
    }
}

data class PayCardUiState(
    /** Null until it has been read. */
    val overview: CardOverview? = null,
    /** The transfer to the card, as far as it is filled in. */
    val transfer: GoalTransfer = GoalTransfer(),
    val payment: CardPayment = CardPayment.BILL,
    /** The day the user has picked. Null for today. */
    val date: Long? = null,
    val walletError: UiText? = null,
    val isSaved: Boolean = false
) {
    /** Whatever the card can be paid with. */
    val wallets: List<Wallet> get() = transfer.wallets.everyday().filter { it.id != transfer.toWalletId }

    /** The choices that are worth a button. The bill and all that is owed are often the same. */
    val payments: List<CardPayment>
        get() {
            val standing = overview?.standing ?: return emptyList()
            val hasBill = standing.due.signum() > 0
            return listOfNotNull(
                CardPayment.BILL.takeIf { hasBill },
                CardPayment.EVERYTHING.takeIf { standing.owed.signum() > 0 && (!hasBill || standing.owed.compareTo(standing.due) != 0) }
            )
        }

    fun amountOf(payment: CardPayment): BigDecimal? = when (payment) {
        CardPayment.BILL -> overview?.standing?.toPay
        CardPayment.EVERYTHING -> overview?.standing?.owed
        CardPayment.OTHER -> null
    }

    /** What is to arrive on the card. Null when the user decides. */
    val wanted: BigDecimal? get() = amountOf(payment)
}
