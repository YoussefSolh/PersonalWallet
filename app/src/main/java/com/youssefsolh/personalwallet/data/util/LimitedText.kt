package com.youssefsolh.personalwallet.data.util

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Like [readUpTo], for UTF-8 text. */
fun InputStream.readTextUpTo(maxBytes: Int, beforeEachPiece: () -> Unit = {}): String? =
    readUpTo(maxBytes, beforeEachPiece)?.toString(Charsets.UTF_8.name())

/** The first [count] bytes, or all there are when the stream ends before. */
fun InputStream.readBeginning(count: Int): ByteArray {
    val bytes = ByteArray(count)
    var length = 0
    while (length < count) {
        val more = read(bytes, length, count - length)
        if (more < 0) break
        length += more
    }
    return bytes.copyOf(length)
}

/**
 * Reads the stream to its end, or returns null as soon as there turn out to be more than
 * [maxBytes] bytes. [beforeEachPiece] can end the reading earlier, by failing.
 */
fun InputStream.readUpTo(maxBytes: Int, beforeEachPiece: () -> Unit = {}): ByteArrayOutputStream? {
    val content = ByteArrayOutputStream()
    val piece = ByteArray(PIECE_BYTES)
    while (true) {
        beforeEachPiece()
        val length = read(piece)
        if (length < 0) return content
        if (content.size() + length > maxBytes) return null
        content.write(piece, 0, length)
    }
}

private const val PIECE_BYTES = 64 * 1024
