package com.youssefsolh.personalwallet.data.remote.drive

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Permission to use the app's own hidden folder in someone's Google Drive, and nothing else of
 * theirs. The part of Google Play services that gives it only works on a phone with a Google
 * account, so it is behind an interface.
 *
 * What goes wrong is a [DomainException] with the reason.
 */
interface GoogleAuthorization {
    /**
     * Asks for a token without showing anything. Where the user has to be asked, the answer is the
     * screen that does. With [account], the address of a Google account on this phone, it is about
     * that one. Without it the user chooses.
     */
    suspend fun authorize(account: String?): Answer

    /** Reads what came back from that screen. Null when the user closed it. */
    fun tokenFrom(data: Intent?): String?

    /** Google does not take this token any more. Without this it would be handed out again. */
    suspend fun clear(token: String)

    /**
     * Gives the permission back. Google then asks the user again before there is another token,
     * and may delete the app's folder in that Drive.
     */
    suspend fun revoke(account: String)

    // Not data classes: their text would hold the token
    sealed interface Answer {
        class Granted(val token: String) : Answer
        class AskUser(val screen: PendingIntent) : Answer
    }
}

/** See https://developer.android.com/identity/authorization. */
@Singleton
class PlayServicesAuthorization @Inject constructor(
    @ApplicationContext private val context: Context
) : GoogleAuthorization {

    private val client get() = Identity.getAuthorizationClient(context)
    private val scopes = listOf(Scope(APP_FOLDER_SCOPE))

    override suspend fun authorize(account: String?): GoogleAuthorization.Answer = explained {
        val request = AuthorizationRequest.builder().setRequestedScopes(scopes)
        // Without the prompt Google would take the account that was used last, with several on the phone too
        if (account == null) request.setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT) else request.setAccount(googleAccount(account))
        val result = client.authorize(request.build()).await()
        val screen = result.pendingIntent
        if (result.hasResolution() && screen != null) {
            GoogleAuthorization.Answer.AskUser(screen)
        } else {
            GoogleAuthorization.Answer.Granted(result.token())
        }
    }

    override fun tokenFrom(data: Intent?): String? = try {
        client.getAuthorizationResultFromIntent(data).token()
    } catch (e: ApiException) {
        if (data != null && e.statusCode != CommonStatusCodes.CANCELED) throw explanation(e.statusCode)
        null
    }

    override suspend fun clear(token: String) = explained {
        client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
        Unit
    }

    override suspend fun revoke(account: String) = explained {
        client.revokeAccess(RevokeAccessRequest.builder().setAccount(googleAccount(account)).setScopes(scopes).build()).await()
        Unit
    }

    /** Google's screen has a box for each permission, and the user may have left ours empty. */
    private fun AuthorizationResult.token(): String {
        if (APP_FOLDER_SCOPE !in grantedScopes) throw DomainException(DomainError.DRIVE_PERMISSION_NEEDED, "The folder was not allowed")
        return accessToken ?: throw DomainException(DomainError.DRIVE_NO_ANSWER, "Google gave no token")
    }

    private fun googleAccount(address: String) = Account(address, "com.google")

    private inline fun <T> explained(call: () -> T): T = try {
        call()
    } catch (e: ApiException) {
        throw explanation(e.statusCode)
    } catch (e: UnsupportedOperationException) {
        throw DomainException(DomainError.NO_GOOGLE_SERVICES, "Google Play services are too old")
    }

    /** Only the number goes into the log: Google's own text is not known beforehand and could name the account. */
    private fun explanation(status: Int) = DomainException(reasonFor(status), "Google Play services answered $status")

    companion object {
        const val APP_FOLDER_SCOPE = "https://www.googleapis.com/auth/drive.appdata"

        internal fun reasonFor(status: Int): DomainError = when (status) {
            CommonStatusCodes.NETWORK_ERROR -> DomainError.NO_INTERNET
            CommonStatusCodes.SIGN_IN_REQUIRED, CommonStatusCodes.INVALID_ACCOUNT, CommonStatusCodes.RESOLUTION_REQUIRED ->
                DomainError.DRIVE_PERMISSION_NEEDED
            // The Google Cloud project does not know this app with the key it is signed with
            CommonStatusCodes.DEVELOPER_ERROR -> DomainError.DRIVE_NOT_SET_UP
            CommonStatusCodes.API_NOT_CONNECTED, SERVICES_OUTDATED, SERVICES_DISABLED -> DomainError.NO_GOOGLE_SERVICES
            else -> DomainError.DRIVE_NO_ANSWER
        }

        // Named in CommonStatusCodes too, but marked there as no longer used
        private const val SERVICES_OUTDATED = 2
        private const val SERVICES_DISABLED = 3
    }
}
