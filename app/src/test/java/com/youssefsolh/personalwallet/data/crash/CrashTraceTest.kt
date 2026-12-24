package com.youssefsolh.personalwallet.data.crash

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

class CrashTraceTest {

    private fun trace(error: Throwable): String =
        ByteArrayOutputStream().also { CrashTrace(it).write(error) }.toString()

    private fun frame(name: String, line: Int = 7) = StackTraceElement("com.example.Wallets", name, "Wallets.kt", line)

    private fun frames(count: Int) = Array(count) { frame("step$it", it + 1) }

    /** What an error in the app could look like: names and amounts are in its text, wherever it can put them. */
    private class LostAmount(cause: Throwable? = null) : IllegalStateException("Rent of 1250.00 for Alex", cause) {
        override fun toString() = "LostAmount: Rent of 1250.00 for Alex"
        override fun getLocalizedMessage() = "Miete von 1250,00 für Alex"
    }

    @Test
    fun `it tells the kinds of the errors and their places, like a stack trace`() {
        val cause = IOException("disk")
        cause.stackTrace = arrayOf(frame("read", 12), frame("load", 30), frame("start", 5))
        val error = IllegalStateException("wallet", cause)
        error.stackTrace = arrayOf(frame("load", 33), frame("start", 5))

        assertThat(trace(error)).isEqualTo(
            """
            java.lang.IllegalStateException
              at com.example.Wallets.load(Wallets.kt:33)
              at com.example.Wallets.start(Wallets.kt:5)
            Caused by: java.io.IOException
              at com.example.Wallets.read(Wallets.kt:12)
              at com.example.Wallets.load(Wallets.kt:30)
              ... 1 more

            """.trimIndent()
        )
    }

    @Test
    fun `places without a file or a line are written as well`() {
        val error = IllegalStateException()
        error.stackTrace = arrayOf(
            StackTraceElement("a.b", "c", null, -1),
            StackTraceElement("java.lang.Thread", "sleep", "Thread.java", -2)
        )
        assertThat(trace(error)).contains("  at a.b.c(Unknown Source)\n  at java.lang.Thread.sleep(Native Method)\n")
    }

    @Test
    fun `no text of an error gets into it, neither of causes nor of suppressed errors`() {
        val error = LostAmount(IllegalArgumentException("1250.00 Alex", LostAmount(IOException("alex@example.com"))))
        error.addSuppressed(LostAmount(NumberFormatException("For input string: \"1250,00\"")))
        error.cause!!.addSuppressed(IllegalStateException("Rent", LostAmount()))

        val text = trace(error)

        assertThat(text).contains("Caused by: java.lang.IllegalArgumentException")
        assertThat(text).contains("Suppressed: ")
        assertThat(text).contains("Caused by: java.lang.NumberFormatException")
        listOf("1250", "Alex", "alex", "Rent", "Miete", "input").forEach { assertThat(text).doesNotContain(it) }
    }

    @Test
    fun `errors that are each other's cause are written once`() {
        val first = IllegalStateException("one")
        val second = IOException("two", first)
        first.initCause(second)
        second.addSuppressed(first)

        val lines = trace(first).lines().filterNot { it.startsWith("  ") }

        assertThat(lines).containsExactly(
            "java.lang.IllegalStateException", "Caused by: java.io.IOException", "Suppressed: ...", "Caused by: ...", ""
        ).inOrder()
    }

    @Test
    fun `a long chain of causes ends`() {
        var error: Throwable = IOException()
        repeat(500) { error = IllegalStateException(error) }

        val kinds = trace(error).lines().filter { "Exception" in it && !it.startsWith("  ") }

        assertThat(kinds).hasSize(CrashTrace.MAX_ERRORS)
        assertThat(trace(error)).endsWith("Caused by: ...\n")
    }

    @Test
    fun `of a deep trace the beginning and the end stay`() {
        val error = StackOverflowError()
        error.stackTrace = frames(5000)

        val text = trace(error)

        assertThat(text).contains(".step0(")
        assertThat(text).contains(".step59(Wallets.kt:60)\n  ... 4920 left out\n  at com.example.Wallets.step4980(")
        assertThat(text).contains(".step4999(")
        assertThat(text.lines()).hasSize(1 + CrashTrace.FIRST_FRAMES + 1 + CrashTrace.LAST_FRAMES + 1)
    }

    @Test
    fun `a real stack overflow can be written`() {
        fun dig(depth: Int): Int = dig(depth + 1) + 1
        val error = runCatching { dig(0) }.exceptionOrNull()!!
        assertThat(trace(error)).startsWith("java.lang.StackOverflowError\n  at ")
    }

    @Test
    fun `however long the names are, the size has a limit`() {
        fun error(cause: Throwable?) = IllegalStateException(cause).apply {
            stackTrace = Array(200) { frame("m$it" + "x".repeat(5000)) }
        }
        val text = trace(error(error(error(null))))
        assertThat(text.length).isEqualTo(CrashTrace.MAX_BYTES)
        assertThat(text.lines().maxOf { it.length }).isLessThan(400)
    }

    @Test
    fun `names that are not plain letters do not break the note`() {
        val error = IllegalStateException()
        error.stackTrace = arrayOf(frame("größe\u0000\n"))
        assertThat(trace(error)).contains("gr??e?")
    }
}
