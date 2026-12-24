package com.youssefsolh.personalwallet.data.local

import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * A table the way the app knows it, and the way back to that form.
 *
 * Database version 6 is on phones from before there were releases. Not all the files it was built from are in the
 * repository, so nobody can be sure what its tables look like there. One more column or an index would be enough for
 * Room to refuse the database after the update.
 */
internal class KnownTable(private val name: String, private vararg val columns: Column) {

    /**
     * [fallback] is what a row gets that has nothing here, as SQL. Without one the column may be empty. The first
     * column of a table is its key.
     */
    class Column(val name: String, val type: String, val fallback: String?)

    /** What SQLite says about a column. */
    private data class Shape(val type: String, val notNull: Boolean, val isKey: Boolean)

    /** Does nothing to a table that is as it should be. Of any other one, everything the app knows is kept. */
    fun restore(db: SupportSQLiteDatabase) {
        val found = shapeOf(db)
        val wanted = columns.associate { it.name to Shape(it.type, it.fallback != null, it === columns.first()) }
        if (found == wanted && !hasIndex(db)) return
        Log.w(TAG, "$name does not look as expected. Its columns: $found")

        val definitions = columns.joinToString { "`${it.name}` ${it.type}" + if (it.fallback != null) " NOT NULL" else "" }
        val values = columns.joinToString { column ->
            val value = if (column.name in found) "CAST(`${column.name}` AS ${column.type})" else "NULL"
            if (column.fallback != null) "COALESCE($value, ${column.fallback})" else value
        }
        db.execSQL("CREATE TABLE `${name}_known` ($definitions, PRIMARY KEY(`${columns.first().name}`))")
        db.execSQL("INSERT INTO `${name}_known` (${columns.joinToString { "`${it.name}`" }}) SELECT $values FROM `$name`")
        // Its indices go with it
        db.execSQL("DROP TABLE `$name`")
        db.execSQL("ALTER TABLE `${name}_known` RENAME TO `$name`")
    }

    private fun shapeOf(db: SupportSQLiteDatabase): Map<String, Shape> =
        db.query("PRAGMA table_info(`$name`)").use { row ->
            val (column, type, notNull, key) = listOf("name", "type", "notnull", "pk").map(row::getColumnIndexOrThrow)
            buildMap {
                while (row.moveToNext()) {
                    put(row.getString(column), Shape(row.getString(type).uppercase(), row.getInt(notNull) != 0, row.getInt(key) != 0))
                }
            }
        }

    /** Whether somebody made an index. SQLite makes one of its own for every key, which does not count. */
    private fun hasIndex(db: SupportSQLiteDatabase): Boolean =
        db.query("SELECT 1 FROM sqlite_master WHERE type = 'index' AND tbl_name = ? AND sql IS NOT NULL", arrayOf(name))
            .use { it.moveToFirst() }

    companion object {
        private const val TAG = "KnownTable"
        private const val NOW = "(CAST(strftime('%s', 'now') AS INTEGER) * 1000)"

        private fun text(name: String, fallback: String? = "''") = Column(name, "TEXT", fallback)
        private fun number(name: String, fallback: String? = "0") = Column(name, "INTEGER", fallback)
        private fun maybeText(name: String) = text(name, fallback = null)

        /** As in app/schemas, file 6.json. */
        val VERSION_6 = listOf(
            KnownTable(
                "wallets",
                text("id"), text("userId"), text("name"), text("balance", "'0'"), text("currency", "'USD'"),
                number("createdAt", NOW), number("updatedAt", NOW), number("isDeleted")
            ),
            KnownTable(
                "transactions",
                text("id"), text("userId"), text("amount", "'0'"), text("type", "'EXPENSE'"), text("description"),
                text("categoryId"), maybeText("fromWalletId"), maybeText("toWalletId"), number("isDebt"), number("debtSettled"),
                maybeText("relatedTransactionId"), number("timestamp", NOW), number("createdAt", NOW), number("updatedAt", NOW),
                number("isDeleted"), text("original_currency", "'USD'"), text("default_currency", "'USD'"),
                text("amount_in_default_currency", "'0'"), text("exchange_rate", "'1'")
            ),
            KnownTable(
                "categories",
                text("id"), text("userId"), text("name"), text("icon"), text("color"), text("type", "'EXPENSE'"),
                number("isDefault"), number("isCustom"), number("createdAt", NOW), number("updatedAt", NOW), number("isDeleted")
            ),
            KnownTable(
                "currencies",
                text("code"), text("name"), text("symbol"), text("exchange_rate_to_default", "'1'"), number("is_default"),
                number("is_system_currency"), number("is_manual_rate"), number("created_at", NOW), number("updated_at", NOW),
                number("last_rate_update", fallback = null)
            )
        )
    }
}
