package com.youssefsolh.personalwallet.data.repository

import android.util.Log
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The single source of truth for who the current user is. View models and
 * [com.youssefsolh.personalwallet.data.local.CurrentUserProvider] both read it from here.
 */
@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val authService: AuthService,
    private val userPreferences: UserPreferences
) : AuthRepository {

    companion object {
        private const val TAG = "AuthRepository"
    }

    private val _currentUser = MutableStateFlow<User?>(null)
    private val restoreMutex = Mutex()
    private var restored = false

    override suspend fun restoreSession(): User? = restoreMutex.withLock {
        _currentUser.value?.let { return it }
        if (restored) return null

        val mode = userPreferences.getSessionMode()
        val account = authService.getCurrentGoogleAccount()
        val user = when {
            // Older installs did not store a mode; a cached Google account means they were signed in.
            account != null && (mode == null || mode == UserPreferences.SESSION_GOOGLE) -> authService.accountToUser(account)
            mode == UserPreferences.SESSION_GUEST -> guestUser()
            else -> null
        }
        _currentUser.value = user
        // Only now: after a failed read the next caller has to try again, not be told "signed out"
        restored = true
        user
    }

    override suspend fun completeGoogleSignIn(): Result<User> {
        return try {
            val account = authService.getCurrentGoogleAccount()
                ?: return Result.failure(
                    DomainException(
                        DomainError.SIGN_IN_INCOMPLETE,
                        "Google sign-in did not return an account. Please try again."
                    )
                )
            val user = authService.accountToUser(account)
            if (user.id.isBlank()) {
                return Result.failure(DomainException(DomainError.SIGN_IN_INCOMPLETE, "Google account has no id"))
            }
            userPreferences.setSessionMode(UserPreferences.SESSION_GOOGLE)
            _currentUser.value = user
            restored = true
            Result.success(user)
        } catch (e: Exception) {
            Log.e(TAG, "Error completing Google sign-in", e)
            Result.failure(e)
        }
    }

    override suspend fun signInAsGuest(): Result<User> {
        return try {
            val user = guestUser()
            userPreferences.setSessionMode(UserPreferences.SESSION_GUEST)
            _currentUser.value = user
            restored = true
            Result.success(user)
        } catch (e: Exception) {
            Log.e(TAG, "Error during guest sign-in", e)
            Result.failure(e)
        }
    }

    /**
     * Ends the session on this device. That always works, so it is a success even when
     * Google could not be told; the stored mode keeps the cached Google account from
     * being signed in again at the next start.
     */
    override suspend fun signOut(): Result<Unit> {
        val wasGuest = _currentUser.value?.isGuest ?: true
        try {
            userPreferences.setSessionMode(UserPreferences.SESSION_SIGNED_OUT)
        } catch (e: IOException) {
            Log.e(TAG, "Signing out could not be saved", e)
            return Result.failure(e)
        }
        try {
            if (!wasGuest) authService.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Google sign-out failed; signed out on this device only", e)
        } finally {
            _currentUser.value = null
        }
        return Result.success(Unit)
    }

    override suspend fun getDeviceGuestId(): String = userPreferences.getOrCreateGuestUserId()

    override fun getCurrentUser(): Flow<User?> = _currentUser.asStateFlow()

    override fun isUserSignedIn(): Flow<Boolean> = _currentUser.map { it != null }

    private suspend fun guestUser() = User(
        id = userPreferences.getOrCreateGuestUserId(),
        email = "",
        displayName = null,
        photoUrl = null,
        isGuest = true
    )
}
