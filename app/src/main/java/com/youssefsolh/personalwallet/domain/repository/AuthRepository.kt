package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.User
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    /**
     * Restores the session from the last run: the signed-in Google account, or a
     * remembered guest session. Returns null when the user has to sign in.
     * Safe to call more than once.
     */
    suspend fun restoreSession(): User?

    /** Finishes Google sign-in after the sign-in intent returned an account. */
    suspend fun completeGoogleSignIn(): Result<User>

    suspend fun signInAsGuest(): Result<User>
    suspend fun signOut(): Result<Unit>

    /** The id under which this device keeps guest data. Stable until the app's data is cleared. */
    suspend fun getDeviceGuestId(): String

    fun getCurrentUser(): Flow<User?>
    fun isUserSignedIn(): Flow<Boolean>
}
