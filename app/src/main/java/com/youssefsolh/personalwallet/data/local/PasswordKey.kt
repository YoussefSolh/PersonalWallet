package com.youssefsolh.personalwallet.data.local

import java.io.DataInputStream
import java.io.File
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

/** SQLCipher's notation for a key that it uses as it is. */
internal fun keyNotation(key: ByteArray): ByteArray = "x'${key.toHex()}'".toByteArray(Charsets.US_ASCII)

/**
 * A secret without that notation is a password to SQLCipher. It makes the key from it that the file is encrypted with,
 * in 256,000 rounds that take a good part of a second, at every start. The result is always the same for the same
 * file, so once is enough.
 */
internal object PasswordKey {
    private const val ROUNDS = 256_000
    private const val PAGE_BYTES = 4_096
    private const val SALT_BYTES = 16
    private const val CHECKSUM_BYTES = 64
    private const val KEY_BYTES = 32
    private const val HMAC = "HmacSHA512"

    private val KEY = Regex("x'[0-9a-fA-F]{64}'")

    fun isPassword(secret: ByteArray): Boolean = !KEY.matches(String(secret, Charsets.ISO_8859_1))

    /**
     * The key that SQLCipher makes of [password] for this [database], in its notation. Null when the file is not
     * encrypted with it, which the checksum of the first page shows. The database can be in use meanwhile.
     */
    fun derive(password: ByteArray, database: File): ByteArray? {
        val page = ByteArray(PAGE_BYTES)
        DataInputStream(database.inputStream()).use { it.readFully(page) }
        val salt = page.copyOf(SALT_BYTES)
        val key = pbkdf2(password, salt, ROUNDS)

        // The checksums have a key of their own, made of the first one in two rounds
        val checksumKey = pbkdf2(key, ByteArray(SALT_BYTES) { salt[it] xor 0x3a }, rounds = 2)
        val checksum = hmac(checksumKey).run {
            update(page, SALT_BYTES, PAGE_BYTES - SALT_BYTES - CHECKSUM_BYTES)
            // The number of the page
            doFinal(byteArrayOf(1, 0, 0, 0))
        }
        return if (checksum.contentEquals(page.copyOfRange(PAGE_BYTES - CHECKSUM_BYTES, PAGE_BYTES))) keyNotation(key) else null
    }

    /** With HMAC-SHA512. Android's own needs version 8, and a password that is text. */
    private fun pbkdf2(password: ByteArray, salt: ByteArray, rounds: Int): ByteArray {
        val mac = hmac(password)
        mac.update(salt)
        // The number of the block. One is longer than the key
        var block = mac.doFinal(byteArrayOf(0, 0, 0, 1))
        val key = block.copyOf(KEY_BYTES)
        repeat(rounds - 1) {
            block = mac.doFinal(block)
            for (i in key.indices) key[i] = key[i] xor block[i]
        }
        return key
    }

    private fun hmac(key: ByteArray): Mac = Mac.getInstance(HMAC).apply { init(SecretKeySpec(key, HMAC)) }
}
