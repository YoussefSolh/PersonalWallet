package com.youssefsolh.personalwallet.testutil

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/**
 * A web server on this machine for testing real requests. It gives the answers it was told, one
 * for each request in turn, and remembers what it was asked.
 */
class LocalServer : AutoCloseable {

    class Request(val method: String, target: String, private val headers: Map<String, String>, val body: ByteArray) {
        val path: String = target.substringBefore('?')
        val query: Map<String, String> = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }
            .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

        fun header(name: String): String? = headers[name.lowercase()]
    }

    private class Answer(
        val status: Int,
        val body: ByteArray,
        val headers: Map<String, String>,
        val waitMillis: Long = 0,
        /** Hangs up after that many bytes of the request's body, without an answer. */
        val hangUpAfter: Int? = null
    )

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val answers = LinkedBlockingQueue<Answer>()

    val address = "http://127.0.0.1:${socket.localPort}"
    val requests = CopyOnWriteArrayList<Request>()

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val connection = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching { connection.use { serve(it) } }
            }
        }
    }

    fun answer(status: Int, body: String = "", headers: Map<String, String> = emptyMap()) {
        answers += Answer(status, body.toByteArray(), headers)
    }

    fun answerLate(waitMillis: Long) {
        answers += Answer(200, ByteArray(0), emptyMap(), waitMillis = waitMillis)
    }

    fun hangUp(afterBytes: Int = Int.MAX_VALUE) {
        answers += Answer(0, ByteArray(0), emptyMap(), hangUpAfter = afterBytes)
    }

    private fun serve(connection: Socket) {
        val input = connection.getInputStream()
        val (method, target) = line(input).split(' ')
        val headers = generateSequence { line(input).ifEmpty { null } }
            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val answer = answers.poll() ?: Answer(500, "no answer was prepared".toByteArray(), emptyMap())
        val length = headers["content-length"]?.toInt() ?: 0
        requests += Request(method, target, headers, body = read(input, minOf(length, answer.hangUpAfter ?: length)))
        if (answer.hangUpAfter != null) {
            connection.setSoLinger(true, 0)
            return
        }
        Thread.sleep(answer.waitMillis)
        val head = buildString {
            append("HTTP/1.1 ${answer.status} Status\r\nConnection: close\r\nContent-Length: ${answer.body.size}\r\n")
            answer.headers.forEach { (name, value) -> append("$name: $value\r\n") }
            append("\r\n")
        }
        connection.getOutputStream().apply {
            write(head.toByteArray())
            write(answer.body)
            flush()
        }
    }

    private fun line(input: InputStream): String {
        val text = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            if (byte < 0 || byte == '\n'.code) return text.toString("UTF-8").trimEnd('\r')
            text.write(byte)
        }
    }

    private fun read(input: InputStream, length: Int): ByteArray {
        val body = ByteArray(length)
        var filled = 0
        while (filled < length) {
            val count = input.read(body, filled, length - filled)
            if (count < 0) break
            filled += count
        }
        return body.copyOf(filled)
    }

    override fun close() = socket.close()
}
