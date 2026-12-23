package com.youssefsolh.personalwallet.presentation.viewmodel

import com.youssefsolh.personalwallet.domain.usecase.RateUpdateRule
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.data.local.UserPreferences
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface StartupState {
    data object Loading : StartupState

    /** The database is open. [signedIn] decides whether the app starts on Home or on the sign-in screen. */
    data class Ready(val signedIn: Boolean) : StartupState

    /** The database could not be opened. The reason is logged; the screen shows a fixed explanation. */
    data object Failed : StartupState
}

/**
 * Opens the encrypted database (key derivation and migrations) off the main thread
 * and restores the previous session before the first screen is shown.
 */
@HiltViewModel
class StartupViewModel @Inject constructor(
    private val database: Lazy<WalletDatabase>,
    private val authRepository: AuthRepository,
    private val addDueTransactionsUseCase: AddDueTransactionsUseCase,
    private val backupRepository: BackupRepository,
    private val updateExchangeRatesUseCase: UpdateExchangeRatesUseCase,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _state = MutableStateFlow<StartupState>(StartupState.Loading)
    val state: StateFlow<StartupState> = _state.asStateFlow()

    /** Counts how often the app came to the front. */
    private val shown = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            state.first { it is StartupState.Ready }
            combine(authRepository.getCurrentUser(), shown) { user, count -> user?.id to count }
                .collectLatest { (userId, _) -> if (userId != null) runChores() }
        }
        viewModelScope.launch {
            _state.value = try {
                withContext(Dispatchers.IO) {
                    // Providing the database opens it, runs migrations, and records any recovery.
                    database.get()
                }
                val user = authRepository.restoreSession()
                StartupState.Ready(signedIn = user != null)
            } catch (e: Exception) {
                Log.e(TAG, "Startup failed", e)
                StartupState.Failed
            }
        }
    }

    /**
     * Small chores for whoever is signed in, each time the app comes to the front and
     * right after signing in: adding recurring transactions that are due, dropping
     * data that a restore replaced long ago, and, if the user wants it, the daily rates. A failure is logged and tried again next time.
     */
    private suspend fun runChores() {
        val now = System.currentTimeMillis()
        addDueTransactionsUseCase(now).onFailure { Log.w(TAG, "Adding recurring transactions failed", it) }
        resultOf { backupRepository.deleteExpiredReplacedData(now) }
            .onFailure { Log.w(TAG, "Deleting replaced data failed", it) }
        // Last, because it can take as long as the network does
        resultOf {
            if (RateUpdateRule.isDue(userPreferences.autoRates.first(), userPreferences.ratesUpdatedAt.first(), now)) {
                updateExchangeRatesUseCase(now).getOrThrow()
                userPreferences.setRatesUpdatedAt(now)
            }
        }.onFailure { Log.w(TAG, "Updating exchange rates failed", it) }
    }

    fun onAppShown() {
        shown.update { it + 1 }
    }

    private companion object {
        const val TAG = "StartupViewModel"
    }
}
