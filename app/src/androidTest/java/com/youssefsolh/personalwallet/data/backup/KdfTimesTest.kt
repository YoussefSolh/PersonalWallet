package com.youssefsolh.personalwallet.data.backup

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

/** Temporary, for choosing the number of rounds. */
@RunWith(AndroidJUnit4::class)
class KdfTimesTest {
    private fun loop(alg: String, rounds: Int): ByteArray {
        val mac = Mac.getInstance(alg).apply { init(SecretKeySpec("my dog eats blue socks".toByteArray(), alg)) }
        mac.update(ByteArray(16))
        val step = mac.doFinal(byteArrayOf(0, 0, 0, 1))
        val key = step.copyOf(32)
        repeat(rounds - 1) {
            mac.update(step)
            mac.doFinal(step, 0)
            for (i in key.indices) key[i] = key[i] xor step[i]
        }
        return key
    }

    @Test
    fun times() {
        val out = StringBuilder("KDF times on ${Build.VERSION.SDK_INT} ${Build.SUPPORTED_ABIS.first()} for 200000 rounds:")
        repeat(2) {
            for (hash in listOf("SHA256", "SHA512")) {
                val factory = runCatching {
                    val f = SecretKeyFactory.getInstance("PBKDF2WithHmac$hash")
                    val t = System.nanoTime()
                    f.generateSecret(PBEKeySpec("my dog eats blue socks".toCharArray(), ByteArray(16), 200_000, 256)).encoded
                    "${(System.nanoTime() - t) / 1_000_000} ms ${f.provider.name}"
                }.getOrElse { "none" }
                val t = System.nanoTime()
                loop("Hmac$hash", 200_000)
                out.append(" $hash factory $factory, loop ${(System.nanoTime() - t) / 1_000_000} ms ${Mac.getInstance("Hmac$hash").provider.name};")
            }
        }
        throw AssertionError(out.toString())
    }
}
