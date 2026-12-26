package com.youssefsolh.personalwallet.presentation.subscriptions

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.subscriptions.ChangeSubscriptionUseCase
import com.youssefsolh.personalwallet.domain.subscriptions.ObserveSubscriptionsUseCase
import com.youssefsolh.personalwallet.domain.subscriptions.Subscription
import com.youssefsolh.personalwallet.domain.subscriptions.SubscriptionHints
import com.youssefsolh.personalwallet.domain.subscriptions.Subscriptions
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The subscriptions, for their page and for the line in the Planning tab. */
@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    observeSubscriptions: ObserveSubscriptionsUseCase,
    private val change: ChangeSubscriptionUseCase,
    private val hints: SubscriptionHints,
    private val recurringRepository: RecurringTransactionRepository,
    private val savedEntries: SavedEntries,
    @Background background: CoroutineDispatcher
) : ViewModel() {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private val tries = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<SubscriptionsUiState> = tries.flatMapLatest {
        observeSubscriptions { now() }
            .map { SubscriptionsUiState(subscriptions = it) }
            .catch { e ->
                Log.w(TAG, "Loading the subscriptions failed", e)
                emit(SubscriptionsUiState(loadError = e.toUiText(R.string.subs_load_failed)))
            }
    }.flowOn(background).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), SubscriptionsUiState())

    fun retry() = tries.update { it + 1 }

    fun accept(subscription: Subscription) =
        change(uiText(R.string.subs_marked, subscription.name)) { change.mark(subscription.rule.id, now()) }

    fun decline(subscription: Subscription) {
        val id = subscription.rule.id
        val hints = hints
        write {
            hints.decline(id, recurringRepository.getAll().first().map { it.id }.toSet())
            savedEntries.announce(uiText(R.string.subs_declined, subscription.name), Undo { hints.undoDecline(id); true })
        }
    }

    fun end(subscription: Subscription) = change(uiText(R.string.subs_ended, subscription.name)) { change.end(subscription.rule.id, now()) }

    fun usePrice(subscription: Subscription) {
        val price = subscription.otherPrice ?: return
        val unit = subscription.wallet?.unit ?: return
        change(uiText(R.string.subs_new_price, UiText.Money(price.amount, unit))) { change.usePrice(subscription.rule.id, price, now()) }
    }

    private fun change(done: UiText, act: suspend () -> Result<ChangeSubscriptionUseCase.Change>) {
        val change = change
        write {
            val changed = act().getOrThrow()
            savedEntries.announce(done, Undo { change.undo(changed).getOrDefault(false) })
        }
    }

    private fun write(act: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { act() }.onFailure { e ->
                Log.w(TAG, "Changing a subscription failed", e)
                savedEntries.announce(e.toUiText(R.string.subs_change_failed))
            }
        }
    }

    private companion object {
        const val TAG = "SubscriptionsViewModel"
        const val STOP_AFTER_MS = 5_000L
    }
}

internal val Subscription.name: UiText get() = ruleName(rule, category, null)

data class SubscriptionsUiState(
    /** Null until they have been read, and when that failed. */
    val subscriptions: Subscriptions? = null,
    val loadError: UiText? = null
)
