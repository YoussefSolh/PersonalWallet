package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** To get small again, the whole file is written anew. SQLCipher has to encrypt it with the same key as before. */
@RunWith(AndroidJUnit4::class)
class EmptiedDatabaseTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = context.getDatabasePath(TEST_DB)

    @Before
    fun loadLibrary() = System.loadLibrary("sqlcipher")

    @After
    fun deleteDatabase() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun theFileGetsSmallAgainAndStaysEncrypted() {
        withDatabase { database ->
            with(database.openHelper.writableDatabase) {
                execSQL("CREATE TABLE filler (text TEXT)")
                repeat(300) { execSQL("INSERT INTO filler VALUES (hex(zeroblob(2000)))") }
                execSQL("DELETE FROM filler")
            }
            val sizeBefore = file.length()
            RoomDataMaintenance(database).forgetSizes()
            assertThat(file.length()).isLessThan(sizeBefore / 2)
        }
        // The first bytes of every database that is not encrypted
        assertThat(String(file.readBytes(), Charsets.ISO_8859_1)).doesNotContain("SQLite format 3")

        withDatabase { database ->
            assertThat(RoomDataMaintenance(database).tidyUp(now = 1_775_000_000_000L)).isTrue()
            val categories = database.openHelper.writableDatabase.query("SELECT COUNT(*) FROM categories")
                .use { if (it.moveToFirst()) it.getInt(0) else 0 }
            assertThat(categories).isGreaterThan(0)
        }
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
        const val TEST_DB = "emptied-test"
    }
}
