package com.youssefsolh.personalwallet.data.remote.rates

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.testutil.LocalServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import java.io.IOException
import java.io.OutputStream
import java.math.BigDecimal
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/** Against a server on this computer that answers as badly as a server can. In real time, because the network is. */
class OpenExchangeRateSourceTest {

    private val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))

    @After
    fun stop() = server.close()

    /** Lets the server answer one request with [answer], and asks it. */
    private fun source(timeLimitMillis: Long = 10_000, answer: (OutputStream) -> Unit): OpenExchangeRateSource {
        thread(isDaemon = true) {
            try {
                server.accept().use { connection ->
                    val request = connection.getInputStream().bufferedReader()
                    while (request.readLine().orEmpty().isNotEmpty()) Unit
                    answer(connection.getOutputStream())
                }
            } catch (e: IOException) {
                // The app hung up, or the test is over
            }
        }
        return OpenExchangeRateSource("http://127.0.0.1:${server.localPort}/latest", timeLimitMillis)
    }

    private fun OutputStream.send(text: String) {
        write(text.toByteArray())
        flush()
    }

    private val ok = "HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n"

    @Test
    fun `the rates are read`() {
        val rates = runBlocking {
            source { it.send(ok + """{"result":"success","rates":{"USD":1,"EUR":0.92}}""") }.latestRates().getOrThrow()
        }
        assertThat(rates).containsExactly("USD", BigDecimal("1"), "EUR", BigDecimal("0.92"))
    }

    @Test(timeout = 20_000)
    fun `an answer that is too long is not read to its end`() {
        var sent = 0L
        val result = runBlocking {
            source {
                it.send(ok + "{\"result\":\"")
                val piece = "x".repeat(16 * 1024)
                while (true) {
                    it.send(piece)
                    sent += piece.length
                }
            }.latestRates()
        }
        assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
        // 256 KB, and what was under way in the buffers of both sides
        assertThat(sent).isLessThan(50L * 1024 * 1024)
    }

    @Test(timeout = 20_000)
    fun `an answer that trickles in is given up on when the time is up`() {
        val start = System.nanoTime()
        val result = runBlocking {
            source(timeLimitMillis = 300) {
                it.send(ok)
                while (true) {
                    it.send(" ")
                    Thread.sleep(20)
                }
            }.latestRates()
        }
        assertThat(result.exceptionOrNull()).isInstanceOf(SocketTimeoutException::class.java)
        assertThat((System.nanoTime() - start) / 1_000_000).isLessThan(5_000)
    }

    @Test(timeout = 20_000)
    fun `a server that says nothing is given up on as well`() {
        val result = runBlocking { source(timeLimitMillis = 300) { Thread.sleep(15_000) }.latestRates() }
        assertThat(result.exceptionOrNull()).isInstanceOf(SocketTimeoutException::class.java)
    }

    @Test(timeout = 20_000)
    fun `whoever stops waiting for the answer can go on at once`() = runBlocking {
        val asked = CompletableDeferred<Unit>()
        val source = source {
            asked.complete(Unit)
            Thread.sleep(15_000)
        }
        val job = launch(Dispatchers.Default) { source.latestRates() }
        asked.await()
        withTimeout(5_000) { job.cancelAndJoin() }
    }

    @Test
    fun `the app asks this service and no other that it may point to`() {
        LocalServer().use { other ->
            other.answer(200, """{"result":"success","rates":{"USD":1,"EUR":0.92}}""")
            val result = runBlocking {
                source { it.send("HTTP/1.1 302 Found\r\nLocation: ${other.address}/latest\r\nConnection: close\r\n\r\n") }.latestRates()
            }
            assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
            assertThat(other.requests).isEmpty()
        }
    }

    @Test
    fun `an error of the server is a failure`() {
        val result = runBlocking { source { it.send("HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\n\r\n") }.latestRates() }
        assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
    }
}
