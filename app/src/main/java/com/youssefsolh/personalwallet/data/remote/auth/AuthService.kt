package com.youssefsolh.personalwallet.data.remote.auth

import android.content.Context
import android.util.Log
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.api.services.drive.DriveScopes
import com.youssefsolh.personalwallet.domain.model.User
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "AuthService"
    }

    /**
     * Asks for the name and the email address, and for the app's own folder in Google Drive.
     * There is no server, so no token for one is asked for. Google sends the address of the
     * profile photo along with the name; the app does not use it.
     */
    val googleSignInClient: GoogleSignInClient by lazy {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestProfile()
            .requestScopes(Scope(DriveScopes.DRIVE_APPDATA))
            .build()
        GoogleSignIn.getClient(context, options)
    }

    /**
     * Get the currently signed-in Google account, if any
     * @return GoogleSignInAccount if user is signed in, null otherwise
     */
    fun getCurrentGoogleAccount(): GoogleSignInAccount? {
        return try {
            GoogleSignIn.getLastSignedInAccount(context)
        } catch (e: Exception) {
            Log.e(TAG, "Error getting current Google account", e)
            null
        }
    }

    /**
     * Convert GoogleSignInAccount to User domain model
     * @param account The Google account to convert
     * @return User domain model
     */
    fun accountToUser(account: GoogleSignInAccount): User {
        return User(
            id = account.id ?: account.email?.hashCode()?.toString() ?: "",
            email = account.email ?: "",
            displayName = account.displayName,
            isGuest = false
        )
    }

    /**
     * Sign out from Google Sign-In
     * Clears the cached account information
     */
    suspend fun signOut() {
        try {
            googleSignInClient.signOut().await()
            Log.d(TAG, "User signed out successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error signing out", e)
            throw e
        }
    }
}
