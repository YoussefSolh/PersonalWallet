package com.youssefsolh.personalwallet.presentation.alerts

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.shortfall.ObserveShortfallsUseCase
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallOutlook
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.usecase.Alerts
import com.youssefsolh.personalwallet.domain.usecase.ObserveAlertsUseCase
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Everything the app has to tell, for the bell on Home and for the page behind it. */
@HiltViewModel
class AlertsViewModel @Inject constructor(
    private val observeAlerts: ObserveAlertsUseCase,
    private val store: AlertStore,
    private val walletRepository: WalletRepository,
    private val notifier: ReminderNotifier,
    private val observeShortfalls: ObserveShortfallsUseCase,
    private val savedEntries: SavedEntries,
    @Background private val background: CoroutineDispatcher,
    private val firstContent: FirstContent,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AlertsUiState())
    val uiState: StateFlow<AlertsUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private val asked = MutableStateFlow(0)
    private var wasShown = false

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observe(isUrgent: Boolean) {
        viewModelScope.launch {
            if (!isUrgent) firstContent.await()
            asked.flatMapLatest { loaded(isPage = isUrgent) }.flowOn(background).collect { (loaded, alerts) ->
                // While it looks again, what is on the screen stays there
                if (loaded.isLoading && !_uiState.value.isLoading) return@collect
                _uiState.update { loaded.copy(isAllowed = it.isAllowed, newHere = it.newHere) }
                if (alerts?.isComplete == true) clearAway(alerts)
            }
        }
    }

    /** What was paid or cleared in the app is not to be found among the notifications of the phone either. */
    private fun clearAway(alerts: Alerts) {
        // Yesterday's list knows nothing of what the phone tells for the first time today
        if (alerts.day != LocalDays.number(now())) {
            asked.update { it + 1 }
            return
        }
        val subjects = alerts.list.map { it.subject }
        notifier.keepOnly(
            cardIds = subjects.filterIsInstance<Alert.Subject.CardBill>().map { it.bill.card.id }.toSet(),
            lowAccountIds = subjects.filterIsInstance<Alert.Subject.LowBalance>().map { it.account.id }.toSet(),
            shortIds = subjects.filterIsInstance<Alert.Subject.RunsShort>().map { it.shortfall.subject.id }.toSet(),
            trialIds = subjects.filterIsInstance<Alert.Subject.Trial>().map { it.rule.id }.toSet(),
            circleNewsIds = subjects.filterIsInstance<Alert.Subject.Circle>().map { it.news.idIn(it.book.circle.id) }.toSet()
        )
    }

    /** The bell says nothing about an empty list, so only the page has to know whether that is good news. */
    private fun loaded(isPage: Boolean): Flow<Pair<AlertsUiState, Alerts?>> = combine(
        observeAlerts(now) { e -> Log.w(TAG, "A part of the notifications failed", e) },
        flow { emitAll(walletRepository.getAllWallets()) }
    ) { alerts, wallets ->
        val isEmpty = alerts.list.isEmpty() && !alerts.isLoading
        val shown = AlertsUiState(
            alerts = alerts.list,
            cardsWithoutDays = wallets.filter { it.isCard && (it.statementDay == null || it.dueDay == null) },
            today = now(),
            isLoading = alerts.isLoading,
            hasFailed = !alerts.isLoading && !alerts.isComplete,
            outlook = if (isPage && isEmpty) observeShortfalls.outlook(now).first() else null
        )
        Pair<AlertsUiState, Alerts?>(shown, alerts)
    }.catch { e ->
        Log.w(TAG, "Loading the notifications failed", e)
        emit(AlertsUiState(today = now(), isLoading = false, hasFailed = true) to null)
    }

    /**
     * Looks, and looks again each time the screen comes to the front: a new day may have begun, or the phone's settings
     * were changed. The bell on Home is not urgent: it can wait until Home itself has everything.
     */
    fun onShown(isUrgent: Boolean = true) {
        if (wasShown) asked.update { it + 1 } else observe(isUrgent)
        wasShown = true
        _uiState.update { it.copy(isAllowed = notifier.isAllowed()) }
    }

    /** The user looks at the list. What was new stays marked until the page is left. */
    fun onSeen(alerts: List<Alert>) {
        val new = alerts.filter { it.isNew }.map { it.key }
        if (new.isEmpty()) return
        _uiState.update { it.copy(newHere = it.newHere + new) }
        write { store.markSeen(new) }
    }

    /** Whether to ask for the permission to notify, because the user has opened the page for the first time. */
    suspend fun mayAsk(): Boolean {
        if (notifier.isAllowed() || store.wasAsked()) return false
        store.setAsked()
        return true
    }

    fun clear(alerts: List<Alert>) {
        val keys = alerts.map { it.key }
        if (keys.isEmpty()) return
        write {
            store.clear(keys)
            val store = store
            savedEntries.announce(uiText(R.string.alerts_cleared), Undo { store.putBack(keys); true })
        }
    }

    fun remindTomorrow(alert: Alert) = write { putOff(listOf(alert)) }

    /** For the button in a notification while app lock is on. Once only, also when Android closes the app and the page comes back. */
    fun putOffCards() {
        if (savedState.get<Boolean>(PUT_OFF) == true) return
        savedState[PUT_OFF] = true
        write { putOff(observeAlerts(now).first { !it.isLoading }.list) }
    }

    private suspend fun putOff(alerts: List<Alert>) {
        val bills = alerts.mapNotNull { alert -> (alert.subject as? Alert.Subject.CardBill)?.let { alert.key to it.bill } }
        if (bills.isEmpty()) return
        store.putOff(bills.map { (_, bill) -> bill.key }, LocalDays.number(now()) + 1)
        store.clear(bills.map { (key, _) -> key })
        savedEntries.announce(uiText(R.string.alerts_put_off))
    }

    private fun write(act: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { act() }.onFailure { e ->
                Log.w(TAG, "Storing what was done with a notification failed", e)
                savedEntries.announce(uiText(R.string.reminders_save_failed))
            }
        }
    }

    private companion object {
        const val TAG = "AlertsViewModel"
        const val PUT_OFF = "put_off"
    }
}

data class AlertsUiState(
    val alerts: List<Alert> = emptyList(),
    /** Keys of those that were new when the page was opened. */
    val newHere: Set<String> = emptySet(),
    /** Credit cards the app can't remind of, because it does not know when their bills are due. */
    val cardsWithoutDays: List<Wallet> = emptyList(),
    /** Any moment of the current day. */
    val today: Long = 0L,
    /** Whether the phone lets the app show notifications. */
    val isAllowed: Boolean = true,
    val isLoading: Boolean = true,
    /** Some of it, or all, could not be read: an empty list does not mean that there is nothing. */
    val hasFailed: Boolean = false,
    /** For an empty list: whether there is nothing to look at, or something that no notification says. */
    val outlook: ShortfallOutlook? = null
) {
    val newCount: Int get() = alerts.count { it.isNew }
}
