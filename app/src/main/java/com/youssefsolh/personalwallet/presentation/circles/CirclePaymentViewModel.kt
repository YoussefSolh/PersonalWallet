package com.youssefsolh.personalwallet.presentation.circles

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.HowPaid
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import com.youssefsolh.personalwallet.presentation.viewmodel.unitOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/** What the user's own money does: it goes in, all of it comes out, or something is paid after the group has stopped. */
enum class CircleMoney { PAY_IN, GET_POT, OPEN }

/** The form for the user's own money in a circle. */
@HiltViewModel
class CirclePaymentViewModel @Inject constructor(
    private val circles: CircleRepository,
    private val currencyRepository: CurrencyRepository,
    private val getAllWallets: GetAllWalletsUseCase,
    private val useCase: SavingsCircleUseCase,
    private val savedEntries: SavedEntries,
    private val notifications: CircleNotifications,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(CirclePaymentUiState())
    val uiState: StateFlow<CirclePaymentUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        // Not while it is being saved: it would come back as a second payment
        state.takeUnless { it.isLoading || it.isSaving || it.isSaved || it.loadError != null }?.let {
            mapOf("amount" to it.amount, "wallet" to it.wallet?.id, "day" to it.day.toString(), "kept" to it.isKeptBack.toString())
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false

    /** Loads the form. Safe to call again. */
    fun start(circleId: String, money: CircleMoney, round: Int) {
        if (started) return
        started = true
        viewModelScope.launch {
            resultOf {
                val book = circles.getById(circleId)?.book() ?: throw DomainException(DomainError.CIRCLE_NOT_FOUND)
                val unit = currencyRepository.getAllCurrencies().first().associateBy { it.code }.unitOf(book.circle.currency)
                val wallets = getAllWallets().first().everyday().filter { it.currency == book.circle.currency }
                CirclePaymentUiState(
                    book = book,
                    money = money,
                    round = round,
                    unit = unit,
                    wallets = wallets,
                    wallet = wallets.firstOrNull { it.id == book.circle.walletId },
                    day = LocalDays.number(System.currentTimeMillis()),
                    isLoading = false
                ).let { it.copy(amount = MoneyFormatter.plain(it.open, unit.decimals)) }
            }.fold(
                onSuccess = { loaded ->
                    // Done already, in another place or on another day
                    val nothing = uiText(R.string.circle_nothing_open).takeIf { loaded.open.signum() == 0 }
                    form.filledIn { _uiState.value = loaded.copy(loadError = nothing) }
                    form.kept()?.let { kept -> _uiState.update { it.with(kept) } }
                },
                onFailure = { e ->
                    Log.w(TAG, "Loading a circle failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.circle_load_failed)) }
                }
            )
        }
    }

    private fun CirclePaymentUiState.with(kept: Map<String, String?>) = copy(
        amount = kept["amount"] ?: amount,
        wallet = wallets.firstOrNull { it.id == kept["wallet"] },
        day = kept["day"]?.toLongOrNull() ?: day,
        isKeptBack = kept["kept"].toBoolean()
    )

    fun onAmountChanged(text: String) = _uiState.update { it.copy(amount = MoneyParser.shorten(text), amountError = null) }

    /** Null when the money does not go through a wallet of the app. */
    fun onWalletSelected(wallet: Wallet?) = _uiState.update { it.copy(wallet = wallet) }

    fun onDatePicked(pickerMillis: Long) = _uiState.update { it.copy(day = pickerMillis / LocalDays.DAY_MILLIS) }

    fun onKeptBackChanged(isKeptBack: Boolean) = _uiState.update { it.copy(isKeptBack = isKeptBack) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        val book = state.book
        // Once saved the screen is on its way out; a tap that still lands must not pay again
        if (book == null || state.loadError != null || state.isSaving || state.isSaved) return
        val parsed = readAmount(state.amount, state.unit.decimals, stored = state.open)
        val error = when {
            parsed is MoneyParser.Result.Error -> parsed.toUiText(state.unit.decimals)
            parsed is MoneyParser.Result.Ok && parsed.value > state.open -> uiText(R.string.circle_too_much, UiText.Money(state.open, state.unit))
            else -> null
        }
        if (error != null || parsed !is MoneyParser.Result.Ok) {
            _uiState.update { it.copy(amountError = error) }
            return
        }
        _uiState.update { it.copy(isSaving = true, amountError = null) }
        viewModelScope.launch {
            val id = book.circle.id
            val how = HowPaid(state.day, state.wallet?.id)
            when (state.money) {
                CircleMoney.PAY_IN -> useCase.payIn(id, state.round, state.shares, how, parsed.value)
                CircleMoney.GET_POT -> useCase.getPot(id, state.shares, how, parsed.value, keptBack = state.isKeptBack && state.canBeKeptBack)
                CircleMoney.OPEN -> useCase.payOpen(id, parsed.value, how)
            }.fold(
                onSuccess = { payments ->
                    notifications.tidyUp(id)
                    val ids = payments.mapTo(HashSet()) { it.id }
                    val text = if (state.isIncoming) R.string.circle_got_notice else R.string.circle_paid_notice
                    if (ids.isNotEmpty()) savedEntries.announce(uiText(text), Undo { useCase.undo(id, ids).isSuccess })
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e ->
                    Log.w(TAG, "Recording a payment failed", e)
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.circle_payment_failed)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "CirclePaymentViewModel"
    }
}

data class CirclePaymentUiState(
    val book: CircleBook? = null,
    val money: CircleMoney = CircleMoney.PAY_IN,
    val round: Int = 1,
    val unit: MoneyUnit = MoneyUnit(symbol = ""),
    /** Those in the currency of the circle. */
    val wallets: List<Wallet> = emptyList(),
    val wallet: Wallet? = null,
    /** As plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    /** A number as in LocalDays. */
    val day: Long = 0L,
    /** The user's payment for this round was taken off before the money was handed over. */
    val isKeptBack: Boolean = false,
    val amountError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    /** The ids of the user's shares that it is about. */
    val shares: Set<String>
        get() = book?.mine.orEmpty().filter { money != CircleMoney.GET_POT || it.place == round }.mapTo(LinkedHashSet()) { it.id }

    /** The most that can be written down. */
    val open: BigDecimal
        get() {
            val book = book ?: return BigDecimal.ZERO
            val mine = book.mine.filter { it.id in shares }
            return when (money) {
                CircleMoney.PAY_IN -> mine.fold(BigDecimal.ZERO) { sum, share -> sum + book.missing(share, round) }
                CircleMoney.GET_POT -> mine.fold(BigDecimal.ZERO) { sum, share -> sum + book.potLeft(share) }
                CircleMoney.OPEN -> book.worth.abs()
            }
        }

    /** What the user has still to pay in for the round in which they get the money. */
    val ownPayment: BigDecimal
        get() = book?.let { book -> book.mine.filter { it.place == round }.fold(BigDecimal.ZERO) { sum, share -> sum + book.missing(share, round) } }
            ?: BigDecimal.ZERO

    val canBeKeptBack: Boolean get() = money == CircleMoney.GET_POT && ownPayment.signum() > 0

    val isIncoming: Boolean
        get() = money == CircleMoney.GET_POT || money == CircleMoney.OPEN && (book?.worth?.signum() ?: 0) > 0
}
