package com.youssefsolh.personalwallet.data.backup.lock

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.toHex
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class PasswordKeyTest {

    private val salt = "salt".toByteArray()

    private fun bytesOf(password: String) = PasswordKey.bytesOf(password.toCharArray())
    private fun derive(password: String, rounds: Int) = PasswordKey.derive(password.toCharArray(), salt, rounds)

    @Test
    fun `it makes the keys that other programs make`() {
        // As Python's hashlib.pbkdf2_hmac("sha512", ...) gives them
        val known = mapOf(
            1 to "867f70cf1ade02cff3752599a3a53dc4af34c7a669815ae5d513554e1c8cf252",
            2 to "e1d9c16aa681708a45f5c7c4e215ceb66e011a2e9f0040713f18aefdb866d53c",
            4096 to "d197b1b33db0143e018b12f3d1d1479e6cdebdcc97c5c0f87f6902e072f457b5"
        )
        for ((rounds, key) in known) {
            assertThat(derive("password", rounds).toHex()).isEqualTo(key)
            // The way Android 7 takes, which does not know the algorithm by its name
            assertThat(PasswordKey.deriveStepByStep(bytesOf("password"), salt, rounds).toHex()).isEqualTo(key)
        }
        val long = "passwordPASSWORDpassword"
        val longSalt = "saltSALTsaltSALTsaltSALTsaltSALTsalt".toByteArray()
        assertThat(PasswordKey.derive(long.toCharArray(), longSalt, 4096).toHex())
            .isEqualTo("8c0511f4c6e597c6ac6315d8f0362e225f3c501495ba23b868c005174dc4ee71")
    }

    @Test
    fun `both ways lead to the same key, whatever the password is made of`() {
        for (password in listOf("a", "with spaces in it", "Ünïcödé", "كلمة مرور", "পাসওয়ার্ড", "密码密码", "🐢🎈👩‍👩‍👧", "x".repeat(500))) {
            assertThat(derive(password, 20)).isEqualTo(PasswordKey.deriveStepByStep(bytesOf(password), salt, 20))
        }
    }

    @Test
    fun `the same letters are the same password, however the keyboard puts them together`() {
        val same = listOf(
            // One character, or a letter and its accent
            "Café" to "Cafe\u0301",
            // Two accents in another order
            "a\u0323\u0302" to "a\u0302\u0323",
            // Alef with madda
            "\u0622ب" to "\u0627\u0653ب",
            // Lam and alef as one joined character, as old files and some keyboards have it
            "\u0644\u0627" to "\uFEFB",
            // The Bengali letter yya and the Hindi qa have two spellings each
            "\u09DF" to "\u09AF\u09BC",
            "\u0958" to "\u0915\u093C",
            // Wide letters and digits of a Chinese keyboard
            "abc123" to "ａｂｃ１２３",
            // Kinds of spaces
            "two words" to "two\u00A0words",
            "two words" to "two\u3000words"
        )
        for ((one, other) in same) {
            assertThat(bytesOf(other)).isEqualTo(bytesOf(one))
        }
    }

    @Test
    fun `capitals, accents, emoji and digits of another script make a difference`() {
        val different = listOf(
            "secret words", "Secret words", "secretwords", "secret  words", "sécret words", "secret words🙂", "secret words🙃",
            "123", "١٢٣", "१२३"
        )
        assertThat(different.map { bytesOf(it).asList() }.toSet()).hasSize(different.size)
    }

    @Test
    fun `spaces at the ends do not count, those inside do`() {
        assertThat(bytesOf("  two words ")).isEqualTo("two words".toByteArray())
        assertThat(bytesOf("two words\u00A0")).isEqualTo("two words".toByteArray())
    }

    @Test
    fun `an empty password makes no key`() {
        assertThrows(IllegalArgumentException::class.java) { derive("", 1) }
        assertThrows(IllegalArgumentException::class.java) { derive("   ", 1) }
    }

    @Test
    fun `half an emoji, as a faulty keyboard may leave it, always counts the same`() {
        assertThat(bytesOf("abc\uD83D")).isEqualTo(bytesOf("abc\uD83D"))
        assertThat(derive("abc\uD83D", 20)).isEqualTo(PasswordKey.deriveStepByStep(bytesOf("abc\uD83D"), salt, 20))
    }

    @Test
    fun `the system knows the algorithm here, so both ways were tested`() {
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(PBEKeySpec("password".toCharArray(), salt, 1, 256))
        assertThat(key.encoded).isEqualTo(derive("password", 1))
    }
}
