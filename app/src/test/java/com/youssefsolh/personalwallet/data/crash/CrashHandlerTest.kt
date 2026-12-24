package com.youssefsolh.personalwallet.data.crash

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CrashHandlerTest {

    private val written = mutableListOf<Throwable>()
    private val passedOn = mutableListOf<Throwable>()
    private val next = Thread.UncaughtExceptionHandler { _, error -> passedOn += error }
    private val error = IllegalStateException()

    @Test
    fun `it writes a note and passes the error on`() {
        CrashHandler(next, written::add).uncaughtException(Thread.currentThread(), error)
        assertThat(written).containsExactly(error)
        assertThat(passedOn).containsExactly(error)
    }

    @Test
    fun `the error is passed on when no note can be written, whatever the reason`() {
        listOf(java.io.IOException("disk full"), OutOfMemoryError(), StackOverflowError()).forEach { problem ->
            CrashHandler(next) { throw problem }.uncaughtException(Thread.currentThread(), error)
        }
        assertThat(passedOn).containsExactly(error, error, error)
    }

    @Test
    fun `when writing the note crashes as well, it does not start again`() {
        lateinit var handler: CrashHandler
        var attempts = 0
        handler = CrashHandler(next) {
            attempts++
            handler.uncaughtException(Thread.currentThread(), IllegalArgumentException())
        }
        handler.uncaughtException(Thread.currentThread(), error)
        assertThat(attempts).isEqualTo(1)
        assertThat(passedOn).hasSize(2)
    }

    @Test
    fun `it also works where there was no handler before`() {
        CrashHandler(null, written::add).uncaughtException(Thread.currentThread(), error)
        assertThat(written).containsExactly(error)
    }
}
