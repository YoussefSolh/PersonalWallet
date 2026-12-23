package com.youssefsolh.personalwallet.presentation.viewmodel

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.SignOutUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
    private val signOutUseCase: SignOutUseCase,
    private val deleteAllUserDataUseCase: DeleteAllUserDataUseCase,
    private val authRepository: AuthRepository,
    private val currencyRepository: CurrencyRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            backupRepository.observeLastBackupTimestamp().collect { timestamp ->
                _uiState.update { it.copy(lastBackupTimestamp = timestamp) }
            }
        }
        viewModelScope.launch {
            userPreferences.themeMode.collect { mode -> _uiState.update { it.copy(themeMode = mode) } }
        }
        viewModelScope.launch {
            authRepository.getCurrentUser().map { it?.id }.distinctUntilChanged().collectLatest { userId ->
                if (userId == null) return@collectLatest
                userPreferences.autoBackup(userId).collect { settings ->
                    _uiState.update { it.copy(autoBackupFailed = settings.lastFailed) }
                }
            }
        }
        viewModelScope.launch {
            userPreferences.appLockEnabled.collect { enabled -> _uiState.update { it.copy(appLockEnabled = enabled) } }
        }
        viewModelScope.launch {
            currencyRepository.getDefaultCurrency().collect { currency ->
                _uiState.update { it.copy(defaultCurrency = currency?.code) }
            }
        }
        viewModelScope.launch {
            authRepository.getCurrentUser().collect { user ->
                // Null only while signing out; keep showing the account until the screen closes
                if (user != null) {
                    _uiState.update {
                        it.copy(isGuest = user.isGuest, accountEmail = if (user.isGuest) null else user.email)
                    }
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { userPreferences.setThemeMode(mode) }
    }

    /** Call only after the user has passed the device's lock prompt. */
    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setAppLockEnabled(enabled) }
    }

    /** [message] is the system's own explanation of why its unlock prompt failed. */
    fun onLockPromptFailed(message: String) {
        _uiState.update { it.copy(message = UiText.Plain(message)) }
    }

    fun signOut() {
        if (_uiState.value.isSignedOut) return
        viewModelScope.launch {
            signOutUseCase().fold(
                onSuccess = { _uiState.update { it.copy(isSignedOut = true) } },
                onFailure = { e -> _uiState.update { it.copy(message = e.toUiText(R.string.sign_out_failed)) } }
            )
        }
    }

    fun deleteAllData(alsoDeleteDriveBackups: Boolean) {
        val state = _uiState.value
        if (state.isDeletingData || state.isSignedOut) return
        _uiState.update { it.copy(isDeletingData = true, message = null) }
        viewModelScope.launch {
            deleteAllUserDataUseCase(alsoDeleteDriveBackups).fold(
                onSuccess = { _uiState.update { it.copy(isDeletingData = false, isSignedOut = true) } },
                onFailure = { e ->
                    _uiState.update { it.copy(isDeletingData = false, message = e.toUiText(R.string.delete_data_failed)) }
                }
            )
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}

data class SettingsUiState(
    val lastBackupTimestamp: Long? = null,
    /** The last automatic backup did not work. */
    val autoBackupFailed: Boolean = false,
    val isDeletingData: Boolean = false,
    val appLockEnabled: Boolean = false,
    val defaultCurrency: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isGuest: Boolean = true,
    val accountEmail: String? = null,
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    /** The session has ended and the screen should close. */
    val isSignedOut: Boolean = false,
    val message: UiText? = null
)
