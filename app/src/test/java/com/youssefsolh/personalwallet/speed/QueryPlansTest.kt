package com.youssefsolh.personalwallet.speed

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dao.TransactionQuery
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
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
 *
 * What SQLite knows about the data changes its plans. It learns it once a month, see RoomDataMaintenance, so each
 * plan is looked at without that knowledge and with it.
 */
@RunWith(RobolectricTestRunner::class)
class QueryPlansTest {

    private class Query(val name: String, val sql: String)

    private val database = WalletDatabase.buildDatabase(ApplicationProvider.getApplicationContext())
    private val sqlite: SupportSQLiteDatabase get() = database.openHelper.writableDatabase
    private val data = TenYears(1_798_110_000_000L)

    @Before
    fun fill() = runBlocking { data.insertInto(database, OWNER) }

    @After
    fun close() = database.close()

    /** These look at every transaction there is, and may. */
    private val readsAll = mapOf(
        "TransactionDao.getAllTransactions" to "a backup needs all of them",
        "TransactionDao.reassignUser" to "a restore moves all of them",
        "TransactionDao.deleteAllTransactionsForUser" to "all of them are to go",
        "ImportDao.getUsedWalletIds" to "only when an import is undone",
        "ImportDao.getUsedCategoryIds" to "only when an import is undone",
        "EntryHistoryDao.getDescriptions" to "with the first letter of a description, and then it is kept",
        "OwnerDao.lastChanges" to "at the first start after an update from an old version, and when all data is deleted",
        "OwnerDao.observeUse" to "not really: it stops after a few, because it only counts up to a number",
        "CategoryDao.deleteForGood" to "once a month, in the background"
    )

    @Test
    fun `no query looks at all transactions without a reason`() {
        val queries = queriesInTheCode()
        // Or the test no longer finds them
        assertThat(queries.size).isGreaterThan(70)
        assertThat(readsAll.keys - queries.map { it.name }.toSet()).isEmpty()

        for (knowsTheData in listOf(false, true)) {
            if (knowsTheData) sqlite.execSQL("ANALYZE")
            val slow = queries.mapNotNull { query ->
                val plan = planOf(SimpleSQLiteQuery(query.sql))
                if (plan.any { looksAtAllTransactions(it, query.sql) }) query.name to plan else null
            }.toMap()
            assertWithMessage("Queries that need an index, or a reason in readsAll (SQLite knows the data: $knowsTheData)")
                .that(slow - readsAll.keys).isEmpty()
            // This also shows that the test would notice
            assertWithMessage("Queries that no longer look at everything").that(readsAll.keys - slow.keys).isEmpty()
        }
    }

    @Test
    fun `what one wallet is asked for does not read the others`() = forEachStateOfKnowledge { state ->
        val filters = listOf(
            TransactionFilter(walletId = WALLET),
            TransactionFilter(walletId = WALLET, start = 1L, end = 2L),
            TransactionFilter(walletId = WALLET, type = TransactionType.EXPENSE, categoryIds = setOf("a", "b"), text = "tea")
        )
        for (filter in filters) {
            val query = TransactionQuery(OWNER, filter, idsByNote = setOf("x"))
            for (sql in listOf(query.rows(limit = 200), query.rows(limit = null), query.amounts())) {
                val plan = planOf(sql)
                assertWithMessage("$state, $filter").that(plan.none { looksAtAllTransactions(it, sql.sql) }).isTrue()
                assertWithMessage("$state, $filter: $plan").that(plan.count { "WalletId=?" in it }).isEqualTo(2)
            }
        }
    }

    @Test
    fun `what was paid with a debit card is found without looking at the rest`() = forEachStateOfKnowledge { state ->
        val query = TransactionQuery(OWNER, TransactionFilter(type = TransactionType.EXPENSE, debitCardId = "a", start = 1L, end = 2L, onlyInReports = true))
        for (sql in listOf(query.rows(limit = 200), query.amounts())) {
            val plan = planOf(sql)
            assertWithMessage("$state: $plan").that(plan.first()).contains("index_transactions_debitCardId (debitCardId=?")
        }
    }

    /** Few transactions have a tag, and the index has those together. */
    @Test
    fun `a tag is found without looking at what has none`() = forEachStateOfKnowledge { state ->
        val filters = listOf(
            TransactionFilter(tagSpellings = setOf("a")),
            TransactionFilter(tagSpellings = setOf("a", "A"), walletId = WALLET, start = 1L, end = 2L, text = "tea")
        )
        for (filter in filters) {
            val query = TransactionQuery(OWNER, filter)
            for (sql in listOf(query.rows(limit = 200), query.rows(limit = null), query.amounts())) {
                val plan = planOf(sql)
                assertWithMessage("$state, $filter: $plan").that(plan.first()).contains("index_transactions_tags (tags>?")
            }
        }
    }

    /** Whatever the filter, the list is read from its newest entry on, and stops when a page is full. */
    @Test
    fun `a page of the list is not sorted first`() = forEachStateOfKnowledge { state ->
        val filters = listOf(
            TransactionFilter(),
            TransactionFilter(type = TransactionType.INCOME),
            TransactionFilter(categoryIds = setOf("a", "b")),
            TransactionFilter(start = 1L, end = 2L),
            TransactionFilter(text = "tea", textCategoryIds = setOf("a"))
        )
        for (filter in filters) {
            val plan = planOf(TransactionQuery(OWNER, filter, idsByNote = setOf("x")).rows(limit = 200))
            assertWithMessage("$state, $filter: $plan").that(plan.first()).contains("index_transactions_userId_timestamp (userId=?")
            // Only entries of the same moment are put in order
            assertWithMessage("$state, $filter: $plan").that(plan).doesNotContain("USE TEMP B-TREE FOR ORDER BY")
        }
    }

    private fun forEachStateOfKnowledge(check: (String) -> Unit) {
        check("SQLite knows nothing of the data")
        sqlite.execSQL("ANALYZE")
        check("SQLite knows the data")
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

    private fun planOf(query: SupportSQLiteQuery): List<String> =
        sqlite.query(SimpleSQLiteQuery("EXPLAIN QUERY PLAN ${query.sql}", arrayOfNulls(query.argCount))).use { row ->
            buildList { while (row.moveToNext()) add(row.getString(row.getColumnIndexOrThrow("detail"))) }
        }

    /** From the source, so that a new query is looked at from its first day on. */
    private fun queriesInTheCode(): List<Query> = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
        QUERY.findAll(file.readText()).map { found ->
            val (long, short, name) = found.destructured
            Query("${file.nameWithoutExtension}.$name", long.ifEmpty { short })
        }
    }.toList()

    private companion object {
        const val OWNER = "alex"
        const val WALLET = "any wallet"

        /** The SQL in its quotes, and the name of the function below it. */
        val QUERY = Regex("""@Query\(\s*(?:"{3}(.*?)"{3}|"([^"]*)")\s*\)\s*(?:@\w+[^\n]*\s+)*(?:suspend )?fun (\w+)""", RegexOption.DOT_MATCHES_ALL)
    }
}
