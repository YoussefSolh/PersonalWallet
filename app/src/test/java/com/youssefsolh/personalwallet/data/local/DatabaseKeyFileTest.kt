package com.youssefsolh.personalwallet.data.local

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.ProviderException
import java.util.Locale

class DatabaseKeyFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val vault = FakeKeyVault()
    private val secret = "x'00ff'".toByteArray()
    private val file by lazy { File(folder.root, "key") }
    private val keyFile by lazy { DatabaseKeyFile(file, vault) }

    private fun problemOf(action: () -> Unit) = assertThrows(DatabaseKeyException::class.java) { action() }

    @Test
    fun `the secret is read back, and is not in the file for all to see`() {
        keyFile.write(secret)
        assertThat(DatabaseKeyFile(file, vault).read()).isEqualTo(secret)
        assertThat(String(file.readBytes(), Charsets.ISO_8859_1)).doesNotContain(String(secret))
        assertThat(folder.root.list()).asList().containsExactly("key")
    }

    @Test
    fun `each file has a key of its own`() {
        keyFile.write(secret)
        val other = DatabaseKeyFile(File(folder.root, "other"), vault)
        other.write("other".toByteArray())
        assertThat(vault.keys).hasSize(2)
        assertThat(keyFile.read()).isEqualTo(secret)
        assertThat(other.read()).isEqualTo("other".toByteArray())
    }

    @Test
    fun `a file that is there is never replaced`() {
        keyFile.write(secret)
        val before = file.readBytes()
        assertThrows(IllegalStateException::class.java) { keyFile.write("another".toByteArray()) }
        assertThat(file.readBytes()).isEqualTo(before)
        assertThat(vault.keys).hasSize(1)
    }

    @Test
    fun `another secret takes the place of the first one, or nothing changes`() {
        keyFile.write(secret)
        val before = file.readBytes()
        vault.error = ProviderException("Keystore operation failed")
        problemOf { keyFile.replace("another".toByteArray()) }
        vault.error = null
        assertThat(file.readBytes()).isEqualTo(before)
        assertThat(keyFile.read()).isEqualTo(secret)
        assertThat(vault.keys).hasSize(1)

        keyFile.replace("another".toByteArray())
        assertThat(keyFile.read()).isEqualTo("another".toByteArray())
        assertThat(folder.root.list()).asList().containsExactly("key")
    }

    @Test
    fun `when writing fails there is no file and no useless key`() {
        vault.error = ProviderException("Keystore operation failed")
        problemOf { keyFile.write(secret) }
        assertThat(folder.root.list()).isEmpty()

        // It makes a key, but does not show it afterwards
        vault.error = null
        vault.showsNothing = true
        problemOf { keyFile.write(secret) }
        assertThat(folder.root.list()).isEmpty()
        assertThat(vault.keys).isEmpty()
    }

    @Test
    fun `what an interrupted attempt left behind does not matter`() {
        File(folder.root, "key.new").writeBytes(ByteArray(10))
        keyFile.write(secret)
        assertThat(keyFile.read()).isEqualTo(secret)
        assertThat(folder.root.list()).asList().containsExactly("key")
    }

    @Test
    fun `errors of the Keystore may pass`() {
        keyFile.write(secret)
        vault.error = ProviderException("Keystore operation failed")
        assertThat(problemOf { keyFile.read() }.mayPass).isTrue()
        vault.error = null
        vault.showsNothing = true
        assertThat(problemOf { keyFile.read() }.mayPass).isTrue()
        vault.showsNothing = false
        assertThat(keyFile.read()).isEqualTo(secret)
    }

    @Test
    fun `a damaged file is not taken for a key`() {
        keyFile.write(secret)
        val good = file.readBytes()

        for (damaged in listOf(ByteArray(0), ByteArray(3), good.copyOf(20), good.copyOf(45), byteArrayOf(9) + good.drop(1))) {
            file.writeBytes(damaged)
            assertThat(problemOf { keyFile.read() }.mayPass).isFalse()
        }
        for (position in listOf(1, 20, good.lastIndex)) {
            file.writeBytes(good.copyOf().also { it[position] = (it[position] + 1).toByte() })
            problemOf { keyFile.read() }
        }
        file.writeBytes(good)
        assertThat(keyFile.read()).isEqualTo(secret)
    }

    @Test
    fun `hex digits are the same in every language`() {
        val before = Locale.getDefault()
        try {
            for (language in listOf("en", "ar-EG", "bn-BD", "hi-IN", "fa-IR")) {
                Locale.setDefault(Locale.forLanguageTag(language))
                assertThat(byteArrayOf(0, 9, 10, 127, -128, -1).toHex()).isEqualTo("00090a7f80ff")
            }
        } finally {
            Locale.setDefault(before)
        }
    }
}
