package com.youssefsolh.personalwallet.data.crash

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StartWatchTest {

    @get:Rule
    val temporary = TemporaryFolder()

    /** A new one for each start of the app, because the app forgets everything else when it crashes. */
    private fun watch() = StartWatch(File(temporary.root, "crash/starts"))

    @Test
    fun `two starts in a row that do not last are a loop`() {
        assertThat(watch().isStuck).isFalse()
        watch().onOpened()
        assertThat(watch().isStuck).isFalse()
        watch().onOpened()
        assertThat(watch().isStuck).isTrue()
    }

    @Test
    fun `a start that lasts begins the count anew`() {
        watch().onOpened()
        watch().apply { onOpened(); onSettled() }
        assertThat(watch().isStuck).isFalse()
        watch().onOpened()
        assertThat(watch().isStuck).isFalse()
    }

    @Test
    fun `it stays a loop until the app has lasted`() {
        repeat(5) { watch().onOpened() }
        assertThat(watch().isStuck).isTrue()
        watch().onSettled()
        assertThat(watch().isStuck).isFalse()
    }
}
