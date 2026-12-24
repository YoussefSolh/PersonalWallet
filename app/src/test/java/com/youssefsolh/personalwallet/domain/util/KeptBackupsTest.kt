package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A backup is only the time it was made at. */
class KeptBackupsTest {

    private val now = 1_000L

    private fun goes(vararg own: Long, justMade: Long, doubtful: Set<Long> = emptySet()): List<Long> =
        KeptBackups.toClearAway(own.toList(), keep = 3, now = now, timeOf = { it }, isDoubtful = { it in doubtful }, isJustMade = { it == justMade })

    @Test
    fun `the newest few stay, in whatever order they are listed`() {
        assertThat(goes(300, 100, 500, 200, 400, justMade = 500)).containsExactly(200L, 100L)
        assertThat(goes(300, 500, justMade = 500)).isEmpty()
    }

    @Test
    fun `after the clock was set back the new backup stays, and those from the future go first`() {
        // They were made when the phone believed it was later than it is
        assertThat(goes(5_000, 6_000, 7_000, 1_000, justMade = 1_000)).containsExactly(5_000L)
        assertThat(goes(6_000, 7_000, 900, 950, 1_000, justMade = 1_000)).containsExactly(6_000L, 7_000L)
    }

    @Test
    fun `the backup that was just made stays although others look newer`() {
        assertThat(goes(500, 600, 700, 400, justMade = 400)).containsExactly(500L)
    }

    @Test
    fun `backups from a damaged file push out none that are good`() {
        assertThat(goes(100, 200, 300, 400, justMade = 400, doubtful = setOf(400))).isEmpty()
        assertThat(goes(100, 200, 300, 400, 500, 600, 700, justMade = 700, doubtful = setOf(400, 500, 600, 700))).containsExactly(400L)
    }

    @Test
    fun `when the file is sound again the good ones are counted without the doubtful ones between them`() {
        val doubtful = setOf(400L, 500L)
        assertThat(goes(100, 200, 300, 400, 500, 600, justMade = 600, doubtful = doubtful)).containsExactly(100L)
        assertThat(goes(200, 300, 400, 500, 600, 700, justMade = 700, doubtful = doubtful)).containsExactly(200L)
        // Three good ones have come after them
        assertThat(goes(300, 400, 500, 600, 700, 800, justMade = 800, doubtful = doubtful)).containsExactly(300L, 400L, 500L)
    }
}
