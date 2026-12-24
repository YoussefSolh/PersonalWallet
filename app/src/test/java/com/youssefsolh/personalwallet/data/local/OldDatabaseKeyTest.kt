package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.testutil.FakeAndroidKeyStore
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.SecureRandom

/** With the real library for encrypted preferences. Only the Keystore under it is a stand-in. */
@RunWith(RobolectricTestRunner::class)
class OldDatabaseKeyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val file = OldDatabaseKey.preferencesFile(context, NAME)
    private val oldKey = OldDatabaseKey(context, AndroidKeyVault, NAME)

    @Before
    fun setup() = FakeAndroidKeyStore.install()

    @After
    fun tearDown() = FakeAndroidKeyStore.uninstall()

    /** As the app made them, except for [entry]. */
    private fun writeOldPreferences(entry: String = "db_passphrase", value: String = Base64.encodeToString(secret, Base64.NO_WRAP)) {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val preferences = EncryptedSharedPreferences.create(
            context,
            NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        check(preferences.edit().putString(entry, value).commit())
    }

    /** Whatever happens, neither the file nor the Keystore may be different afterwards. */
    private fun problemOf(read: File = file): DatabaseKeyException {
        val content = read.readBytes()
        val keys = FakeAndroidKeyStore.keys.toMap()
        val problem = assertThrows(DatabaseKeyException::class.java) { oldKey.read(read) }
        assertThat(read.readBytes()).isEqualTo(content)
        assertThat(FakeAndroidKeyStore.keys).isEqualTo(keys)
        assertThatNoCopyIsLeft()
        return problem
    }

    private fun assertThatNoCopyIsLeft() =
        assertThat(file.parentFile!!.list()!!.filter { "copy" in it }).isEmpty()

    @Test
    fun `it reads the secret and leaves everything as it was`() {
        writeOldPreferences()
        val content = file.readBytes()
        val keys = FakeAndroidKeyStore.keys.toMap()

        assertThat(oldKey.read(file)).isEqualTo(secret)
        assertThat(oldKey.read(file)).isEqualTo(secret)
        assertThat(file.readBytes()).isEqualTo(content)
        assertThat(FakeAndroidKeyStore.keys).isEqualTo(keys)
        assertThatNoCopyIsLeft()
    }

    @Test
    fun `the first versions wrote the secret with a line break at the end`() {
        writeOldPreferences(value = Base64.encodeToString(secret, Base64.DEFAULT))
        assertThat(oldKey.read(file)).isEqualTo(secret)
    }

    @Test
    fun `a file that was set aside is read too, although its name is part of the encryption`() {
        writeOldPreferences()
        val setAside = File(context.noBackupFilesDir, "$NAME.unreadable-1700000000000.xml")
        assertThat(file.renameTo(setAside)).isTrue()
        assertThat(oldKey.read(setAside)).isEqualTo(secret)
        assertThat(file.exists()).isFalse()
    }

    @Test
    fun `while the Keystore fails, no key is made, and it works again afterwards`() {
        writeOldPreferences()
        FakeAndroidKeyStore.isFailing = true
        assertThat(problemOf().mayPass).isTrue()
        FakeAndroidKeyStore.isFailing = false
        assertThat(oldKey.read(file)).isEqualTo(secret)
    }

    @Test
    fun `without its master key the file can't be read, and no other key is made`() {
        writeOldPreferences()
        FakeAndroidKeyStore.keys.clear()
        problemOf()
        assertThat(FakeAndroidKeyStore.keys).isEmpty()
    }

    @Test
    fun `a file without its keys inside is not completed`() {
        writeOldPreferences()
        val lines = file.readLines()
        for (broken in listOf("", "<map>", "<map />", lines.filterNot { "value_keyset" in it }.joinToString("\n"))) {
            file.writeText(broken)
            assertThat(problemOf().mayPass).isFalse()
        }
    }

    @Test
    fun `an empty secret counts as none, because the database would not be encrypted`() {
        writeOldPreferences(value = "")
        assertThat(problemOf().mayPass).isFalse()
    }

    @Test
    fun `a file without the secret is reported`() {
        writeOldPreferences(entry = "something_else")
        assertThat(problemOf().mayPass).isFalse()
    }

    private companion object {
        const val NAME = "encrypted_db_prefs"
    }
}
