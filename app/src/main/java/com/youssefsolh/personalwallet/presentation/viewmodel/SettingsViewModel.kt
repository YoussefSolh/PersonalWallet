package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.BuildConfig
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
                _uiState.value = _uiState.value.copy(lastBackupTimestamp = timestamp)
            }
        }
        viewModelScope.launch {
            userPreferences.themeMode.collect { _uiState.value = _uiState.value.copy(themeMode = it) }
        }
        viewModelScope.launch {
            userPreferences.appLockEnabled.collect { _uiState.value = _uiState.value.copy(appLockEnabled = it) }
        }
        viewModelScope.launch {
            currencyRepository.getDefaultCurrency().collect { currency ->
                _uiState.value = _uiState.value.copy(defaultCurrency = currency?.code ?: "")
            }
        }
        viewModelScope.launch {
            val user = runCatching { authRepository.getCurrentUser().first() ?: authRepository.restoreSession() }.getOrNull()
            _uiState.value = _uiState.value.copy(
                isGuest = user?.isGuest ?: true,
                accountEmail = user?.takeIf { !it.isGuest }?.email
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { userPreferences.setThemeMode(mode) }
    }

    /** Call only after the user has passed the device's lock prompt. */
    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setAppLockEnabled(enabled) }
    }

    fun createBackup() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBackingUp = true, errorMessage = null)
            backupDataUseCase().fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(isBackingUp = false, successMessage = "Backup created")
                    loadAvailableBackups()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isBackingUp = false,
                        errorMessage = error.message ?: "Backup failed"
                    )
                }
            )
        }
    }

    fun loadAvailableBackups() {
        if (_uiState.value.isGuest) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingBackups = true, errorMessage = null)
            backupRepository.listDriveBackups().fold(
                onSuccess = { backups ->
                    _uiState.value = _uiState.value.copy(isLoadingBackups = false, availableBackups = backups)
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingBackups = false,
                        errorMessage = error.message ?: "Failed to load backups"
                    )
                }
            )
        }
    }

    fun restoreBackup(fileId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRestoring = true, errorMessage = null)
            restoreDataUseCase(fileId).fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(isRestoring = false, successMessage = "Data restored")
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isRestoring = false,
                        errorMessage = error.message ?: "Restore failed"
                    )
                }
            )
        }
    }

    fun deleteBackup(fileId: String) {
        viewModelScope.launch {
            backupRepository.deleteDriveBackup(fileId).fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        availableBackups = _uiState.value.availableBackups?.filterNot { it.id == fileId },
                        successMessage = "Backup deleted"
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(errorMessage = error.message ?: "Couldn't delete the backup")
                }
            )
        }
    }

    fun signOut(onSuccess: () -> Unit) {
        viewModelScope.launch {
            signOutUseCase().onSuccess { onSuccess() }
        }
    }

    fun deleteAllData(alsoDeleteDriveBackups: Boolean, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isDeletingData = true, errorMessage = null)
            deleteAllUserDataUseCase(alsoDeleteDriveBackups).fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(isDeletingData = false)
                    onDeleted()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isDeletingData = false,
                        errorMessage = error.message ?: "Couldn't delete your data"
                    )
                }
            )
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(successMessage = null, errorMessage = null)
    }
}

data class SettingsUiState(
    val lastBackupTimestamp: Long? = null,
    val isBackingUp: Boolean = false,
    val isRestoring: Boolean = false,
    val isLoadingBackups: Boolean = false,
    val isDeletingData: Boolean = false,
    val availableBackups: List<DriveBackupInfo>? = null,
    val appLockEnabled: Boolean = false,
    val defaultCurrency: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isGuest: Boolean = true,
    val accountEmail: String? = null,
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val successMessage: String? = null,
    val errorMessage: String? = null
)
