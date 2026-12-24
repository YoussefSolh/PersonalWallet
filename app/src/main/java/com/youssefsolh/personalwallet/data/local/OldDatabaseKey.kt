package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

/**
 * Reads the secret of the database from the encrypted preferences, where the app kept it before [DatabaseKeyFile].
 *
 * The library behind them creates what it does not find: the master key in the Keystore, or the keys inside the file.
 * A secret that exists must never meet new keys. So the library is asked only while the Keystore shows its master key,
 * without MasterKey.Builder, and it works on a copy of the file.
 *
 * [name] is the name the preferences were made under. It is part of their encryption.
 */
class OldDatabaseKey(context: Context, private val vault: KeyVault, private val name: String) {

    private val copyName = "${name}_copy"

    /** Shows the library the copy wherever it asks for the original. */
    private val copyContext = object : ContextWrapper(context.applicationContext) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            super.getSharedPreferences(copyName, mode)
    }

    /** [file] is the preferences file itself, or one that was set aside under another name. It stays as it is. */
    fun read(file: File): ByteArray = try {
        copyContext.deleteSharedPreferences(copyName)
        file.copyTo(preferencesFile(copyContext, copyName))
        decryptCopy()
    } catch (e: DatabaseKeyException) {
        throw e
    } catch (e: Exception) {
        throw DatabaseKeyException("Could not read ${file.name}", e)
    } finally {
        copyContext.deleteSharedPreferences(copyName)
    }

    private fun decryptCopy(): ByteArray {
        val copy = copyContext.getSharedPreferences(name, Context.MODE_PRIVATE)
        if (KEYS_INSIDE.any { it !in copy }) throw DatabaseKeyException("The old key file is incomplete", mayPass = false)
        vault.find(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            ?: throw DatabaseKeyException("The Keystore shows no key for the old key file")
        @Suppress("DEPRECATION") // The other variant wants a MasterKey, and building one can replace it
        val preferences = EncryptedSharedPreferences.create(
            name,
            MasterKey.DEFAULT_MASTER_KEY_ALIAS,
            copyContext,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        val secret = preferences.getString(SECRET, null)?.let { Base64.decode(it, Base64.DEFAULT) }
        // Without a password SQLCipher would not encrypt at all
        if (secret == null || secret.isEmpty()) throw DatabaseKeyException("The old key file holds no key", mayPass = false)
        return secret
    }

    companion object {
        private const val SECRET = "db_passphrase"
        private val KEYS_INSIDE = listOf(
            "__androidx_security_crypto_encrypted_prefs_key_keyset__",
            "__androidx_security_crypto_encrypted_prefs_value_keyset__"
        )

        fun preferencesFile(context: Context, name: String) =
            File(File(context.applicationInfo.dataDir, "shared_prefs"), "$name.xml")
    }
}
