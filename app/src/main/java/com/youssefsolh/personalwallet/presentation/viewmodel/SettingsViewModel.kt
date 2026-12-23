package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.BackupDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.SignOutUseCase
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

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val backupDataUseCase: BackupDataUseCase,
    private val restoreDataUseCase: RestoreDataUseCase,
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

    fun createBackup() {
        if (_uiState.value.isBusyWithBackups) return
        _uiState.update { it.copy(isBackingUp = true, message = null) }
        viewModelScope.launch {
            backupDataUseCase().fold(
                onSuccess = {
                    _uiState.update { it.copy(isBackingUp = false, message = uiText(R.string.backup_created)) }
                    loadAvailableBackups()
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isBackingUp = false, message = e.toUiText(R.string.backup_failed)) }
                }
            )
        }
    }

    fun loadAvailableBackups() {
        val state = _uiState.value
        if (state.isGuest || state.isLoadingBackups) return
        _uiState.update { it.copy(isLoadingBackups = true, backupsError = null) }
        viewModelScope.launch {
            backupRepository.listDriveBackups().fold(
                onSuccess = { backups ->
                    _uiState.update {
                        it.copy(
                            isLoadingBackups = false,
                            availableBackups = backups.sortedByDescending { backup -> backup.timestamp }
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(isLoadingBackups = false, backupsError = e.toUiText(R.string.backup_list_failed))
                    }
                }
            )
        }
    }

    fun restoreBackup(fileId: String) {
        if (_uiState.value.isBusyWithBackups) return
        _uiState.update { it.copy(isRestoring = true, message = null) }
        viewModelScope.launch {
            val message = restoreDataUseCase(fileId).fold(
                onSuccess = { uiText(R.string.restore_done) },
                onFailure = { e -> e.toUiText(R.string.restore_failed) }
            )
            _uiState.update { it.copy(isRestoring = false, message = message) }
        }
    }

    fun deleteBackup(fileId: String) {
        if (_uiState.value.isBusyWithBackups) return
        _uiState.update { it.copy(isDeletingBackup = true, message = null) }
        viewModelScope.launch {
            backupRepository.deleteDriveBackup(fileId).fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            isDeletingBackup = false,
                            availableBackups = state.availableBackups.filterNot { it.id == fileId },
                            message = uiText(R.string.backup_deleted)
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(isDeletingBackup = false, message = e.toUiText(R.string.backup_delete_failed))
                    }
                }
            )
        }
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
    val isBackingUp: Boolean = false,
    val isRestoring: Boolean = false,
    val isDeletingBackup: Boolean = false,
    val isLoadingBackups: Boolean = false,
    val isDeletingData: Boolean = false,
    /** The backups on Google Drive, newest first. */
    val availableBackups: List<DriveBackupInfo> = emptyList(),
    /** Why the backups could not be listed. */
    val backupsError: UiText? = null,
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
) {
    /** One backup job at a time: restoring while a backup is being made would mix the two. */
    val isBusyWithBackups: Boolean get() = isBackingUp || isRestoring || isDeletingBackup
}
