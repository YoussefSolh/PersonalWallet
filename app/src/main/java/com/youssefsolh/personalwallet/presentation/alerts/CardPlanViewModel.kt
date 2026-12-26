package com.youssefsolh.personalwallet.presentation.alerts

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderKind
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.SetCardPlanUseCase
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/** When and how the user is reminded of the bills of one card, or of all. Every change counts at once. */
@HiltViewModel
class CardPlanViewModel @Inject constructor(
    private val store: ReminderStore,
    private val setCardPlan: SetCardPlanUseCase,
    private val walletRepository: WalletRepository,
    private val notifier: ReminderNotifier
) : ViewModel() {

    private val _uiState = MutableStateFlow(CardPlanUiState())
    val uiState: StateFlow<CardPlanUiState> = _uiState.asStateFlow()

    private var cardId: String? = null
    private var started = false

    /** One change after the other, so that each begins with what the one before has left. */
    private val writing = Mutex()

    /** Safe to call again. */
    fun start(cardId: String?) {
        if (started) return
        started = true
        this.cardId = cardId
        viewModelScope.launch {
            flow {
                emitAll(
                    combine(store.settings, walletRepository.getAllWallets()) { settings, wallets ->
                        val cards = wallets.filter { it.isCard }
                        val card = cards.firstOrNull { it.id == cardId }
                        val own = CardReminderPlan.from(card?.cardReminders)
                        Loaded(
                            plan = own ?: settings.card,
                            card = card,
                            isOwn = own != null,
                            cardsWithOwn = cards.mapNotNull { each -> CardReminderPlan.from(each.cardReminders)?.let { each to it } }
                        )
                    }
                )
            }.catch { e ->
                Log.w(TAG, "Loading the reminders of a card failed", e)
                _uiState.update { it.copy(message = e.toUiText(R.string.wallet_load_failed)) }
            }.collect { loaded ->
                _uiState.update { it.copy(plan = loaded.plan, card = loaded.card, isOwn = loaded.isOwn, cardsWithOwn = loaded.cardsWithOwn) }
                checkPhone()
            }
        }
    }

    /** Looks at the phone's settings, which may have been changed since. The screen calls it each time it comes to the front. */
    fun checkPhone() = _uiState.update {
        val isAllowed = notifier.isAllowed()
        val blocked = if (isAllowed) notifier.blockedKinds() else emptySet()
        val group = it.plan?.kind?.let(ReminderKind::forCard)
        it.copy(isAllowed = isAllowed, silenced = ReminderKind.CARDS.takeIf { kind -> kind in blocked } ?: group?.takeIf { kind -> kind in blocked })
    }

    fun change(change: (CardReminderPlan) -> CardReminderPlan) = write {
        val id = cardId
        if (id == null) {
            store.update { it.copy(card = change(it.card)) }
        } else {
            val general = store.settings.first().card
            setCardPlan(id) { own -> change(own ?: general) }.getOrThrow()
        }
    }

    /** Whether the card has settings of its own, which begin as a copy of those for all cards. */
    fun setOwn(isOwn: Boolean) {
        val id = cardId ?: return
        write {
            val general = store.settings.first().card
            setCardPlan(id) { own -> if (isOwn) own ?: general else null }.getOrThrow()
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private fun write(act: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { writing.withLock { act() } }.onFailure { e ->
                Log.w(TAG, "Saving the reminders of a card failed", e)
                _uiState.update { it.copy(message = e.toUiText(R.string.reminders_save_failed)) }
            }
        }
    }

    private class Loaded(
        val plan: CardReminderPlan,
        val card: Wallet?,
        val isOwn: Boolean,
        val cardsWithOwn: List<Pair<Wallet, CardReminderPlan>>
    )

    private companion object {
        const val TAG = "CardPlanViewModel"
    }
}

data class CardPlanUiState(
    /** What holds for the card, or for all cards. Null until it has been read. */
    val plan: CardReminderPlan? = null,
    /** Null on the page for all cards. */
    val card: Wallet? = null,
    val isOwn: Boolean = false,
    val cardsWithOwn: List<Pair<Wallet, CardReminderPlan>> = emptyList(),
    /** Whether the phone lets the app show notifications at all. */
    val isAllowed: Boolean = true,
    /** The group of notifications that was silenced in the phone's settings, so that nothing comes. */
    val silenced: ReminderKind? = null,
    val message: UiText? = null
) {
    val isNotified: Boolean get() = plan != null && plan.isOn && plan.kind != AlertKind.IN_APP
}
