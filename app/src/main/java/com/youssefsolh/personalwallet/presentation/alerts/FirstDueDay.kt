package com.youssefsolh.personalwallet.presentation.alerts

import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.planning.rememberNotificationPermission
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Notices when the user has entered the first due day of a credit card. Only then it is clear what notifications are good
 * for, so that is the moment to ask for them, and not the first start.
 */
@HiltViewModel
class FirstDueDayViewModel @Inject constructor(
    private val walletRepository: WalletRepository,
    private val settings: ReminderStore,
    private val alerts: AlertStore,
    private val notifier: ReminderNotifier,
    @Background private val background: CoroutineDispatcher
) : ViewModel() {

    /** Kept on the phone: the moment to ask may only come when the app is opened the next time. */
    val isToAsk: StateFlow<Boolean> = alerts.isToAsk
        .catch { e -> Log.w("FirstDueDay", "Looking whether to ask failed", e) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        // It starts together with the app and may be the first to ask for the owner of the data, which is stored then. A
        // change of the settings is made where it was asked for, and must not wait for the main thread
        viewModelScope.launch(background) {
            // Null until it is known how it was when the app was opened: that is no reason to ask
            var hadOne: Boolean? = null
            flow { emitAll(walletRepository.getAllWallets()) }
                .map { wallets -> wallets.any { it.isCard && it.statementDay != null && it.dueDay != null } }
                .distinctUntilChanged()
                .catch { e -> Log.w("FirstDueDay", "Looking for a due day failed", e) }
                .collect { hasOne ->
                    if (hadOne == false && hasOne) ask()
                    hadOne = hasOne
                }
        }
    }

    private suspend fun ask() {
        val plan = settings.settings.first().card
        if (!plan.isOn || plan.kind == AlertKind.IN_APP || notifier.isAllowed() || alerts.wasAsked()) return
        alerts.setAsked()
    }

    /** As it is right now. The user may have said no a moment ago. */
    suspend fun isStillToAsk(): Boolean = alerts.isToAsk.first()

    fun onAsked() {
        viewModelScope.launch { resultOf { alerts.setAsked() }.onFailure { Log.w("FirstDueDay", "Remembering it failed", it) } }
    }
}

/**
 * Belongs into the frame of the app, because the form is closed by the time it asks. While a tour is running it waits
 * ([mayAsk]). Whoever says there that no reminder is wanted has answered it.
 */
@Composable
fun FirstDueDayQuestion(mayAsk: Boolean, viewModel: FirstDueDayViewModel = hiltViewModel()) {
    val isToAsk by viewModel.isToAsk.collectAsStateWithLifecycle()
    val askPermission = rememberNotificationPermission { }
    LaunchedEffect(isToAsk, mayAsk) {
        if (!isToAsk || !mayAsk || !viewModel.isStillToAsk()) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askPermission()
        viewModel.onAsked()
    }
}
