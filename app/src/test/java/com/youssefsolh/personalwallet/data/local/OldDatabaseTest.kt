package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Updates a database of version 6, the one on phones from before there were releases. Its tables may look different
 * from the ones in the repository, see [KnownTable].
 */
@RunWith(RobolectricTestRunner::class)
class OldDatabaseTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file: File = context.getDatabasePath(NAME)
    private val opened = mutableListOf<WalletDatabase>()

    @Before
    fun makeOldDatabase() {
        file.parentFile!!.mkdirs()
        val tables = JSONObject(File("schemas/${WalletDatabase::class.java.name}/6.json").readText())
            .getJSONObject("database").getJSONArray("entities")
        old {
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                execSQL(table.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
            }
            version = 6
        }
    }

    @After
    fun close() = opened.forEach { it.close() }

    /** The file as the old version left it, without Room. */
    private fun <T> old(use: SQLiteDatabase.() -> T): T = SQLiteDatabase.openOrCreateDatabase(file, null).use(use)

    private fun SQLiteDatabase.insertEverything() {
        execSQL("INSERT INTO wallets (id, userId, name, balance, currency, createdAt, updatedAt, isDeleted) VALUES ('w', 'u', 'Cash', '12.50', 'LBP', 1, 2, 0)")
        execSQL("INSERT INTO wallets (id, userId, name, balance, currency, createdAt, updatedAt, isDeleted) VALUES ('e', 'u', 'Trip', '0', 'EUR', 1, 2, 0)")
        execSQL(
            "INSERT INTO transactions (id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, " +
                "relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted, original_currency, default_currency, " +
                "amount_in_default_currency, exchange_rate) VALUES ('t', 'u', '89500', 'TRANSFER', 'Кофе', 'c', 'w', 'e', 0, 0, NULL, 3, 3, 3, 0, 'LBP', 'USD', '1', '89500')"
        )
        execSQL("INSERT INTO categories (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted) VALUES ('c', 'u', 'Food', 'F', '#fff', 'EXPENSE', 0, 1, 1, 1, 0)")
        insertCurrencies()
    }

    private fun SQLiteDatabase.insertCurrencies() {
        for ((code, rate, isDefault) in listOf(Triple("USD", "1.0", 1), Triple("LBP", "89500.0", 0), Triple("EUR", "0.92", 0))) {
            execSQL(
                "INSERT INTO currencies (code, name, symbol, exchange_rate_to_default, is_default, is_system_currency, is_manual_rate, " +
                    "created_at, updated_at, last_rate_update) VALUES ('$code', '$code!', '$', $rate, $isDefault, $isDefault, 0, 4, 5, NULL)"
            )
        }
    }

    private fun update(): WalletDatabase = WalletDatabase.buildDatabase(context, name = NAME).also { opened += it }

    private fun WalletDatabase.rows(query: String): List<List<String?>> = openHelper.writableDatabase.query(query).use { row ->
        buildList { while (row.moveToNext()) add(List(row.columnCount) { row.getString(it) }) }
    }

    private fun assertThatEverythingIsThere(database: WalletDatabase) {
        assertThat(database.rows("SELECT id, name, balance, currency, updatedAt FROM wallets ORDER BY id"))
            .containsExactly(listOf("e", "Trip", "0", "EUR", "2"), listOf("w", "Cash", "12.50", "LBP", "2")).inOrder()
        // What arrived is worked out from the rates: 89,500 pounds are a dollar, and that is 0.92 euros
        assertThat(database.rows("SELECT amount, description, fromWalletId, toWalletId, destination_amount, timestamp FROM transactions"))
            .containsExactly(listOf("89500", "Кофе", "w", "e", "0.92", "3"))
        assertThat(database.rows("SELECT name FROM categories WHERE id = 'c'")).containsExactly(listOf("Food"))
        assertThat(database.rows("SELECT code, name, exchange_rate_to_default, is_default, last_rate_update FROM currencies ORDER BY code")).containsExactly(
            listOf("EUR", "EUR!", "0.92", "0", null), listOf("LBP", "LBP!", "89500.0", "0", null), listOf("USD", "USD!", "1.0", "1", null)
        ).inOrder()
    }

    @Test
    fun `a database as the repository knows it is updated`() {
        old { insertEverything() }
        assertThatEverythingIsThere(update())
    }

    @Test
    fun `tables that look different get the known form and keep what is in them`() {
        old {
            execSQL("DROP TABLE currencies")
            // Another order, a rate that is a number, a missing column, one more, and an index
            execSQL(
                "CREATE TABLE currencies (symbol TEXT NOT NULL, name TEXT NOT NULL, code TEXT NOT NULL PRIMARY KEY, " +
                    "exchange_rate_to_default REAL NOT NULL, is_default INTEGER NOT NULL, is_system_currency INTEGER NOT NULL, " +
                    "is_manual_rate INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, " +
                    "last_rate_update INTEGER, country TEXT)"
            )
            execSQL("CREATE INDEX index_currencies_is_default ON currencies (is_default)")
            execSQL("ALTER TABLE wallets ADD COLUMN color TEXT")
            execSQL("CREATE INDEX index_transactions_timestamp ON transactions (timestamp)")
            insertEverything()
        }
        val database = update()
        assertThatEverythingIsThere(database)
        assertThat(database.rows("SELECT name FROM sqlite_master WHERE name LIKE '%_known' OR name = 'index_currencies_is_default'")).isEmpty()
    }

    @Test
    fun `a column that is missing gets a value that makes sense`() {
        old {
            execSQL("DROP TABLE currencies")
            execSQL("CREATE TABLE currencies (code TEXT NOT NULL PRIMARY KEY, name TEXT, exchange_rate_to_default TEXT, is_default INTEGER NOT NULL)")
            execSQL("INSERT INTO currencies VALUES ('USD', NULL, NULL, 1)")
        }
        val (row) = update().rows("SELECT name, symbol, exchange_rate_to_default, is_default, is_manual_rate, created_at > 1700000000000 FROM currencies")
        assertThat(row).containsExactly("", "", "1", "1", "0", "1").inOrder()
    }

    @Test
    fun `when the update can't be done the old database stays as it was`() {
        old {
            execSQL("DROP TABLE currencies")
            // Without a key there can be the same currency twice, and nobody knows which one counts
            execSQL("CREATE TABLE currencies (code TEXT NOT NULL, name TEXT NOT NULL)")
            execSQL("INSERT INTO currencies VALUES ('USD', 'Dollar'), ('USD', 'Another dollar')")
            execSQL("INSERT INTO wallets (id, userId, name, balance, currency, createdAt, updatedAt, isDeleted) VALUES ('w', 'u', 'Cash', '12.50', 'USD', 1, 2, 0)")
        }
        assertThrows(Exception::class.java) { update().openHelper.writableDatabase }
        opened.forEach { it.close() }
        old {
            assertThat(version).isEqualTo(6)
            val count = rawQuery("SELECT (SELECT COUNT(*) FROM currencies), (SELECT COUNT(*) FROM wallets)", null)
            count.use { it.moveToFirst(); assertThat(listOf(it.getInt(0), it.getInt(1))).containsExactly(2, 1).inOrder() }
        }
    }

    private companion object {
        const val NAME = "old_database"
    }
}
