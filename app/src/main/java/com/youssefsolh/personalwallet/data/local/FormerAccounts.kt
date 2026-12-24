package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

/**
 * Takes an installation from the time when the app had a sign-in over to the way it is now.
 *
 * Earlier versions kept the data of each Google account apart, and that of a guest without one.
 * This settles once whose data the app goes on with, and deletes what was stored about the person.
 * Of that only the address of the Google account stays, for the backups in its Drive.
 */
class FormerAccounts @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: DataStore<Preferences>,
    private val userData: UserDataRepository,
    private val transactionRunner: TransactionRunner
) {
    /** Stores the owner under [ownerKey]. On a new installation that is the [installationId]. */
    suspend fun settle(ownerKey: Preferences.Key<String>, installationId: String) = withContext(Dispatchers.IO) {
        val session = settings.data.first()[SESSION_MODE]
        // The first versions stored no session. With an account in Google's file they were signed in
        val account = if (session == null || session == SESSION_GOOGLE) lastGoogleAccount() else null
        val owner = transactionRunner.runInTransaction {
            val owner = if (session == SESSION_GUEST) installationId else ownerInUse(account) ?: installationId
            // These lost their owner when owners were introduced, and no screen has shown them since
            userData.moveData(listOf(UserDataRepository.ORPHANED), owner)
            owner
        }
        // In one step: closed half way through, the app starts over with the same answer
        settings.edit { stored ->
            stored[ownerKey] = owner
            account?.email?.let { stored[UserPreferences.DRIVE_ACCOUNT] = it }
            listOf(SESSION_MODE, RESTORE_PROMPTED_EMAIL, MOVE_DATA_ANSWERED).forEach { stored.remove(it) }
        }
        context.deleteSharedPreferences(GOOGLE_SIGN_IN_FILE)
        Unit
    }

    /**
     * The account that was signed in, unless there is only data of others. Then it is whoever
     * changed something last. In a database without any data the account counts too: its data may
     * be in one that could not be opened, see [DatabaseOpener].
     */
    private suspend fun ownerInUse(account: GoogleAccount?): String? {
        val lastChanges = userData.lastChanges().filterKeys {
            it != UserDataRepository.ORPHANED && !it.startsWith(UserDataRepository.REPLACED_PREFIX)
        }
        return account?.id?.takeIf { it in lastChanges || lastChanges.isEmpty() } ?: lastChanges.maxByOrNull { it.value }?.key
    }

    /** From the file in which Google's sign-in library remembered who was signed in. */
    private fun lastGoogleAccount(): GoogleAccount? {
        val file = context.getSharedPreferences(GOOGLE_SIGN_IN_FILE, Context.MODE_PRIVATE)
        return runCatching {
            val name = file.getString("defaultGoogleSignInAccount", null)
            json.decodeFromString<GoogleAccount>(file.getString("googleSignInAccount:$name", null).orEmpty())
        }.getOrNull()
    }

    @Serializable
    private class GoogleAccount(val id: String? = null, val email: String? = null)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        const val GOOGLE_SIGN_IN_FILE = "com.google.android.gms.signin"
        val SESSION_MODE = stringPreferencesKey("session_mode")
        const val SESSION_GOOGLE = "google"
        const val SESSION_GUEST = "guest"
        val RESTORE_PROMPTED_EMAIL = stringPreferencesKey("restore_prompted_email")
        val MOVE_DATA_ANSWERED = stringSetPreferencesKey("move_data_answered")
    }
}
