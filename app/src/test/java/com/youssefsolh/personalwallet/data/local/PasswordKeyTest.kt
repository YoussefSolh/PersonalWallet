package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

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
        val key = keyFile.read()
        assertThat(String(key)).matches("x'[0-9a-f]{64}'")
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
        assertThrows(DatabaseKeyException::class.java) { keys.replacePassword() }
        assertThat(keyFile.read()).isEqualTo(other)
    }

    @Test
    fun `without a database there is nothing to make a key for`() {
        files.database.delete()
        assertThrows(Exception::class.java) { PasswordKey.derive(password, files.database) }
    }
}
