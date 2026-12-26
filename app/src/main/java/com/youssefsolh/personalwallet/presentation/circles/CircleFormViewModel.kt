package com.youssefsolh.personalwallet.presentation.circles

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.CircleBook.Problem
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.tidyName
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.FormMemory
import com.youssefsolh.personalwallet.presentation.viewmodel.NewCurrency
import com.youssefsolh.personalwallet.presentation.viewmodel.fetchInto
import com.youssefsolh.personalwallet.presentation.viewmodel.lengthError
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** One share as it stands in the form. */
@Serializable
data class FormShare(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val isMe: Boolean = false,
    val isHalf: Boolean = false,
    /** The number of its turn. Null while that is not decided. */
    val place: Int? = null
)

/** The form for a new savings circle, or for changing one. */
@HiltViewModel
class CircleFormViewModel @Inject constructor(
    private val circles: CircleRepository,
    private val currencyRepository: CurrencyRepository,
    private val getAllWallets: GetAllWalletsUseCase,
    private val useCase: SavingsCircleUseCase,
    private val addCurrency: AddCurrencyUseCase,
    private val getOnlineRate: GetOnlineRateUseCase,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(CircleFormUiState())
    val uiState: StateFlow<CircleFormUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState) { state ->
        state.takeUnless { it.isLoading || it.savedId != null }?.let {
            mapOf(
                "name" to it.name,
                "amount" to it.amount,
                "wallet" to it.wallet?.id,
                "currency" to it.currencyCode,
                "rate" to it.newCurrency?.rate?.text,
                "fetched" to it.newCurrency?.rate?.fetchedAt?.toString(),
                "frequency" to it.frequency.name,
                "start" to it.startDay.toString(),
                "rounds" to it.rounds,
                "organiser" to it.isOrganiser.toString(),
                "upToDate" to it.isUpToDate.toString(),
                "note" to it.note,
                "shares" to Json.encodeToString(it.shares)
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges

    private var started = false

    /** The circle being changed, as it was loaded. */
    private var stored: CircleBook? = null

    /** Loads the form for a new circle, or for [circleId] when editing. Safe to call again. */
    fun start(circleId: String?) {
        if (started) return
        started = true
        viewModelScope.launch {
            resultOf {
                val currencies = currencyRepository.getAllCurrencies().first()
                val wallets = getAllWallets().first().everyday()
                val book = circleId?.let { circles.getById(it)?.book() ?: throw DomainException(DomainError.CIRCLE_NOT_FOUND) }
                stored = book
                val today = LocalDays.number(System.currentTimeMillis())
                val empty = CircleFormUiState(
                    isEditMode = book != null, currencies = currencies, wallets = wallets, today = today, isLoading = false
                )
                if (book == null) empty.forNew() else empty.of(book)
            }.fold(
                onSuccess = { loaded ->
                    form.filledIn { _uiState.value = loaded }
                    form.kept()?.let { kept -> _uiState.update { it.with(kept) } }
                },
                onFailure = { e ->
                    Log.w(TAG, "Loading the form of a circle failed", e)
                    _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.circle_load_failed)) }
                }
            )
        }
    }

    private fun CircleFormUiState.forNew() = copy(
        wallet = wallets.firstOrNull(),
        currencyCode = currencies.firstOrNull { it.isDefault }?.code,
        startDay = today,
        shares = listOf(FormShare(isMe = true))
    )

    private fun CircleFormUiState.of(book: CircleBook): CircleFormUiState {
        val circle = book.circle
        val decimals = currencies.firstOrNull { it.code == circle.currency }?.decimals ?: CurrencyDecimals.DEFAULT
        return copy(
            name = circle.name,
            amount = MoneyFormatter.plain(circle.contribution, decimals),
            wallet = wallets.firstOrNull { it.id == circle.walletId && it.currency == circle.currency },
            currencyCode = circle.currency,
            frequency = circle.frequency,
            startDay = circle.startDay,
            rounds = circle.rounds.toString(),
            isOrganiser = circle.isOrganiser,
            note = circle.note,
            shares = book.members.map { FormShare(it.id, it.name, it.isMe, it.isHalf, it.place) },
            isMoneyLocked = book.payments.isNotEmpty(),
            lockedShares = book.payments.mapTo(HashSet()) { it.memberId },
            handedOver = (1..circle.rounds).filterTo(HashSet()) { book.isHandedOver(it) }
        )
    }

    private fun CircleFormUiState.with(kept: Map<String, String?>) = copy(
        name = kept["name"].orEmpty(),
        amount = kept["amount"].orEmpty(),
        wallet = wallets.firstOrNull { it.id == kept["wallet"] },
        currencyCode = kept["currency"],
        newCurrency = NewCurrency.restored(kept["currency"], kept["rate"], kept["fetched"]),
        frequency = kept["frequency"]?.let(RecurrenceFrequency::valueOf) ?: frequency,
        startDay = kept["start"]?.toLongOrNull() ?: startDay,
        rounds = kept["rounds"].orEmpty(),
        isOrganiser = kept["organiser"].toBoolean(),
        isUpToDate = kept["upToDate"].toBoolean(),
        note = kept["note"].orEmpty(),
        shares = kept["shares"]?.let { Json.decodeFromString<List<FormShare>>(it) } ?: shares
    )

    fun onNameChanged(name: String) = _uiState.update {
        it.copy(name = name.cutTo(Limits.NAME_LENGTH), nameError = lengthError(name, Limits.NAME_LENGTH))
    }

    fun onAmountChanged(text: String) = _uiState.update { it.copy(amount = MoneyParser.shorten(text), amountError = null) }

    /** Null when no wallet of the app is used. Then the currency has to be chosen. */
    fun onWalletSelected(wallet: Wallet?) = _uiState.update { it.copy(wallet = wallet, amountError = null) }

    fun onCurrencyChosen(chosen: CatalogCurrency) = _uiState.update { state ->
        state.copy(
            currencyCode = chosen.code,
            amountError = null,
            newCurrency = NewCurrency(chosen).takeIf { state.currencies.none { it.code == chosen.code } }
        )
    }

    /** The user has added one of their own on the way, on a screen of its own. */
    fun onCurrencyAdded(code: String) {
        viewModelScope.launch {
            val currencies = resultOf { currencyRepository.getAllCurrencies().first() }.getOrDefault(_uiState.value.currencies)
            _uiState.update { it.copy(currencies = currencies, currencyCode = code, newCurrency = null) }
        }
    }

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

    fun onFrequencySelected(frequency: RecurrenceFrequency) = _uiState.update { it.copy(frequency = frequency) }

    fun onStartPicked(pickerMillis: Long) = _uiState.update { it.copy(startDay = pickerMillis / LocalDays.DAY_MILLIS) }

    fun onRoundsChanged(text: String) = _uiState.update { it.copy(rounds = text.take(ROUNDS_DIGITS), roundsError = null, sharesError = null) }

    fun onOrganiserChanged(isOrganiser: Boolean) = _uiState.update { state ->
        state.copy(
            isOrganiser = isOrganiser,
            sharesError = null,
            // Whoever keeps only their own payments has no list. What was paid by others is not thrown away
            shares = if (isOrganiser) state.shares else state.shares.filter { it.isMe || it.id in state.lockedShares }
        )
    }

    fun onUpToDateChanged(isUpToDate: Boolean) = _uiState.update { it.copy(isUpToDate = isUpToDate) }

    fun onNoteChanged(note: String) = _uiState.update { it.copy(note = note.cutTo(Limits.DESCRIPTION_LENGTH)) }

    /** A new share of the user, or of somebody else. An organiser's list goes on with the next free turn. */
    fun onShareAdded(isMe: Boolean) = _uiState.update { state ->
        val next = if (state.isOrganiser) state.nextFreePlace() else null
        state.copy(shares = state.shares + FormShare(isMe = isMe, place = next), sharesError = null)
    }

    fun onShareChanged(share: FormShare) = _uiState.update { state ->
        state.copy(
            shares = state.shares.map { if (it.id == share.id) share.copy(name = share.name.cutTo(Limits.NAME_LENGTH)) else it },
            sharesError = null
        )
    }

    fun onShareRemoved(id: String) = _uiState.update { state ->
        if (id in state.lockedShares) state else state.copy(shares = state.shares.filterNot { it.id == id }, sharesError = null)
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isLoading || state.isSaving || state.savedId != null || state.loadError != null) return
        val before = stored
        val decimals = state.unit?.decimals ?: CurrencyDecimals.DEFAULT
        val amount = readAmount(state.amount, decimals, stored = before?.circle?.contribution)
        val currency = state.wallet?.currency ?: state.currencyCode
        val newCurrency = state.newCurrency?.takeIf { state.wallet == null }?.checked()
        val rounds = state.roundCount
        val now = System.currentTimeMillis()
        val id = before?.circle?.id ?: UUID.randomUUID().toString()
        val circle = (before?.circle ?: SavingsCircle(id, "", "", BigDecimal.ZERO, state.frequency, state.startDay, rounds, createdAt = now)).copy(
            name = tidyName(state.name),
            currency = currency.orEmpty(),
            contribution = (amount as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO,
            frequency = state.frequency,
            startDay = state.startDay,
            rounds = rounds,
            isOrganiser = state.isOrganiser,
            walletId = state.wallet?.id,
            note = state.note.trim(),
            updatedAt = now
        )
        val members = state.shares.mapIndexed { index, share ->
            CircleMember(
                share.id, id, tidyName(share.name), share.isMe, share.place, share.isHalf,
                // Later ones come after the others
                createdAt = before?.members?.firstOrNull { it.id == share.id }?.createdAt ?: (now + index)
            )
        }
        val problem = CircleBook(circle, members).problem(decimals)
        val fewest = before?.fewestRounds ?: 0
        val lastPaid = before?.payments?.maxOfOrNull { it.round } ?: 0
        val checked = state.copy(
            nameError = uiText(R.string.error_circle_name).takeIf { problem == Problem.NO_NAME },
            amountError = (amount as? MoneyParser.Result.Error)?.toUiText(decimals)
                ?: uiText(R.string.error_circle_half).takeIf { problem == Problem.NOT_TO_BE_HALVED },
            currencyError = uiText(R.string.error_currency_required).takeIf { currency == null },
            roundsError = when {
                problem == Problem.WRONG_ROUNDS ->
                    uiText(R.string.error_circle_rounds, CircleBook.ROUNDS.first.toString(), CircleBook.ROUNDS.last.toString())
                rounds < fewest -> uiText(R.string.error_circle_rounds_handed, fewest.toString())
                rounds < lastPaid -> uiText(R.string.error_circle_rounds_paid, lastPaid.toString())
                else -> null
            },
            sharesError = when (problem) {
                Problem.NO_SHARE -> uiText(R.string.error_circle_no_share)
                Problem.UNNAMED_MEMBER -> uiText(R.string.error_circle_unnamed)
                Problem.TOO_MANY_SHARES -> uiText(R.string.error_circle_too_many)
                Problem.PLACE_TAKEN, Problem.WRONG_PLACE -> uiText(R.string.error_circle_place)
                else -> null
            },
            newCurrency = newCurrency ?: state.newCurrency
        )
        if (checked.hasErrors || problem != null) {
            _uiState.value = checked
            return
        }
        _uiState.value = checked.copy(isSaving = true)
        viewModelScope.launch {
            resultOf {
                // It stays in the app even when the circle cannot be saved: then it can be chosen again
                newCurrency?.let { addCurrency(it.toCurrency(now)).getOrThrow() }
                if (before == null) {
                    useCase.create(circle, members, upToDate = state.hasPast && state.isUpToDate, today = state.today).getOrThrow()
                } else {
                    useCase.edit(circle, members).getOrThrow()
                }
            }.fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, savedId = id) } },
                onFailure = { e ->
                    Log.w(TAG, "Saving a circle failed", e)
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.circle_save_failed)) }
                }
            )
        }
    }

    private companion object {
        const val TAG = "CircleFormViewModel"
        const val ROUNDS_DIGITS = 3
    }
}

data class CircleFormUiState(
    val isEditMode: Boolean = false,
    val name: String = "",
    /** What a whole share pays in each round, as plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    /** The everyday wallets in all currencies. */
    val wallets: List<Wallet> = emptyList(),
    val wallet: Wallet? = null,
    val currencies: List<Currency> = emptyList(),
    /** Only asked for without a wallet, which has a currency of its own. */
    val currencyCode: String? = null,
    /** Set when the chosen currency is not in the app yet. It is added together with the circle. */
    val newCurrency: NewCurrency? = null,
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    /** A number as in LocalDays, and so is [today]. */
    val startDay: Long = 0L,
    val today: Long = 0L,
    val rounds: String = "",
    val isOrganiser: Boolean = false,
    /** What was before today is paid and handed over already. */
    val isUpToDate: Boolean = true,
    val note: String = "",
    val shares: List<FormShare> = emptyList(),
    /** Something was paid already, so the amount, the currency and how often it is paid stay. */
    val isMoneyLocked: Boolean = false,
    /** The shares with a payment. They can't be removed or halved. */
    val lockedShares: Set<String> = emptySet(),
    /** The turns whose money was handed over. */
    val handedOver: Set<Int> = emptySet(),
    val nameError: UiText? = null,
    val amountError: UiText? = null,
    val currencyError: UiText? = null,
    val roundsError: UiText? = null,
    val sharesError: UiText? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    /** The id of the circle once it is saved: the screen should close. */
    val savedId: String? = null,
    val loadError: UiText? = null,
    val message: UiText? = null
) {
    val currency: Currency?
        get() = currencies.firstOrNull { it.code == currencyCode } ?: newCurrency?.preview(others = currencies)
    val unit: MoneyUnit? get() = wallet?.unit ?: currency?.unit
    val defaultCurrencyCode: String? get() = currencies.firstOrNull { it.isDefault }?.code

    /** It has begun before today, so something may be paid already. */
    val hasPast: Boolean get() = !isEditMode && startDay < today

    /** As typed. 0 as long as it is not a number. */
    val roundCount: Int get() = rounds.toIntOrNull() ?: 0

    val hasErrors: Boolean
        get() = listOf(nameError, amountError, currencyError, roundsError, sharesError, newCurrency?.takeIf { wallet == null }?.rate?.error).any { it != null }

    /** The day of a turn as the form stands. */
    fun dayOf(place: Int): Long = SavingsCircle(
        id = "", name = "", currency = "", contribution = BigDecimal.ZERO, frequency = frequency, startDay = startDay, rounds = roundCount
    ).dayOf(place)

    /** The turns that [share] can have, its own among them: those with room for it that are not over. */
    fun placesFor(share: FormShare): List<Int> = (1..roundCount.coerceIn(0, CircleBook.ROUNDS.last)).filter { place ->
        place == share.place || place !in handedOver && takenHalves(place, except = share.id) + (if (share.isHalf) 1 else 2) <= 2
    }

    internal fun nextFreePlace(): Int? = (1..roundCount.coerceIn(0, CircleBook.ROUNDS.last)).firstOrNull { it !in handedOver && takenHalves(it) == 0 }

    private fun takenHalves(place: Int, except: String? = null): Int =
        shares.filter { it.place == place && it.id != except }.sumOf { if (it.isHalf) 1 else 2 }
}
