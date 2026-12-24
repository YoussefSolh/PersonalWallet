package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirstContentTest {

    private val firstContent = FirstContent(longestWait = 5_000, pause = 500)

    /** How long something waits that begins now. */
    private suspend fun TestScope.waits(): Long {
        val before = currentTime
        firstContent.await()
        return currentTime - before
    }

    @Test
    fun `work waits until there is something to see, and a moment longer`() = runTest {
        launch {
            delay(1_200)
            firstContent.onReady()
        }
        assertThat(waits()).isEqualTo(1_700)
    }

    @Test
    fun `later it only gives way for a moment, each time the app is shown`() = runTest {
        firstContent.onReady()
        assertThat(waits()).isEqualTo(500)
        firstContent.onReady()
        assertThat(waits()).isEqualTo(500)
    }

    @Test
    fun `a locked app does not keep the work from being done`() = runTest {
        assertThat(waits()).isEqualTo(5_500)
    }
}
