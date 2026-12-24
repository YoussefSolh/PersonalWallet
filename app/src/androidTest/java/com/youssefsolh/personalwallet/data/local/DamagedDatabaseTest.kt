package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.RandomAccessFile

/**
 * What SQLCipher does with a damaged file only shows on a device, because its native library does not run on the JVM:
 * a query that reads a damaged page is the last one that works. The check for damage must not be such a query, because
 * the user is told to make a copy of what is still there.
 */
@RunWith(AndroidJUnit4::class)
class DamagedDatabaseTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = context.getDatabasePath(TEST_DB)

    @Before
    fun loadLibrary() = System.loadLibrary("sqlcipher")

    @After
    fun deleteDatabase() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun damageIsFoundAndTheRestCanStillBeRead() {
        withDatabase { database ->
            assertThat(RoomDataMaintenance(database).tidyUp(NOW)).isTrue()
            database.openHelper.writableDatabase.execSQL("CREATE TABLE filler (text TEXT)")
            repeat(20) { database.openHelper.writableDatabase.execSQL("INSERT INTO filler VALUES (hex(zeroblob(2000)))") }
        }
        RandomAccessFile(file, "rw").use {
            it.seek(it.length() - PAGE_BYTES + 100)
            it.write(ByteArray(64))
        }

        withDatabase { database ->
            assertThat(RoomDataMaintenance(database).tidyUp(NOW)).isFalse()
            assertThat(database.openHelper.writableDatabase.count("wallets")).isEqualTo(0)
            assertThat(database.openHelper.writableDatabase.count("categories")).isGreaterThan(0)
        }
        assertThat(file.exists()).isTrue()
    }

    private fun SupportSQLiteDatabase.count(table: String): Int = query("SELECT COUNT(*) FROM $table").use {
        it.moveToFirst()
        it.getInt(0)
    }

    private fun withDatabase(block: suspend (WalletDatabase) -> Unit) {
        val database = WalletDatabase.buildDatabase(context, SupportOpenHelperFactory(ByteArray(32) { it.toByte() }), TEST_DB)
        try {
            runBlocking { block(database) }
        } finally {
            database.close()
        }
    }

    private companion object {
        const val TEST_DB = "damaged-test"
        const val PAGE_BYTES = 4096
        const val NOW = 1_775_000_000_000L
    }
}
