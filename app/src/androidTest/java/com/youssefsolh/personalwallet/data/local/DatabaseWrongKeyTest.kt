package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the app does with a database it cannot open depends on why it cannot open it, see [DatabaseRecovery].
 * SQLCipher's native library does not run on the JVM, so only a device shows how it reports a wrong key,
 * and whether it still reads the files of the version before.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseWrongKeyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = context.getDatabasePath(TEST_DB)

    @Before
    fun loadLibrary() = System.loadLibrary("sqlcipher")

    @After
    fun deleteDatabase() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun aWrongKeyIsRecognisedAndLeavesTheFileAsItIs() {
        firstValue(KEY, "SELECT COUNT(*) FROM wallets")
        val before = file.readBytes()

        val error = assertThrows(SQLiteException::class.java) { firstValue(OTHER_KEY, "SELECT COUNT(*) FROM wallets") }

        assertThat(DatabaseRecovery.isUndecryptable(error)).isTrue()
        assertThat(file.readBytes()).isEqualTo(before)
        assertThat(firstValue(KEY, "SELECT COUNT(*) FROM wallets")).isEqualTo("0")
    }

    @Test
    fun anotherErrorIsNotTakenForAWrongKey() {
        val error = assertThrows(SQLiteException::class.java) { firstValue(KEY, "SELECT name FROM no_such_table") }

        assertThat(DatabaseRecovery.isUndecryptable(error)).isFalse()
    }

    /** The file in the test's assets was written with SQLCipher 4.6.1, at version 10 of the schema. */
    @Test
    fun aDatabaseOfAnOlderSqlCipherOpensWithItsKey() {
        file.parentFile?.mkdirs()
        InstrumentationRegistry.getInstrumentation().context.assets.open("sqlcipher-4.6.1.db").use { old ->
            file.outputStream().use { old.copyTo(it) }
        }

        assertThat(firstValue(KEY, "SELECT name FROM wallets")).isEqualTo("Written by 4.6.1")
    }

    private fun firstValue(key: ByteArray, query: String): String {
        val database = WalletDatabase.buildDatabase(context, SupportOpenHelperFactory(key), TEST_DB)
        try {
            return database.openHelper.writableDatabase.query(query).use { cursor ->
                cursor.moveToFirst()
                cursor.getString(0)
            }
        } finally {
            database.close()
        }
    }

    private companion object {
        const val TEST_DB = "wrong-key-test"

        /** Made up for this test. The app's own keys are random bytes, which may include zeros. */
        val KEY = ByteArray(32) { it.toByte() }
        val OTHER_KEY = ByteArray(32) { (it + 1).toByte() }
    }
}
