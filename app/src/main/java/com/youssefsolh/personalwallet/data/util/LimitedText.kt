package com.youssefsolh.personalwallet.data.util

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Like [readUpTo], for UTF-8 text. */
fun InputStream.readTextUpTo(maxBytes: Int, beforeEachPiece: () -> Unit = {}): String? =
    readUpTo(maxBytes, beforeEachPiece)?.toString(Charsets.UTF_8.name())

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
