package com.youssefsolh.personalwallet.speed

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.testdata.TenYears
import com.youssefsolh.personalwallet.testdata.insertInto
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * How SQLite goes about every query in the code, with twenty thousand transactions in the database. One that looks at
 * all of them takes about a hundred times as long as one that finds its rows by an index, and nobody notices while
 * their own data is still small.
 */
@RunWith(RobolectricTestRunner::class)
class QueryPlansTest {

    private class Query(val name: String, val sql: String)

    private val database = WalletDatabase.buildDatabase(ApplicationProvider.getApplicationContext())
    private val sqlite: SupportSQLiteDatabase get() = database.openHelper.writableDatabase

    @Before
    fun fill() = runBlocking { TenYears(1_798_110_000_000L).insertInto(database, "alex") }

    @After
    fun close() = database.close()

    /**
     * These look at every transaction there is, and may:
     */
    private val readsAll = mapOf(
        "getAllTransactions" to "a backup and the monthly check need all of them",
        "reassignUser" to "a restore moves all of them",
        "deleteAllTransactionsForUser" to "all data is to go",
        "deleteForGood" to "once a month, in the background",
        "getUsedWalletIds" to "only when an import is undone",
        "getUsedCategoryIds" to "only when an import is undone",
        "getDescriptions" to "with the first letter of a description, then it is kept"
    )

    @Test
    fun `no query looks at all transactions without a reason`() {
        val queries = queriesInTheCode()
        // Or the test no longer finds them
        assertThat(queries.size).isGreaterThan(70)
        assertThat(readsAll.keys - queries.map { it.name }.toSet()).isEmpty()

        // What SQLite knows about the data changes its plans. It learns it once a month, see RoomDataMaintenance
        for (knowsTheData in listOf(false, true)) {
            if (knowsTheData) sqlite.execSQL("ANALYZE")
            val slow = queries.mapNotNull { query ->
                val plan = planOf(query.sql)
                if (plan.any { looksAtAllTransactions(it, query.sql) }) query.name to plan else null
            }.toMap()
            assertWithMessage("Queries that need an index, or a reason in readsAll (with statistics: $knowsTheData)")
                .that(slow - readsAll.keys).isEmpty()
            // This also shows that the test would notice
            assertWithMessage("Queries that don't look at everything any more").that(readsAll.keys - slow.keys).isEmpty()
        }
    }

    /** The step of a plan that goes through the table from end to end, or through all that one owner has, which is the same. */
    private fun looksAtAllTransactions(step: String, sql: String): Boolean {
        // Older versions of SQLite say "SCAN TABLE transactions"
        val what = step.replace(" TABLE ", " ")
        val isOwnerOnly = what.startsWith("SEARCH transactions") && what.endsWith("(userId=?)")
        // In the order of the index it is enough to read the first ones
        val stopsEarly = "LIMIT" in sql && "ORDER BY timestamp DESC" in sql
        return what.startsWith("SCAN transactions") || isOwnerOnly && !stopsEarly
    }

    private fun planOf(sql: String): List<String> = sqlite.query("EXPLAIN QUERY PLAN $sql").use { row ->
        buildList { while (row.moveToNext()) add(row.getString(row.getColumnIndexOrThrow("detail"))) }
    }

    /** From the source, so that a new query is looked at from its first day on. */
    private fun queriesInTheCode(): List<Query> = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
        QUERY.findAll(file.readText()).map { found ->
            val (long, short, name) = found.destructured
            Query(name, long.ifEmpty { short })
        }
    }.toList()

    private companion object {
        /** The SQL in its quotes, and the name of the function below it. */
        val QUERY = Regex("""@Query\(\s*(?:"{3}(.*?)"{3}|"([^"]*)")\s*\)\s*(?:@\w+[^\n]*\s+)*(?:suspend )?fun (\w+)""", RegexOption.DOT_MATCHES_ALL)
    }
}
