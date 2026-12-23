package com.youssefsolh.personalwallet.presentation.viewmodel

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
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow<StartupState>(StartupState.Loading)
    val state: StateFlow<StartupState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = try {
                withContext(Dispatchers.IO) {
                    // Providing the database opens it, runs migrations, and records any recovery.
                    database.get()
                }
                val user = authRepository.restoreSession()
                StartupState.Ready(signedIn = user != null)
            } catch (e: Exception) {
                Log.e("StartupViewModel", "Startup failed", e)
                StartupState.Failed
            }
        }
    }
}
