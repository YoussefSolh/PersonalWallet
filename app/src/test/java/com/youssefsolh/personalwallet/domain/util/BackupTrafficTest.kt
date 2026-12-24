package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class BackupTrafficTest {

    private val traffic = BackupTraffic()
    private val events = mutableListOf<String>()

    @Test
    fun `a stop waits for what is on its way, and nothing else sets out before it is over`() = runTest {
        val arrived = CompletableDeferred<Unit>()
        launch {
            traffic.move {
                events += "one sets out"
                arrived.await()
                events += "one arrives"
            }
        }
        runCurrent()
        launch {
            traffic.stop {
                events += "nothing moves"
                delay(1_000)
                events += "over"
            }
        }
        runCurrent()
        assertThat(traffic.isStopping).isTrue()
        launch { traffic.move { events += "another sets out" } }
        runCurrent()
        assertThat(events).containsExactly("one sets out")

        arrived.complete(Unit)
        advanceUntilIdle()
        assertThat(events).containsExactly("one sets out", "one arrives", "nothing moves", "over", "another sets out").inOrder()
        assertThat(traffic.isStopping).isFalse()
    }

    @Test
    fun `without a stop nobody waits for anybody`() = runTest {
        val arrived = CompletableDeferred<Unit>()
        var moving = 0
        val jobs = List(10) {
            launch {
                traffic.move {
                    moving++
                    arrived.await()
                }
            }
        }
        runCurrent()
        assertThat(moving).isEqualTo(10)
        arrived.complete(Unit)
        jobs.joinAll()
    }

    @Test
    fun `a stop that is given up, or that fails, leaves the way free`() = runTest {
        val arrived = CompletableDeferred<Unit>()
        launch { traffic.move { arrived.await() } }
        runCurrent()
        val stop = launch { traffic.stop { events += "nothing moves" } }
        runCurrent()
        stop.cancelAndJoin()
        assertThat(events).isEmpty()
        assertThat(traffic.isStopping).isFalse()
        assertThat(traffic.move { "arrived" }).isEqualTo("arrived")

        arrived.complete(Unit)
        val failed = runCatching { traffic.stop { throw IOException("no connection") } }
        assertThat(failed.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(traffic.isStopping).isFalse()
        assertThat(traffic.move { "arrived" }).isEqualTo("arrived")
        assertThat(traffic.stop { "stopped" }).isEqualTo("stopped")
    }

    @Test
    fun `two stops take turns, and neither waits for ever`() = runTest {
        listOf("one", "two").forEach { name ->
            launch {
                traffic.stop {
                    events += "$name begins"
                    delay(1_000)
                    events += "$name ends"
                }
            }
        }
        advanceUntilIdle()
        assertThat(events).containsExactly("one begins", "one ends", "two begins", "two ends").inOrder()
    }
}
