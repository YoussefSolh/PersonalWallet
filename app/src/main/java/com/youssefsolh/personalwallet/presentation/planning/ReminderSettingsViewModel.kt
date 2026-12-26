package com.youssefsolh.personalwallet.presentation.planning

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.reminders.ReminderKind
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.domain.circles.HasCirclesUseCase
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the user wants to be reminded of, and whether the phone lets that through. */
@HiltViewModel
class ReminderSettingsViewModel @Inject constructor(
    private val store: ReminderStore,
    private val planner: ReminderPlanner,
    private val notifier: ReminderNotifier,
    userPreferences: UserPreferences,
    hasCircles: HasCirclesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReminderSettingsUiState())
    val uiState: StateFlow<ReminderSettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { store.settings.collect { settings -> _uiState.update { it.copy(settings = settings) } } }
        viewModelScope.launch {
            userPreferences.appLockEnabled.collect { isOn -> _uiState.update { it.copy(isAppLockOn = isOn) } }
        }
        viewModelScope.launch {
            // Only a word in the text of a switch
            resultOf { hasCircles().collect { has -> _uiState.update { it.copy(hasCircles = has) } } }
                .onFailure { Log.w("ReminderSettings", "Looking for savings circles failed", it) }
        }
    }

    /** Looks at the phone's settings, which may have been changed since. The screen calls it each time it comes to the front. */
    fun checkPhone() = _uiState.update {
        val isAllowed = notifier.isAllowed()
        it.copy(
            isBlocked = !isAllowed,
            blockedKinds = if (isAllowed) notifier.blockedKinds() else emptySet(),
            wasRefused = it.wasRefused && !isAllowed
        )
    }

    /**
     * The answer to the question that came with switching on [kind], or with the button that asks
     * again when it is null. Without the permission the switch goes back to off: it would promise
     * something that can not happen.
     */
    fun onPermissionAnswered(kind: ReminderKind?, isAllowed: Boolean) {
        _uiState.update { it.copy(wasRefused = !isAllowed) }
        checkPhone()
        if (kind != null) setEnabled(kind, isAllowed)
    }

    fun setEnabled(kind: ReminderKind, isOn: Boolean) = change {
        when (kind) {
            ReminderKind.BILLS -> it.copy(bills = isOn)
            ReminderKind.DEBTS -> it.copy(debts = isOn)
            ReminderKind.CARDS, ReminderKind.CARDS_QUIET, ReminderKind.CARDS_URGENT -> it.copy(card = it.card.copy(isOn = isOn))
            ReminderKind.LOW_BALANCE -> it.copy(lowBalance = isOn)
            ReminderKind.RUNS_SHORT -> it.copy(runsShort = isOn)
            ReminderKind.ADDED -> it.copy(added = isOn)
            ReminderKind.EVENING -> it.copy(evening = isOn)
        }
    }

    /** Shows a notification of the kind that is chosen for the bills of cards. */
    fun sendTest() {
        val kind = _uiState.value.settings?.card?.kind ?: return
        if (!notifier.showTest(kind)) _uiState.update { it.copy(message = uiText(R.string.plan_test_failed)) }
    }

    fun setDaysBefore(days: Int) = change { it.copy(daysBefore = days) }

    fun setMorningTime(minuteOfDay: Int) = change { it.copy(morningTime = minuteOfDay) }

    fun setEveningTime(minuteOfDay: Int) = change { it.copy(eveningTime = minuteOfDay) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private fun change(change: (ReminderSettings) -> ReminderSettings) {
        viewModelScope.launch {
            resultOf {
                store.update(change)
                planner.plan()
            }.onFailure { e ->
                Log.w("ReminderSettings", "Saving the reminders failed", e)
                _uiState.update { it.copy(message = e.toUiText(R.string.reminders_save_failed)) }
            }
        }
    }
}

data class ReminderSettingsUiState(
    /** Null until they have been read. */
    val settings: ReminderSettings? = null,
    /** The phone shows no notifications of this app at all. */
    val isBlocked: Boolean = false,
    val blockedKinds: Set<ReminderKind> = emptySet(),
    /** The user has just said no, so it is explained what that means. */
    val wasRefused: Boolean = false,
    val isAppLockOn: Boolean = false,
    /** The switch for bills is for savings groups too. */
    val hasCircles: Boolean = false,
    val message: UiText? = null
)

/** Whether this kind is switched on in the app. */
fun ReminderSettings.isOn(kind: ReminderKind): Boolean = when (kind) {
    ReminderKind.BILLS -> bills
    ReminderKind.DEBTS -> debts
    ReminderKind.CARDS, ReminderKind.CARDS_QUIET, ReminderKind.CARDS_URGENT -> card.isOn
    ReminderKind.LOW_BALANCE -> lowBalance
    ReminderKind.RUNS_SHORT -> runsShort
    ReminderKind.ADDED -> added
    ReminderKind.EVENING -> evening
}
