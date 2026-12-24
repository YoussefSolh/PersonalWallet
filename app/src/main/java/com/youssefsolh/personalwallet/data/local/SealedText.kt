package com.youssefsolh.personalwallet.data.local

import android.util.Base64
import android.util.Log
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts a note that lies among the settings, which are not encrypted, with a key that never leaves the Android
 * Keystore. It is for notes the app can do without: when the Keystore has lost the key, the note is gone.
 */
internal class SealedText(private val vault: KeyVault, private val alias: String) {

    fun seal(text: String): String {
        // A key that can't be found at the moment is replaced, because what it had sealed is replaced as well
        if (vault.find(alias) == null) vault.create(alias)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The Keystore chooses the IV
        cipher.init(Cipher.ENCRYPT_MODE, vault.find(alias))
        check(cipher.iv.size == IV_BYTES) { "Unexpected IV size: ${cipher.iv.size}" }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    /** Null when it can't be opened. */
    fun open(sealed: String): String? = try {
        val content = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, vault.find(alias), GCMParameterSpec(TAG_BITS, content, 0, IV_BYTES))
        String(cipher.doFinal(content, IV_BYTES, content.size - IV_BYTES))
    } catch (e: Exception) {
        // The message could quote what is in it
        Log.w(TAG, "A note among the settings can't be opened: ${e.javaClass.simpleName}")
        null
    }

    fun forgetKey() {
        runCatching { vault.delete(alias) }.onFailure { Log.w(TAG, "A key was not deleted: ${it.javaClass.simpleName}") }
    }

    private companion object {
        const val TAG = "SealedText"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
