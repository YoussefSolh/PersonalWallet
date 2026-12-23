package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.security.SecureRandom

/**
 * Holds the random SQLCipher passphrase in Keystore-backed encrypted preferences.
 *
 * There is deliberately no hardcoded fallback: if the key cannot be read after a few
 * tries, the encrypted prefs are moved aside and a new key is generated. The old database can then no longer be
 * opened and is quarantined by [DatabaseRecovery] rather than deleted.
 */
object DatabaseKeyStore {
    private const val TAG = "DatabaseKeyStore"
    const val PREFS_NAME = "encrypted_db_prefs"
    private const val UNREADABLE_MARK = ".unreadable-"
    private const val KEY_PASSPHRASE = "db_passphrase"
    private const val ATTEMPTS = 4
    private const val RETRY_DELAY_MS = 150L

    fun getOrCreatePassphrase(context: Context): ByteArray {
        val prefs = try {
            openPrefsWithRetries(context)
        } catch (e: Exception) {
            // Typically the Keystore master key is gone (e.g. prefs restored onto another device)
            Log.e(TAG, "Encrypted key storage unreadable; starting a new one", e)
            moveAside(context)
            openPrefs(context) // If this fails too, fail loudly rather than use a weak key
        }

        prefs.getString(KEY_PASSPHRASE, null)?.let { stored ->
            return Base64.decode(stored, Base64.DEFAULT)
        }

        Log.i(TAG, "Generating new database passphrase")
        val passphrase = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val saved = prefs.edit()
            .putString(KEY_PASSPHRASE, Base64.encodeToString(passphrase, Base64.NO_WRAP))
            .commit()
        check(saved) { "Failed to persist database passphrase" }
        return passphrase
    }

    /** The Keystore is a system service that can fail for a moment. Giving up on it costs the user their data. */
    private fun openPrefsWithRetries(context: Context): SharedPreferences {
        repeat(ATTEMPTS - 1) { attempt ->
            try {
                return openPrefs(context)
            } catch (e: Exception) {
                Log.w(TAG, "Could not open the encrypted key storage (attempt ${attempt + 1})", e)
                Thread.sleep(RETRY_DELAY_MS * (attempt + 1))
            }
        }
        return openPrefs(context)
    }

    /** Keeps a copy of the unreadable file, as is done with the database it belongs to. */
    private fun moveAside(context: Context) {
        val file = File(File(context.applicationInfo.dataDir, "shared_prefs"), "$PREFS_NAME.xml")
        if (file.exists()) {
            val copy = File(context.noBackupFilesDir, "$PREFS_NAME$UNREADABLE_MARK${System.currentTimeMillis()}.xml")
            runCatching { file.copyTo(copy) }.onFailure { Log.w(TAG, "Could not keep a copy of ${file.name}", it) }
        }
        // Not just the file: this also drops the copy held in memory
        context.deleteSharedPreferences(PREFS_NAME)
    }

    fun deleteUnreadableCopies(context: Context) {
        context.noBackupFilesDir.listFiles { file -> UNREADABLE_MARK in file.name }?.forEach { it.delete() }
    }

    private fun openPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
}
