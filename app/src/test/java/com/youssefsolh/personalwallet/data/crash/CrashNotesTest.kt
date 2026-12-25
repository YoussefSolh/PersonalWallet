package com.youssefsolh.personalwallet.data.crash

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class CrashNotesTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private var now = 1_766_574_192_000L // 2025-12-24 11:03:12 UTC

    private val folder by lazy { File(temporary.root, "crash") }
    private val notes by lazy { CrashNotes(folder, ABOUT, now = { now }) }

    private fun error(place: String): Throwable = IllegalStateException("Rent for Alex").apply {
        stackTrace = arrayOf(StackTraceElement("com.example.Wallets", place, "Wallets.kt", 3))
    }

    private fun hasNew(): Boolean = runBlocking { notes.hasNew.first() }

    @Test
    fun `the report says when, where and with which versions, and nothing else`() {
        notes.write(error("load"))
        assertThat(notes.report()).isEqualTo(
            """
            Time: 2025-12-24 11:03 UTC
            App: 1.0.0 (12)
            Android: 14 (API 34)
            Phone: Example One
            What: crash

            java.lang.IllegalStateException
              at com.example.Wallets.load(Wallets.kt:3)
            """.trimIndent()
        )
    }

    @Test
    fun `without a crash there is nothing to report`() {
        assertThat(notes.isEmpty).isTrue()
        assertThat(notes.report()).isEmpty()
        assertThat(hasNew()).isFalse()
    }

    @Test
    fun `the newest note comes first, and the same crash again only adds its time`() {
        notes.write(error("load"))
        now += TimeUnit.MINUTES.toMillis(2)
        notes.write(error("save"))
        now += TimeUnit.MINUTES.toMillis(2)
        notes.write(error("load"))

        val report = notes.report()

        assertThat(report).startsWith("Time: 2025-12-24 11:07, 2025-12-24 11:03 UTC\nApp: ")
        assertThat(report).contains("\n\nTime: 2025-12-24 11:05 UTC\nApp: ")
        assertThat(report.split(".load(")).hasSize(2)
    }

    @Test
    fun `only the last few notes are kept`() {
        repeat(CrashNotes.MAX_NOTES + 3) {
            now += 60_000
            notes.write(error("step$it"))
        }
        assertThat(folder.list()).hasLength(CrashNotes.MAX_NOTES)
        assertThat(notes.report()).contains(".step7(")
        assertThat(notes.report()).doesNotContain(".step2(")
    }

    @Test
    fun `old notes go, also when no new one is written`() {
        notes.write(error("load"))
        now += CrashNotes.KEEP_MILLIS
        notes.deleteOld()
        assertThat(notes.isEmpty).isFalse()

        now += 1
        notes.deleteOld()
        assertThat(notes.isEmpty).isTrue()
    }

    @Test
    fun `the user is told about a note once, and can still read it afterwards`() {
        notes.write(error("load"))
        assertThat(hasNew()).isTrue()

        notes.markSeen()
        assertThat(hasNew()).isFalse()
        assertThat(notes.report()).contains(".load(")

        notes.write(error("save"))
        assertThat(hasNew()).isTrue()
    }

    @Test
    fun `an error the app has explained itself needs no notice`() {
        notes.record(error("open"))
        assertThat(hasNew()).isFalse()
        assertThat(notes.report()).contains("What: could not start\n")
    }

    @Test
    fun `deleting leaves nothing`() {
        notes.write(error("load"))
        notes.record(error("open"))
        notes.deleteAll()
        assertThat(notes.isEmpty).isTrue()
        assertThat(hasNew()).isFalse()
    }

    @Test
    fun `when the trace can not be written, the rest of the note stays`() {
        val error = object : IOException("Rent for Alex") {
            override fun getStackTrace(): Array<StackTraceElement> = throw OutOfMemoryError()
        }
        assertThrows(OutOfMemoryError::class.java) { notes.write(error) }
        assertThat(notes.report()).startsWith("Time: 2025-12-24 11:03 UTC\nApp: 1.0.0 (12)\n")
        assertThat(notes.report()).doesNotContain("Alex")
    }

    @Test
    fun `other files in the folder are left alone`() {
        folder.mkdirs()
        File(folder, "starts").writeText("1")
        notes.write(error("load"))
        notes.deleteAll()
        assertThat(folder.list()).asList().containsExactly("starts")
    }

    private companion object {
        const val ABOUT = "App: 1.0.0 (12)\nAndroid: 14 (API 34)\nPhone: Example One\n"
    }
}
