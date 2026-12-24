package com.youssefsolh.personalwallet.testutil

import android.database.Cursor
import android.os.CancellationSignal
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteProgram
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.util.Collections

/**
 * Writes down everything that Room asks the database for, so that a test can count it and look at how SQLite goes
 * about it. What Room and SQLite do for themselves is left out: watching for changes, transactions and the like.
 */
class RecordedDatabase : SupportSQLiteOpenHelper.Factory {

    /** One statement as it was run, with its values in it. */
    class Statement(val sql: String, private val values: Map<Int, Any?>) {
        val table: String? get() = TABLE.find(sql)?.groupValues?.get(1)

        /** How SQLite goes about it, a line for each step: "SEARCH transactions USING INDEX ...". */
        fun plan(database: SupportSQLiteDatabase): List<String> {
            val arguments = Array(values.keys.maxOrNull() ?: 0) { values[it + 1] }
            return database.query(SimpleSQLiteQuery("EXPLAIN QUERY PLAN $sql", arguments)).use { row ->
                buildList { while (row.moveToNext()) add(row.getString(row.getColumnIndexOrThrow("detail"))) }
            }
        }

        override fun toString() = sql.trim().replace(Regex("\\s+"), " ")
    }

    private val recorded = Collections.synchronizedList(mutableListOf<Statement>())

    /** What was asked for since the last time. */
    fun take(): List<Statement> = synchronized(recorded) { recorded.toList().also { recorded.clear() } }

    fun count(): Int = recorded.size

    private fun record(sql: String, values: Map<Int, Any?> = emptyMap()) {
        if (OF_THE_APP.containsMatchIn(sql) && "room_" !in sql) recorded += Statement(sql, values)
    }

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        return object : SupportSQLiteOpenHelper by helper {
            override val writableDatabase get() = Recording(helper.writableDatabase)
            override val readableDatabase get() = Recording(helper.readableDatabase)
        }
    }

    private inner class Recording(private val database: SupportSQLiteDatabase) : SupportSQLiteDatabase by database {
        override fun query(query: String): Cursor = database.query(query).also { record(query) }
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor = query(SimpleSQLiteQuery(query, bindArgs))
        override fun query(query: SupportSQLiteQuery): Cursor = database.query(query).also { record(query) }
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor =
            database.query(query, cancellationSignal).also { record(query) }

        private fun record(query: SupportSQLiteQuery) = record(query.sql, Values().also(query::bindTo).all)

        override fun compileStatement(sql: String): SupportSQLiteStatement {
            val statement = database.compileStatement(sql)
            val values = Values()
            return object : SupportSQLiteStatement by statement {
                override fun execute() = statement.execute().also { record(sql, values.all) }
                override fun executeUpdateDelete() = statement.executeUpdateDelete().also { record(sql, values.all) }
                override fun executeInsert() = statement.executeInsert().also { record(sql, values.all) }
                override fun bindNull(index: Int) = statement.bindNull(index).also { values.bindNull(index) }
                override fun bindLong(index: Int, value: Long) = statement.bindLong(index, value).also { values.bindLong(index, value) }
                override fun bindDouble(index: Int, value: Double) = statement.bindDouble(index, value).also { values.bindDouble(index, value) }
                override fun bindString(index: Int, value: String) = statement.bindString(index, value).also { values.bindString(index, value) }
                override fun bindBlob(index: Int, value: ByteArray) = statement.bindBlob(index, value).also { values.bindBlob(index, value) }
            }
        }
    }

    private class Values : SupportSQLiteProgram {
        private val values = mutableMapOf<Int, Any?>()
        val all: Map<Int, Any?> get() = values.toMap()

        override fun bindNull(index: Int) { values[index] = null }
        override fun bindLong(index: Int, value: Long) { values[index] = value }
        override fun bindDouble(index: Int, value: Double) { values[index] = value }
        override fun bindString(index: Int, value: String) { values[index] = value }
        override fun bindBlob(index: Int, value: ByteArray) { values[index] = value }
        override fun clearBindings() = values.clear()
        override fun close() = Unit
    }

    private companion object {
        val OF_THE_APP = Regex("^\\s*(SELECT|INSERT|UPDATE|DELETE|WITH)\\b", RegexOption.IGNORE_CASE)
        val TABLE = Regex("\\b(?:FROM|INTO|UPDATE(?:\\s+OR\\s+\\w+)?)\\s+`?(\\w+)`?", RegexOption.IGNORE_CASE)
    }
}
