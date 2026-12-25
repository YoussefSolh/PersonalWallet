package com.youssefsolh.personalwallet.data.crash

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
class LastExitsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notes = CrashNotes(CrashNotes.folder(context), "App: 1.0.0 (12)\n", now = { NOON + 60_000 })
    private val exits = LastExits(context, notes)

    private fun appWasUpdated(time: Long) {
        val app = context.packageManager.getPackageInfo(context.packageName, 0).apply { lastUpdateTime = time }
        shadowOf(context.packageManager).installPackage(app)
    }

    @Before
    fun setup() = appWasUpdated(NOON - 1_000_000)

    private fun appEnded(reason: Int, time: Long = NOON, importance: Int = IMPORTANCE_FOREGROUND, status: Int = 0, trace: String? = null) {
        val exit = ApplicationExitInfoBuilder.newBuilder()
            .setReason(reason)
            .setTimestamp(time)
            .setImportance(importance)
            .setStatus(status)
            .setDescription("Input dispatching timed out, Rent for Alex")
        if (trace != null) exit.setTraceInputStream(trace.byteInputStream())
        shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(exit.build())
    }

    @Test
    fun `a freeze becomes a note with the places of the main thread`() {
        appEnded(ApplicationExitInfo.REASON_ANR, trace = FREEZE)
        exits.look()
        assertThat(notes.report()).isEqualTo(
            """
            Time: 2025-12-24 12:00 UTC
            App: 1.0.0 (12)
            What: freeze

              at java.lang.Object.wait(Native method)
              at com.example.Wallets.access${'$'}load-impl(Wallets.kt:42)
              at a.b.c.d(SourceFile:7)
              at x.y.<init>(R8${'$'}${'$'}SyntheticClass:0)
            """.trimIndent()
        )
    }

    @Test
    fun `a crash in native code becomes a note without the report of the system`() {
        appEnded(ApplicationExitInfo.REASON_CRASH_NATIVE, status = 11, trace = "\"main\"\n  at memory.dump(Alex:1)\n")
        exits.look()
        assertThat(notes.report()).endsWith("What: crash in native code, signal 11")
    }

    @Test
    fun `a lack of memory counts only while the app was in use`() {
        appEnded(ApplicationExitInfo.REASON_LOW_MEMORY, importance = IMPORTANCE_CACHED)
        exits.look()
        assertThat(notes.isEmpty).isTrue()

        appEnded(ApplicationExitInfo.REASON_LOW_MEMORY, time = NOON + 1)
        exits.look()
        assertThat(notes.report()).endsWith("What: lack of memory")
    }

    @Test
    fun `the usual ends, and crashes that have a note already, are no news`() {
        listOf(
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_EXIT_SELF, ApplicationExitInfo.REASON_OTHER
        ).forEach { appEnded(it) }
        exits.look()
        assertThat(notes.isEmpty).isTrue()
    }

    @Test
    fun `each end is looked at once, even when its note has been deleted`() {
        appEnded(ApplicationExitInfo.REASON_ANR)
        exits.look()
        notes.deleteAll()
        exits.look()
        assertThat(notes.isEmpty).isTrue()
    }

    @Test
    fun `what an earlier version did is over`() {
        appWasUpdated(NOON)
        appEnded(ApplicationExitInfo.REASON_ANR, time = NOON - 1)
        exits.look()
        assertThat(notes.isEmpty).isTrue()
    }

    private companion object {
        const val NOON = 1_766_577_600_000L // 2025-12-24 12:00 UTC

        /** Shaped like the system's report. Around the places are things that must not get into a note. */
        val FREEZE = """
            Subject: Broadcast of Intent { act=SEND dat=content://alex/1250.00 }
            ----- pid 4711 at 2025-12-24 12:00:00.000 -----
            Cmd line: com.example.wallets
            DALVIK THREADS (31):
            "Signal Catcher" daemon prio=10 tid=6 Runnable
              at not.this.One(Signal.java:1)

            "main" prio=5 tid=1 Waiting
              | group="main" sCount=1 ucsCount=0 flags=1 obj=0x72
              | state=S schedstat=( 0 0 0 ) utm=1 stm=2 core=3 HZ=100
              at java.lang.Object.wait(Native method)
              - waiting on <0x0a1b2c3d> (a java.lang.Object Alex 1250.00)
              at com.example.Wallets.access${'$'}load-impl(Wallets.kt:42)
              at a.b.c.d(SourceFile:7)
              at x.y.<init>(R8${'$'}${'$'}SyntheticClass:0)
              at something odd: Alex paid (1250.00)
              native: #00 pc 0004f1b4  /apex/libc.so (syscall+28)

            "DefaultDispatcher-worker-1" daemon prio=5 tid=22 Native
              at not.this.either(Worker.kt:2)
        """.trimIndent()
    }
}
