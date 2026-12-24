package com.youssefsolh.personalwallet.presentation.lockedcopy

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.domain.util.PasswordProblem
import com.youssefsolh.personalwallet.domain.util.PasswordRules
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

/**
 * Setting the password for backups, trying it, changing it, and turning the lock off. Passwords come as arrays, are
 * never part of the state, and are wiped as soon as they have been used.
 */
@HiltViewModel
class BackupLockViewModel @Inject constructor(private val lock: BackupLockControl) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupLockUiState())
    val uiState: StateFlow<BackupLockUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { lock.state.collect { state -> _uiState.update { it.copy(lock = state) } } }
    }

    /** The first password, or another one instead of the one there is. */
    fun choose(password: CharArray, again: CharArray) {
        val problem = PasswordRules.problemOf(password, again)
        again.fill(WIPED)
        if (problem != null) {
            password.fill(WIPED)
            _uiState.update { it.copy(problem = problem) }
            return
        }
        val isFirst = _uiState.value.lock == BackupLockState.OFF
        run(R.string.backup_password_save_failed, password) {
            lock.turnOn(password)
            _uiState.update {
                it.copy(
                    isChoosing = false,
                    problem = null,
                    wasRight = null,
                    saved = it.saved + 1,
                    message = uiText(if (isFirst) R.string.backup_password_turned_on else R.string.backup_password_changed)
                )
            }
        }
    }

    /** Whether the user still knows it. When the phone had lost the key, the right password also brings that back. */
    fun check(password: CharArray) = run(R.string.error_generic, password, isCheck = true) {
        val isRight = lock.confirm(password)
        _uiState.update { it.copy(wasRight = isRight) }
    }

    fun turnOff() = run(R.string.error_generic) {
        lock.turnOff()
        _uiState.update { it.copy(wasRight = null, message = uiText(R.string.backup_password_turned_off)) }
    }

    /** Opens the form for another password, or closes it. */
    fun setChoosing(isChoosing: Boolean) = _uiState.update { it.copy(isChoosing = isChoosing, problem = null, wasRight = null) }

    /** What the app has said about the last password goes as soon as the user types another. */
    fun onTyping() = _uiState.update { it.copy(problem = null, wasRight = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private fun run(
        @StringRes failure: Int,
        password: CharArray = CharArray(0),
        isCheck: Boolean = false,
        work: suspend () -> Unit
    ) {
        if (_uiState.value.isBusy) return password.fill(WIPED)
        _uiState.update { it.copy(isBusy = true, isChecking = isCheck, problem = null, wasRight = null) }
        viewModelScope.launch {
            try {
                resultOf { work() }.onFailure { e ->
                    Log.w(TAG, "The lock for backups could not be changed", e)
                    _uiState.update { it.copy(message = e.toUiText(failure)) }
                }
            } finally {
                password.fill(WIPED)
                _uiState.update { it.copy(isBusy = false, isChecking = false) }
            }
        }
    }

    private companion object {
        const val TAG = "BackupLockViewModel"
        const val WIPED = '\u0000'
    }
}

data class BackupLockUiState(
    /** Null until the app has looked. */
    val lock: BackupLockState? = null,
    /** The user wants another password than the one there is. */
    val isChoosing: Boolean = false,
    /** Making a key from a password, or trying one, takes a moment. */
    val isBusy: Boolean = false,
    /** What takes the moment is trying the password there is. */
    val isChecking: Boolean = false,
    /** What is wrong with the new password. */
    val problem: PasswordProblem? = null,
    /** Whether the password that was tried last is the right one. */
    val wasRight: Boolean? = null,
    /** How many passwords were saved since the screen was opened. With each one, the password manager may ask its question. */
    val saved: Int = 0,
    val message: UiText? = null
)
