package com.youssefsolh.personalwallet.domain.util

import org.junit.Assert.assertThrows
import org.junit.Test

class JsonNestingTest {

    private fun assertRefused(json: String) {
        assertThrows(IllegalArgumentException::class.java) { requireShallow(json) }
    }

    @Test
    fun `what the app writes and reads is let through`() {
        requireShallow("")
        requireShallow("""{"wallets": [{"id": "a", "name": "b"}, {"id": "c"}], "rates": {"USD": 1}}""")
        requireShallow("[".repeat(20) + "]".repeat(20))
    }

    @Test
    fun `many records next to each other are not deep`() {
        requireShallow("[" + """{"id": [1]},""".repeat(50_000) + "{}]")
    }

    @Test
    fun `one level too many is refused, whichever brackets they are`() {
        assertRefused("[".repeat(21))
        assertRefused("""{"a":""".repeat(21))
        assertRefused("""[{"a":""".repeat(11))
        // Closing what was never opened does not make room
        assertRefused("]".repeat(50) + "[".repeat(21))
    }

    @Test
    fun `brackets in what the user wrote do not count`() {
        requireShallow("""{"description": "${"[{(".repeat(100)}"}""")
        requireShallow("""{"description": "a quote \" and ${"[".repeat(100)}"}""")
        // A backslash at the end of the text: the quotation mark after it does close the text
        assertRefused("""{"description": "C:\\", "a": ${"[".repeat(30)}""")
    }

    @Test(timeout = 5_000)
    fun `it takes no room on the stack, however deep the text is`() {
        val deep = "[".repeat(5_000_000)
        val shallow = "[]".repeat(5_000_000)
        var outcome: Throwable? = null
        val thread = Thread(null, {
            outcome = runCatching {
                assertRefused(deep)
                requireShallow(shallow)
            }.exceptionOrNull()
        }, "little stack", 64 * 1024)
        thread.start()
        thread.join()
        outcome?.let { throw it }
    }
}
