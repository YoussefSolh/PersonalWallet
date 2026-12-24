package com.youssefsolh.personalwallet.speed

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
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
            check(System.nanoTime() < end) { "Still waiting. The database was asked for ${recorded.take()}" }
            // The clock only goes on with this, and a search waits for a pause in the typing
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MILLISECONDS)
            Thread.sleep(1)
        }
        return runBlocking { result.await() }
    }

    @Test
    fun `show me`() {
        val places = Places(activity.get(), data)
        recorded.take()
        val seen = mutableSetOf<String>()
        val plain = runBlocking { database.openHelper.writableDatabase }
        for (place in places.all) {
            run { places.visit(place) }
            recorded.take()
            val times = List(3) {
                val began = System.nanoTime()
                run { places.visit(place) }
                (System.nanoTime() - began) / 1_000_000
            }
            val statements = recorded.take()
            println("PLACE|${place.name}|${statements.size / 3.0}|${times.sorted()[1]}|" +
                statements.groupingBy { it.table }.eachCount().entries.joinToString { "${it.key} ${it.value / 3.0}" })
            statements.filter { seen.add(it.toString()) }.forEach { statement ->
                println("SQL|$statement")
                statement.plan(plain).forEach { println("PLAN|    $it") }
            }
        }
        assertThat(seen).isNotEmpty()
    }

    private companion object {
        const val OWNER = "alex"
    }
}
