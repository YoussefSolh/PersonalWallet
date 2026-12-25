package com.youssefsolh.personalwallet.presentation.help

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.LastExits
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashNoticeTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val exits: LastExits = mockk(relaxed = true)
    private val notes by lazy { CrashNotes(temporary.root, "App: 1.0.0 (12)\n") }
    private val notice by lazy { CrashNotice(notes, exits) }

    private fun shown() = runBlocking { notice.observe().first() }

    @Test
    fun `after a crash Home asks until the user has answered`() {
        assertThat(shown()).isNull()

        notes.write(IllegalStateException())
        assertThat(shown()!!.destination).isEqualTo(CrashReportRoute)
        assertThat(shown()).isNotNull()

        runBlocking { notice.onDismissed() }
        assertThat(shown()).isNull()
        // Under Help the report can still be sent
        assertThat(notes.isEmpty).isFalse()
    }

    @Test
    fun `a freeze or a crash in native code is noticed as well`() {
        every { exits.look() } answers { notes.write("freeze", System.currentTimeMillis(), "") }
        assertThat(shown()).isNotNull()
    }

    @Test
    fun `nothing is wrong with Home when the system does not say why the app ended`() {
        every { exits.look() } throws SecurityException()
        assertThat(shown()).isNull()
    }
}
