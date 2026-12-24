package com.youssefsolh.personalwallet.data.backup.lock

import java.security.NoSuchAlgorithmException
import java.text.Normalizer
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

/**
 * Makes a key from a password: PBKDF2 (RFC 8018) with HMAC-SHA-512.
 *
 * Whoever has a locked backup can try passwords on it for as long as they like. The many rounds make each try slow,
 * and the salt makes sure that no try counts for two backups at once.
 */
internal object PasswordKey {

    /** For a key of 256 bits. Takes a good part of a second or longer, so never call this on the main thread. */
    fun derive(password: CharArray, salt: ByteArray, rounds: Int): ByteArray {
        val bytes = bytesOf(password)
        require(bytes.isNotEmpty()) { "There is no password" }
        return try {
            // It wants characters and turns them into the same bytes again
            val characters = String(bytes, Charsets.UTF_8).toCharArray()
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
                .generateSecret(PBEKeySpec(characters, salt, rounds, KEY_BYTES * 8)).encoded
        } catch (e: NoSuchAlgorithmException) {
            // Android 7 knows only the variant with SHA-1
            deriveStepByStep(bytes, salt, rounds)
        }
    }

    /**
     * What the user typed, as the bytes that count. The same letters can be composed differently, depending on the
     * keyboard: é is one character or two. Unicode's form NFKC makes them equal, and wide or joined forms as well.
     * Spaces at both ends are left out, because nobody sees them, on paper least of all.
     */
    fun bytesOf(password: CharArray): ByteArray =
        Normalizer.normalize(String(password), Normalizer.Form.NFKC).trim(' ').toByteArray(Charsets.UTF_8)

    /** The same as the system does from Android 8 on. One block of SHA-512 is more than the key needs. */
    internal fun deriveStepByStep(password: ByteArray, salt: ByteArray, rounds: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA512").apply { init(SecretKeySpec(password, "HmacSHA512")) }
        mac.update(salt)
        val step = mac.doFinal(byteArrayOf(0, 0, 0, 1))
        val key = step.copyOf(KEY_BYTES)
        repeat(rounds - 1) {
            mac.update(step)
            mac.doFinal(step, 0)
            for (i in key.indices) key[i] = key[i] xor step[i]
        }
        return key
    }

    const val KEY_BYTES = 32
}
