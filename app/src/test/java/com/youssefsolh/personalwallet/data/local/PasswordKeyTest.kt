package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** With a file that the real SQLCipher has written. That it opens with the key as well is in DatabaseKeyTest, on a phone. */
@RunWith(RobolectricTestRunner::class)
class PasswordKeyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = DatabaseFiles(context)
    private val vault = FakeKeyVault()
    private val keyFile = DatabaseKeyFile(files.key, vault)
    private val keys = DatabaseKeyStore(files, vault, readOldKey = { it.readBytes() })

    /** The one in DatabaseWrongKeyTest, made up for the file. */
    private val password = ByteArray(32) { it.toByte() }

    /** What Java by itself makes of it. All bytes are below 128, so the way through text changes nothing. */
    private val key: ByteArray by lazy {
        val characters = CharArray(password.size) { password[it].toInt().toChar() }
        val salt = files.database.readBytes().copyOf(16)
        keyNotation(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(PBEKeySpec(characters, salt, 256_000, 256)).encoded)
    }

    @Before
    fun putFilesInPlace() {
        listOf(files.database, files.key, files.oldKey).forEach { it.parentFile!!.mkdirs() }
        File("src/androidTest/assets/sqlcipher-4.6.1.db").copyTo(files.database)
        files.oldKey.writeBytes(password)
    }

    @Test
    fun `a password is told from a key`() {
        assertThat(PasswordKey.isPassword(password)).isTrue()
        assertThat(PasswordKey.isPassword("x'0123'".toByteArray())).isTrue()
        assertThat(PasswordKey.isPassword(keyNotation(password))).isFalse()
    }

    @Test
    fun `the key takes the place of the password, which stays in the old file`() {
        keyFile.write(password)
        keys.replacePassword()
        assertThat(String(keyFile.read())).isEqualTo(String(key))
        assertThat(files.oldKey.readBytes()).isEqualTo(password)

        // Once is enough
        val before = files.key.readBytes()
        keys.replacePassword()
        assertThat(files.key.readBytes()).isEqualTo(before)
    }

    @Test
    fun `a password that is not the one of the file stays as it is`() {
        val other = ByteArray(32) { (it + 1).toByte() }
        keyFile.write(other)
        files.oldKey.writeBytes(other)
        assertThrows(DatabaseKeyException::class.java) { keys.replacePassword() }
        assertThat(keyFile.read()).isEqualTo(other)
    }

    /** The first page is damaged, or was written with other settings, or by someone else just then. */
    @Test
    fun `a first page that does not fit changes nothing`() {
        keyFile.write(password)
        val before = files.key.readBytes()
        val sound = files.database.readBytes()
        for (position in listOf(0, 15, 16, 2_000, 4_031, 4_032, 4_095)) {
            files.database.writeBytes(sound.copyOf().also { it[position] = (it[position] + 1).toByte() })
            assertThrows(DatabaseKeyException::class.java) { keys.replacePassword() }
            assertWithMessage("byte $position").that(files.key.readBytes()).isEqualTo(before)
        }
        files.database.writeBytes(sound.copyOf(4_095))
        assertThrows(IOException::class.java) { keys.replacePassword() }
        assertThat(files.key.readBytes()).isEqualTo(before)
        assertThat(vault.keys).hasSize(1)
    }

    @Test
    fun `without a database there is nothing to make a key for`() {
        files.database.delete()
        assertThrows(Exception::class.java) { PasswordKey.derive(password, files.database) }
    }

    /** Ends the app at one of its calls to the Keystore, before or after the Keystore has done what was asked. */
    private class StoppingVault(private val vault: KeyVault, private var calls: Int, private val isDone: Boolean) : KeyVault {
        class Stopped : Error()

        private fun <T> call(work: () -> T): T {
            if (calls-- > 0) return work()
            if (isDone) work()
            throw Stopped()
        }

        override fun find(alias: String) = call { vault.find(alias) }
        override fun create(alias: String) = call { vault.create(alias) }
        override fun delete(alias: String) = call { vault.delete(alias) }
    }

    @Test
    fun `the app can be stopped anywhere on the way`() {
        var stops = 0
        for (isDone in listOf(false, true)) {
            for (calls in 0..5) {
                files.key.delete()
                keyFile.write(password)
                try {
                    DatabaseKeyStore(files, StoppingVault(vault, calls, isDone), { it.readBytes() }).replacePassword()
                } catch (_: StoppingVault.Stopped) {
                    stops++
                }
                assertThat(String(keyFile.read())).isAnyOf(String(password), String(key))

                keys.replacePassword()
                assertThat(String(keyFile.read())).isEqualTo(String(key))
            }
        }
        // It reads the old one, makes a key, encrypts with it and reads the new one back
        assertThat(stops).isEqualTo(2 * 4)
    }

    @Test
    fun `without room for the new file the old one stays`() {
        keyFile.write(password)
        val before = files.key.readBytes()
        val unfinished = File("${files.key.path}.new").toPath()
        // Everything that is written there meets a full disk
        Files.createSymbolicLink(unfinished, Paths.get("/dev/full"))
        val problem = assertThrows(DatabaseKeyException::class.java) { keys.replacePassword() }
        assertThat(problem).hasCauseThat().isInstanceOf(IOException::class.java)
        assertThat(files.key.readBytes()).isEqualTo(before)
        assertThat(keyFile.read()).isEqualTo(password)
        assertThat(vault.keys).hasSize(1)
        assertThat(Files.exists(unfinished, LinkOption.NOFOLLOW_LINKS)).isFalse()
    }

    /** What the start of the app does: one copy after the other, until one fits. */
    private fun opens(readOldKey: (File) -> ByteArray): Boolean = try {
        DatabaseKeyStore(files, vault, readOldKey, pause = {}).useKey { secret ->
            if (String(secret) !in listOf(String(password), String(key))) throw DatabaseKeyException("Does not fit", mayPass = false)
        }
        true
    } catch (e: DatabaseKeyException) {
        false
    }

    /** The phone may lose power before the Keystore has stored for good what it made last. */
    @Test
    fun `the data does not depend on the newest key of the Keystore`() {
        val oldKeys = listOf<(File) -> ByteArray>(
            { file: File -> file.readBytes() },
            { file: File -> throw DatabaseKeyException("Could not read ${file.name}") }
        )
        for (readOldKey in oldKeys) {
            files.key.delete()
            vault.keys.clear()
            keyFile.write(password)
            val aliases = vault.keys.keys.toSet()
            runCatching { DatabaseKeyStore(files, vault, readOldKey).replacePassword() }
            (vault.keys.keys - aliases).forEach { vault.keys.remove(it) }
            assertThat(opens(readOldKey)).isTrue()
        }
    }

    @Test
    fun `the password only makes way while the old key file holds it as well`() {
        val oldKeys = mapOf<String, (File) -> ByteArray>(
            "can't be read" to { file: File -> throw DatabaseKeyException("Could not read ${file.name}") },
            "holds another one" to { _: File -> ByteArray(32) { (it + 1).toByte() } }
        )
        keyFile.write(password)
        for ((state, readOldKey) in oldKeys) {
            DatabaseKeyStore(files, vault, readOldKey).replacePassword()
            assertWithMessage(state).that(keyFile.read()).isEqualTo(password)
        }
        files.oldKey.delete()
        keys.replacePassword()
        assertWithMessage("is not there").that(keyFile.read()).isEqualTo(password)
    }
}
