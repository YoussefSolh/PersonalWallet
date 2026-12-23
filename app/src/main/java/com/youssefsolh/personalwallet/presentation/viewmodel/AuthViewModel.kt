package com.youssefsolh.personalwallet.presentation.viewmodel

import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.usecase.ClaimGuestDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RestoreDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.SignInAsGuestUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Signing in, and the two questions that can follow a Google sign-in: whether to move
 * this device's guest wallets to the account, and whether to restore a Drive backup.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val claimGuestDataUseCase: ClaimGuestDataUseCase,
    private val signInAsGuestUseCase: SignInAsGuestUseCase,
    private val authService: AuthService,
    private val backupRepository: BackupRepository,
    private val restoreDataUseCase: RestoreDataUseCase,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var user: User? = null

    /**
     * Whether the account had wallets on this device before anything was moved to it.
     * A restore would replace them, so it is not offered then; Settings still offers it.
     */
    private var accountHadWallets = false

    fun googleSignInIntent(): Intent = authService.googleSignInClient.signInIntent

    /**
     * Google's sign-in screen closed without an account. [statusCode] is the reason it
     * gave, or null when the screen could not be opened at all.
     */
    fun onGoogleSignInFailed(statusCode: Int?) {
        val error = when (statusCode) {
            // Closing the sign-in screen is a choice, not an error
            STATUS_CANCELLED, STATUS_IN_PROGRESS -> null
            STATUS_NETWORK_ERROR -> uiText(R.string.error_network)
            STATUS_DEVELOPER_ERROR, STATUS_SIGN_IN_FAILED -> uiText(R.string.login_error_not_configured)
            null -> uiText(R.string.login_error_no_google)
            else -> uiText(R.string.login_error_google)
        }
        _uiState.value = AuthUiState(error = error)
    }

    /** Called after Google's sign-in screen returned an account. */
    fun onGoogleSignInSucceeded() {
        if (_uiState.value.step != SignInStep.SignedOut) return
        _uiState.value = AuthUiState(step = SignInStep.Working)
        viewModelScope.launch {
            authRepository.completeGoogleSignIn().fold(
                onSuccess = { signedIn ->
                    user = signedIn
                    // When the count is unknown, assume there is something to lose
                    accountHadWallets = (countOrNull { claimGuestDataUseCase.countAccountWallets() } ?: 1) > 0
                    val claimable = countOrNull { claimGuestDataUseCase.countClaimableWallets() } ?: 0
                    if (claimable > 0) {
                        show(SignInStep.AskToMove(walletCount = claimable, email = signedIn.email))
                    } else {
                        lookForBackups(movedWallets = 0)
                    }
                },
                onFailure = { e ->
                    _uiState.value = AuthUiState(error = e.toUiText(R.string.login_error_google))
                }
            )
        }
    }

    /** The answer to "move this device's guest wallets to your account?". */
    fun onMoveAnswered(move: Boolean) {
        val question = _uiState.value.step as? SignInStep.AskToMove ?: return
        val userId = user?.id ?: return
        show(SignInStep.Working)
        viewModelScope.launch {
            if (move) {
                claimGuestDataUseCase().onFailure { e ->
                    Log.w(TAG, "Moving guest data failed", e)
                    show(question.copy(error = e.toUiText(R.string.move_data_failed)))
                    return@launch
                }
            }
            userPreferences.markMoveDataAnswered(userId)
            lookForBackups(movedWallets = if (move) question.walletCount else 0)
        }
    }

    /** Offers the newest Drive backup, unless there is a reason not to ask. */
    private suspend fun lookForBackups(movedWallets: Int) {
        val email = user?.email.orEmpty()
        if (email.isBlank() || accountHadWallets || userPreferences.hasBeenPromptedForRestore(email)) {
            show(SignInStep.Done)
            return
        }

        show(SignInStep.LookingForBackups)
        backupRepository.listDriveBackups().fold(
            onSuccess = { backups ->
                val newest = backups.maxByOrNull { it.timestamp }
                if (newest != null) {
                    show(SignInStep.AskToRestore(newest, walletsReplaced = movedWallets))
                } else {
                    userPreferences.markRestorePrompted(email)
                    show(SignInStep.Done)
                }
            },
            onFailure = { e ->
                // Not worth holding up the sign-in for; Settings has the same list
                Log.w(TAG, "Looking for backups failed", e)
                show(SignInStep.Done)
            }
        )
    }

    /** Restores the offered backup. A failure brings the question back, so it can be tried again. */
    fun restoreOfferedBackup() {
        val question = _uiState.value.step as? SignInStep.AskToRestore ?: return
        show(SignInStep.Restoring)
        viewModelScope.launch {
            restoreDataUseCase(question.backup.id).fold(
                onSuccess = {
                    user?.email?.let { userPreferences.markRestorePrompted(it) }
                    show(SignInStep.Done)
                },
                onFailure = { e ->
                    Log.w(TAG, "Restoring failed", e)
                    show(question.copy(error = e.toUiText(R.string.restore_failed)))
                }
            )
        }
    }

    fun declineRestore() {
        if (_uiState.value.step !is SignInStep.AskToRestore) return
        show(SignInStep.Working)
        viewModelScope.launch {
            user?.email?.let { userPreferences.markRestorePrompted(it) }
            show(SignInStep.Done)
        }
    }

    fun signInAsGuest() {
        if (_uiState.value.step != SignInStep.SignedOut) return
        _uiState.value = AuthUiState(step = SignInStep.Working)
        viewModelScope.launch {
            signInAsGuestUseCase().fold(
                onSuccess = {
                    user = it
                    show(SignInStep.Done)
                },
                onFailure = { e ->
                    _uiState.value = AuthUiState(error = e.toUiText(R.string.login_error_guest))
                }
            )
        }
    }

    private fun show(step: SignInStep) = _uiState.update { it.copy(step = step) }

    private suspend fun countOrNull(count: suspend () -> Int): Int? = try {
        count()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Counting wallets failed", e)
        null
    }

    companion object {
        private const val TAG = "AuthViewModel"

        // From GoogleSignInStatusCodes and CommonStatusCodes
        const val STATUS_NETWORK_ERROR = 7
        const val STATUS_DEVELOPER_ERROR = 10
        const val STATUS_SIGN_IN_FAILED = 12500
        const val STATUS_CANCELLED = 12501
        const val STATUS_IN_PROGRESS = 12502
    }
}

/**
 * Where signing in has got to. There is exactly one step at a time, so the app can only
 * move on to Home from [Done], never in between two questions.
 */
sealed interface SignInStep {
    data object SignedOut : SignInStep

    /** Signing in, or moving data. */
    data object Working : SignInStep

    /** [error] is set when moving was tried and failed; nothing was moved then. */
    data class AskToMove(val walletCount: Int, val email: String, val error: UiText? = null) : SignInStep

    data object LookingForBackups : SignInStep

    /**
     * [walletsReplaced] wallets were just moved to the account and would be replaced by the
     * backup. [error] is set when restoring was tried and failed.
     */
    data class AskToRestore(
        val backup: DriveBackupInfo,
        val walletsReplaced: Int = 0,
        val error: UiText? = null
    ) : SignInStep

    data object Restoring : SignInStep
    data object Done : SignInStep
}

data class AuthUiState(
    val step: SignInStep = SignInStep.SignedOut,
    /** Why the last attempt to sign in failed. */
    val error: UiText? = null
)
