package com.youssefsolh.personalwallet.data.remote.drive

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.drive.GoogleAuthorization.Answer
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Connects the app with a Google Drive, and provides the token for every request to it.
 *
 * Google's Play services keep the permission and hand out tokens that are good for an hour. The
 * app neither stores nor logs one. It remembers the address of the account, to show which one it
 * is and to ask for the same one again.
 */
@Singleton
class DriveConnection @Inject constructor(
    private val google: GoogleAuthorization,
    private val files: DriveFiles,
    private val owner: DataOwner,
    private val preferences: UserPreferences
) : DriveAccount {

    override val address: Flow<String?> = flow {
        // An earlier version may have left the address. It is taken over when the owner is found
        owner.id()
        emitAll(preferences.driveAccount)
    }

    /**
     * Connects a Google Drive, or the same one again after it asked for permission. Returns the
     * screen on which Google asks the user, whose answer goes to [onAnswered], or null when
     * there was nothing left to ask.
     */
    suspend fun connect(): PendingIntent? {
        repeat(2) {
            when (val answer = askForConnection(address.first())) {
                is Answer.AskUser -> return answer.screen
                is Answer.Granted -> try {
                    remember(answer.token)
                    return null
                } catch (e: TokenRejectedException) {
                    // Kept by Play services from before the user took the permission away
                    google.clear(answer.token)
                }
            }
        }
        throw DomainException(DomainError.DRIVE_PERMISSION_NEEDED, "Google takes none of its own tokens")
    }

    private suspend fun askForConnection(account: String?): Answer = try {
        google.authorize(account)
    } catch (e: DomainException) {
        // The account may be gone from this phone. Then the user has to choose another
        if (account == null || e.error != DomainError.DRIVE_PERMISSION_NEEDED) throw e
        google.authorize(null)
    }

    /** Finishes what [connect] began. Returns false when the user closed Google's screen. */
    suspend fun onAnswered(data: Intent?): Boolean {
        val token = google.tokenFrom(data) ?: return false
        try {
            remember(token)
        } catch (e: TokenRejectedException) {
            throw DomainException(DomainError.DRIVE_NO_ANSWER, "Google does not take a token it just gave", e)
        }
        return true
    }

    /** The answer of Google's screen does not say which account the user chose, so Drive is asked. */
    private suspend fun remember(token: String) = preferences.setDriveAccount(files.accountAddress(token))

    /**
     * Runs [request] with a token, and never shows anything. A token can be refused although it is
     * not an hour old, so there is a second try with a fresh one.
     */
    suspend fun <T> use(request: suspend (token: String) -> T): T {
        val account = address.first() ?: throw DomainException(DomainError.DRIVE_NOT_CONNECTED, "No Google Drive is connected")
        val token = tokenFor(account)
        return try {
            request(token)
        } catch (e: TokenRejectedException) {
            google.clear(token)
            try {
                request(tokenFor(account))
            } catch (e: TokenRejectedException) {
                throw DomainException(DomainError.DRIVE_PERMISSION_NEEDED, "Google refused a fresh token as well", e)
            }
        }
    }

    private suspend fun tokenFor(account: String): String = when (val answer = google.authorize(account)) {
        is Answer.Granted -> answer.token
        is Answer.AskUser -> throw DomainException(DomainError.DRIVE_PERMISSION_NEEDED, "Google wants to ask the user")
    }

    override suspend fun disconnect() = preferences.setDriveAccount(null)

    override suspend fun giveBackPermission(): Boolean {
        val account = address.first() ?: return true
        val given = resultOf { google.revoke(account) }
            .onFailure { Log.w(TAG, "The permission could not be given back", it) }
        disconnect()
        return given.isSuccess
    }

    private companion object {
        const val TAG = "DriveConnection"
    }
}
