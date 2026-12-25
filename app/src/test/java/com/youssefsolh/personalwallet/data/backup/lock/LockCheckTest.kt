package com.youssefsolh.personalwallet.data.backup.lock

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.testutil.backupLockIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.Provider
import java.security.Security
import java.security.spec.KeySpec
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactorySpi
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class LockCheckTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** Looks at the lower half of each character only. With a password in English nobody would notice. */
    class HalfOfEach : SecretKeyFactorySpi() {
        override fun engineGenerateSecret(spec: KeySpec): SecretKey = (spec as PBEKeySpec).run {
            val bytes = ByteArray(password.size) { password[it].code.toByte() }
            SecretKeySpec(PasswordKey.deriveStepByStep(bytes, salt, iterationCount), "PBKDF2")
        }

        override fun engineGetKeySpec(key: SecretKey, spec: Class<*>): KeySpec = throw UnsupportedOperationException()
        override fun engineTranslateKey(key: SecretKey): SecretKey = throw UnsupportedOperationException()
    }

    @Suppress("DEPRECATION") // The constructor that takes a text for the version is not on every Android
    private class PhoneWithMistake : Provider("PhoneWithMistake", 1.0, "") {
        init {
            put("SecretKeyFactory.PBKDF2WithHmacSHA512", HalfOfEach::class.java.name)
        }
    }

    @Test
    fun `here all is well`() = LockCheck.run()

    @Test
    fun `a phone that makes other keys than everybody else gets no lock`() {
        val lock = backupLockIn(folder.root)
        val phone = PhoneWithMistake()
        Security.insertProviderAt(phone, 1)
        try {
            val english = "only English letters"
            assertThat(PasswordKey.derive(english.toCharArray(), ByteArray(16), 2))
                .isEqualTo(PasswordKey.deriveStepByStep(english.toByteArray(), ByteArray(16), 2))
            assertThrows(IllegalStateException::class.java) { LockCheck.run() }
            assertThat(runBlocking { runCatching { lock.turnOn(english.toCharArray()) } }.isFailure).isTrue()
        } finally {
            Security.removeProvider(phone.name)
        }
        assertThat(runBlocking { lock.isOn.first() }).isFalse()
        LockCheck.run()
    }
}
