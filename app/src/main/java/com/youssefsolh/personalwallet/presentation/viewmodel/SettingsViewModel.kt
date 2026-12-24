package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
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
    private val backupWatch: BackupWatch,
    private val backupFolder: BackupFolder,
    private val deleteAllUserDataUseCase: DeleteAllUserDataUseCase,
    private val driveAccount: DriveAccount,
    private val currencyRepository: CurrencyRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            backupWatch.health().collect { health -> _uiState.update { it.copy(lastBackupTimestamp = health.newest?.madeAt) } }
        }
        viewModelScope.launch {
            backupWatch.places().collect { places ->
                _uiState.update { it.copy(autoBackupFailed = places.any { place -> place.everyDays != null && place.hasFailed }) }
            }
        }
        viewModelScope.launch {
            backupFolder.chosen.collect { folder -> _uiState.update { it.copy(backupFolder = folder?.name) } }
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
            driveAccount.address.collect { address -> _uiState.update { it.copy(isDriveConnected = address != null) } }
        }
    }

    fun setThemeMode(mode: ThemeMode) = change { userPreferences.setThemeMode(mode) }

    /** Call only after the user has passed the device's lock prompt. */
    fun setAppLockEnabled(enabled: Boolean) = change { userPreferences.setAppLockEnabled(enabled) }

    /** A phone that is full can't take a new setting. */
    private fun change(setting: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf { setting() }.onFailure { e ->
                Log.w("Settings", "Saving a setting failed", e)
                _uiState.update { it.copy(message = e.toUiText(R.string.reminders_save_failed)) }
            }
        }
    }

    /** [message] is the system's own explanation of why its unlock prompt failed. */
    fun onLockPromptFailed(message: String) {
        _uiState.update { it.copy(message = UiText.Plain(message)) }
    }

    fun deleteAllData(alsoDeleteDriveBackups: Boolean) {
        val state = _uiState.value
        if (state.isDeletingData || state.deletion != null) return
        _uiState.update { it.copy(isDeletingData = true, message = null) }
        viewModelScope.launch {
            deleteAllUserDataUseCase(alsoDeleteDriveBackups).fold(
                onSuccess = { isComplete ->
                    val deletion = if (isComplete) DataDeletion.DONE else DataDeletion.DONE_BUT_PERMISSION_LEFT
                    _uiState.update { it.copy(isDeletingData = false, deletion = deletion) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isDeletingData = false, message = e.toUiText(R.string.delete_data_failed)) }
                }
            )
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}

/** How deleting all data ended, when it did. */
enum class DataDeletion {
    DONE,

    /** The backups in Google Drive are gone too, but Google could not be told that the app gives back its permission. */
    DONE_BUT_PERMISSION_LEFT
}

data class SettingsUiState(
    /** That of the newest one, wherever it is. */
    val lastBackupTimestamp: Long? = null,
    /** The last automatic backup did not work, in one of the places that they go to. */
    val autoBackupFailed: Boolean = false,
    /** The name of the folder that backups go to, or null when there is none. They stay when all data is deleted. */
    val backupFolder: String? = null,
    val isDeletingData: Boolean = false,
    val appLockEnabled: Boolean = false,
    val defaultCurrency: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isDriveConnected: Boolean = false,
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    /** Set when there is no data left. The app then starts from the beginning. */
    val deletion: DataDeletion? = null,
    val message: UiText? = null
)
