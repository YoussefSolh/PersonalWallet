package com.youssefsolh.personalwallet.speed

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.WalletApplication
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dataStore
import com.youssefsolh.personalwallet.di.DatabaseModule
import com.youssefsolh.personalwallet.testdata.Places
import com.youssefsolh.personalwallet.testdata.TenYears
import com.youssefsolh.personalwallet.testdata.insertInto
import com.youssefsolh.personalwallet.testutil.RecordedDatabase
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** What the screens ask the database for when somebody has used the app for ten years. */
@RunWith(RobolectricTestRunner::class)
@Config(application = WalletApplication::class)
class ScreensAfterTenYearsTest {

    private val app: WalletApplication = ApplicationProvider.getApplicationContext()
    private val recorded = RecordedDatabase()
    private val database = WalletDatabase.buildDatabase(app, recorded)
    private val data = TenYears(System.currentTimeMillis())

    /** Only created and never shown, so it does nothing by itself. It is there for the view models that Hilt makes. */
    private val activity by lazy {
        Robolectric.buildActivity(MainActivity::class.java, Intent.makeMainActivity(ComponentName(app, MainActivity::class.java))).create()
    }
    private val places by lazy { Places(activity.get(), data) }

    @Before
    fun fillTheApp() {
        mockkObject(DatabaseModule, WorkManager.Companion)
        every { DatabaseModule.provideWalletDatabase(any()) } returns database
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        runBlocking {
            app.dataStore.edit { it[stringPreferencesKey("data_owner")] = OWNER }
            data.insertInto(database, OWNER)
        }
    }

    @After
    fun close() {
        activity.close()
        unmockkObject(DatabaseModule, WorkManager.Companion)
        database.close()
    }

    /** Runs [work] as the app would, on the main thread, and returns when it is done. */
    private fun <T> run(work: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.Main.immediate).async { work() }
        val end = System.nanoTime() + 60_000_000_000
        while (!result.isCompleted) {
            check(System.nanoTime() < end) { "Still waiting. The database was asked for ${recorded.take().map { it.sql }}" }
            // The clock only goes on with this, and a search waits for a pause in the typing
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MILLISECONDS)
            Thread.sleep(1)
        }
        return runBlocking { result.await() }
    }

    /** What the app clears away after its start is no question of a screen. It would count for whichever is open just then. */
    private fun waitForTheChores() = run {
        withTimeout(30_000) {
            while (recorded.take().none { LAST_CHORE in it.sql }) delay(20)
        }
    }

    /**
     * How many questions each place asks the database until it has what it shows. The numbers are what it takes today
     * and a few more. A screen that reads the currencies for each row of a list asks hundreds.
     */
    private fun limits(): Map<Places.Place, Int> = with(places) {
        mapOf(
            // The bell and the notice each look at what is planned for the next weeks
            home to 88,
            transactions to 14, moreTransactions to 75, searchOften to 30, searchRare to 30, searchNothing to 30,
            filterCategory to 18, filterMuch to 18, busyWallet to 14, quietWallet to 14,
            reportOfMonth to 18, reportOfYear to 18, reportOfAllTime to 18,
            planning to 32, debts to 8, form to 12, typing to 14
        )
    }

    /** These can't do without looking at every transaction. */
    private fun readsAll() = with(places) { setOf(searchOften, searchRare, searchNothing, reportOfAllTime, typing) }

    @Test
    fun `no screen asks the database more than it has to`() {
        val limits = limits()
        assertThat(limits.keys).containsExactlyElementsIn(places.all)
        waitForTheChores()
        for (place in places.all) {
            // What is only done once in the life of the app does not count
            run { places.visit(place) }
            recorded.take()
            run { places.visit(place) }
            val statements = recorded.take()
            val kinds = statements.groupingBy { it.sql }.eachCount().entries.sortedByDescending { it.value }
            assertWithMessage("${place.name}:\n${kinds.joinToString("\n") { "${it.value} x ${it.key}" }}\n")
                .that(statements.size).isAtMost(limits.getValue(place))

            val rows = statements.sumOf { it.rows }
            if (place !in readsAll()) {
                assertWithMessage("Rows for ${place.name}").that(rows).isLessThan(TenYears.ENTRIES / 2)
            }
        }
    }

    private companion object {
        const val OWNER = "alex"

        /** Looks for files of photos that nothing needs any more. */
        const val LAST_CHORE = "SELECT DISTINCT fileName FROM attachments"
    }
}
