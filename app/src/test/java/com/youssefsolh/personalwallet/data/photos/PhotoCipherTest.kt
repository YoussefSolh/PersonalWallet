package com.youssefsolh.personalwallet.data.photos

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.GeneralSecurityException
import kotlin.random.Random

/** On Robolectric for Android's Base64. */
@RunWith(RobolectricTestRunner::class)
class PhotoCipherTest {

    private val picture = Random(1).nextBytes(100_000)
    private val key = PhotoCipher.newKey()
    private val file = PhotoCipher.encrypt(picture, key)

    private fun assertRefused(file: ByteArray, key: String = this.key, message: String = "") {
        val error = assertThrows(message, GeneralSecurityException::class.java) { PhotoCipher.decrypt(file, key) }
        // It may end up in the log
        assertThat(error.message.orEmpty()).doesNotContain(this.key)
    }

    @Test
    fun `a picture comes back as it was`() {
        assertThat(PhotoCipher.decrypt(file, key)).isEqualTo(picture)
        assertThat(file).hasLength(picture.size + PhotoCipher.EXTRA_BYTES)
        val nothing = PhotoCipher.encrypt(ByteArray(0), key)
        assertThat(PhotoCipher.decrypt(nothing, key)).isEmpty()
    }

    @Test
    fun `nothing of the picture shows in the file, and no two files are the same`() {
        val plain = ByteArray(10_000)
        val first = PhotoCipher.encrypt(plain, key)
        val second = PhotoCipher.encrypt(plain, key)
        assertThat(first).isNotEqualTo(second)
        assertThat(first.count { it == 0.toByte() }).isLessThan(200)
        assertThat(List(100) { PhotoCipher.newKey() }.toSet()).hasSize(100)
    }

    @Test
    fun `another key opens nothing`() {
        assertRefused(file, PhotoCipher.newKey())
        for (wrong in listOf("", "key", "ÄÖÜ!", key.dropLast(8), key + key)) assertRefused(file, wrong, "key: $wrong")
    }

    @Test
    fun `a single changed bit is noticed, wherever it is`() {
        val places = (0 until 40) + (file.size - 40 until file.size) + List(50) { Random(it).nextInt(file.size) }
        for (place in places) {
            val damaged = file.copyOf().also { it[place] = (it[place].toInt() xor 4).toByte() }
            assertRefused(damaged, message = "byte $place")
        }
    }

    @Test
    fun `a file that was cut short or has something added is refused`() {
        for (length in listOf(0, 1, 12, 28, 29, 1_000, file.size - 1)) assertRefused(file.copyOf(length), message = "$length bytes")
        assertRefused(file + 0)
        assertWithMessage("still whole").that(PhotoCipher.decrypt(file, key)).isEqualTo(picture)
    }
}
