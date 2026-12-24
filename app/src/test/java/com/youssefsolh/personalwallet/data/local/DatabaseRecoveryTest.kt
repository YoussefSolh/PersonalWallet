package com.youssefsolh.personalwallet.data.local

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import com.google.common.truth.Truth.assertThat
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** That SQLCipher really reports a wrong key this way is shown on a device, by DatabaseWrongKeyTest. */
@RunWith(RobolectricTestRunner::class)
class DatabaseRecoveryTest {

    private val wrongKey = SQLiteNotADatabaseException("file is not a database (code 26): , while compiling: SELECT 1")

    @Test
    fun `a wrong key is recognised, however deep it is wrapped`() {
        assertThat(DatabaseRecovery.isUndecryptable(wrongKey)).isTrue()
        assertThat(DatabaseRecovery.isUndecryptable(IllegalStateException(RuntimeException(wrongKey)))).isTrue()
    }

    @Test
    fun `other errors are not taken for a wrong key`() {
        val others = listOf(
            SQLiteException("no such table: wallets (code 1)"),
            SQLiteDatabaseCorruptException("database disk image is malformed (code 11)"),
            IllegalStateException("A migration from 11 to 10 was required but not found."),
            // The text alone says nothing about the key: it may come from a file that is no database at all
            IllegalArgumentException("file is not a database"),
            RuntimeException()
        )

        others.forEach { assertThat(DatabaseRecovery.isUndecryptable(it)).isFalse() }
    }
}
