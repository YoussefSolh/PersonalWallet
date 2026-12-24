package com.youssefsolh.personalwallet.testutil

import android.database.Cursor
import android.os.CancellationSignal
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.util.Collections

/**
 * Writes down what the app asks the database for, so that a test can count it. What Room and SQLite do for themselves
 * is left out: watching for changes, transactions and the like.
 */
class RecordedDatabase : SupportSQLiteOpenHelper.Factory {

    /** One statement as it was run, and how many [rows] a query gave. */
    class Statement(sql: String, val rows: Int) {
        val sql = sql.trim().replace(Regex("\\s+"), " ")
    }

    private val recorded = Collections.synchronizedList(mutableListOf<Statement>())

    /** What was asked for since the last time. */
    fun take(): List<Statement> = synchronized(recorded) { recorded.toList().also { recorded.clear() } }

    private fun isOfTheApp(sql: String) = OF_THE_APP.containsMatchIn(sql) && "room_" !in sql

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        return object : SupportSQLiteOpenHelper by helper {
            override val writableDatabase get() = Recording(helper.writableDatabase)
            override val readableDatabase get() = Recording(helper.readableDatabase)
        }
    }

    private inner class Recording(private val database: SupportSQLiteDatabase) : SupportSQLiteDatabase by database {
        override fun query(query: String): Cursor = query(SimpleSQLiteQuery(query))
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor = query(SimpleSQLiteQuery(query, bindArgs))
        override fun query(query: SupportSQLiteQuery): Cursor = record(query, database.query(query))
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor =
            record(query, database.query(query, cancellationSignal))

        private fun record(query: SupportSQLiteQuery, cursor: Cursor): Cursor {
            // Counting runs the query, which the app is about to do anyway
            if (isOfTheApp(query.sql)) recorded += Statement(query.sql, cursor.count)
            return cursor
        }

        override fun compileStatement(sql: String): SupportSQLiteStatement {
            val statement = database.compileStatement(sql)
            fun <T> record(result: T): T {
                if (isOfTheApp(sql)) recorded += Statement(sql, rows = 0)
                return result
            }
            return object : SupportSQLiteStatement by statement {
                override fun execute() = record(statement.execute())
                override fun executeUpdateDelete() = record(statement.executeUpdateDelete())
                override fun executeInsert() = record(statement.executeInsert())
            }
        }
    }

    private companion object {
        val OF_THE_APP = Regex("^\\s*(SELECT|INSERT|UPDATE|DELETE|WITH)\\b", RegexOption.IGNORE_CASE)
    }
}
