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
import com.youssefsolh.personalwallet.presentation.planning.rememberNotificationPermission
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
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

    private val _isToAsk = MutableStateFlow(false)
    val isToAsk: StateFlow<Boolean> = _isToAsk.asStateFlow()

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
        _isToAsk.value = true
    }

    fun onAsked() {
        _isToAsk.value = false
    }
}

/**
 * Belongs into the frame of the app, because the form is closed by the time it asks. While a tour is running it does
 * not ask ([mayAsk]), and not at all of somebody who has just said there that no reminder [isWanted].
 */
@Composable
fun FirstDueDayQuestion(mayAsk: Boolean, isWanted: Boolean, viewModel: FirstDueDayViewModel = hiltViewModel()) {
    val isToAsk by viewModel.isToAsk.collectAsStateWithLifecycle()
    val askPermission = rememberNotificationPermission { }
    LaunchedEffect(isToAsk, mayAsk) {
        if (!isToAsk || !mayAsk) return@LaunchedEffect
        viewModel.onAsked()
        if (isWanted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askPermission()
    }
}
