package com.youssefsolh.personalwallet.data.photos

import android.util.Base64
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * What a photo file looks like inside: a byte for the format, a random number that is used once,
 * and the picture, encrypted with AES-256-GCM. Every photo has a random key of its own.
 */
internal object PhotoCipher {
    private const val FORMAT: Byte = 1
    private const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16

    /** By how much a file is longer than the picture in it. */
    const val EXTRA_BYTES = 1 + NONCE_BYTES + TAG_BYTES

    private val random = SecureRandom()

    fun newKey(): String = Base64.encodeToString(ByteArray(KEY_BYTES).also(random::nextBytes), Base64.NO_WRAP)

    fun encrypt(picture: ByteArray, key: String): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        return byteArrayOf(FORMAT) + nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(picture)
    }

    /** Throws a [GeneralSecurityException] when a single bit of the file has changed, or when the key is that of another file. */
    fun decrypt(file: ByteArray, key: String): ByteArray {
        if (file.size < EXTRA_BYTES || file[0] != FORMAT) throw GeneralSecurityException("Not a photo file")
        val start = 1 + NONCE_BYTES
        return cipher(Cipher.DECRYPT_MODE, key, nonce = file.copyOfRange(1, start)).doFinal(file, start, file.size - start)
    }

    private fun cipher(mode: Int, key: String, nonce: ByteArray): Cipher {
        val secret = try {
            Base64.decode(key, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            // Without the original, which may quote the key
            throw GeneralSecurityException("The key can't be read")
        }
        if (secret.size != KEY_BYTES) throw GeneralSecurityException("The key has the wrong length")
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(secret, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
            updateAAD(byteArrayOf(FORMAT))
        }
    }
}
