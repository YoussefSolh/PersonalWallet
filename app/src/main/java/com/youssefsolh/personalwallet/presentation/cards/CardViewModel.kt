package com.youssefsolh.personalwallet.presentation.cards

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.CardOverview
import com.youssefsolh.personalwallet.domain.usecase.CardPurchase
import com.youssefsolh.personalwallet.domain.usecase.InstalmentsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the page of a wallet shows on top when the wallet is a credit card. */
@HiltViewModel
class CardViewModel @Inject constructor(
    private val observeCard: ObserveCardUseCase,
    private val instalments: InstalmentsUseCase,
    private val savedEntries: SavedEntries
) : ViewModel() {

    private val _card = MutableStateFlow<CardOverview?>(null)

    /** Null until it has been read, and for a wallet that is no card. */
    val card: StateFlow<CardOverview?> = _card.asStateFlow()

    /** The card, and how often its page was shown. */
    private val shown = MutableStateFlow<Pair<String, Int>?>(null)
    private var isPaying = false

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    init {
        observe()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observe() {
        viewModelScope.launch {
            shown.filterNotNull().flatMapLatest { (cardId, _) ->
                flow { emitAll(observeCard(cardId, now)) }.catch { e ->
                    // The page still has the balance and the transactions
                    Log.w(TAG, "Reading the bills of a card failed", e)
                    emit(null)
                }
            }.collect { _card.value = it }
        }
    }

    /** The page came to the front. Since the last time a new day may have begun, and with it another bill. */
    fun onShown(cardId: String) = shown.update { cardId to (it?.second ?: 0) + 1 }

    /** Pays all that is still to come of a purchase in instalments. */
    fun payOff(purchase: CardPurchase) {
        // One at a time: a second tap comes before the first has counted
        if (isPaying) return
        isPaying = true
        viewModelScope.launch {
            instalments.payOff(purchase.rule.id, now()).fold(
                onSuccess = { paid ->
                    if (paid != null) {
                        savedEntries.announce(
                            uiText(R.string.card_paid_off, ruleName(purchase.rule, purchase.category, toWallet = null)),
                            // It outlives this page, so it keeps to what does as well
                            undoOf(instalments) { undoPayOff(paid, System.currentTimeMillis()) }
                        )
                    }
                },
                onFailure = { e ->
                    Log.w(TAG, "Paying off instalments failed", e)
                    savedEntries.announce(e.toUiText(R.string.transaction_save_failed))
                }
            )
            isPaying = false
        }
    }

    private companion object {
        const val TAG = "CardViewModel"
    }
}

private fun undoOf(instalments: InstalmentsUseCase, act: suspend InstalmentsUseCase.() -> Result<Unit>) =
    Undo { instalments.act().isSuccess }
