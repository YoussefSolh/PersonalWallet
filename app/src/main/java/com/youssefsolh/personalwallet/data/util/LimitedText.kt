package com.youssefsolh.personalwallet.data.util

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Reads the stream to its end as UTF-8 text, or returns null as soon as there turn out to be
 * more than [maxBytes] bytes. [beforeEachPiece] can end the reading earlier, by failing.
 */
fun InputStream.readTextUpTo(maxBytes: Int, beforeEachPiece: () -> Unit = {}): String? {
    val text = ByteArrayOutputStream()
    val piece = ByteArray(PIECE_BYTES)
    while (true) {
        beforeEachPiece()
        val length = read(piece)
        if (length < 0) return text.toString(Charsets.UTF_8.name())
        if (text.size() + length > maxBytes) return null
        text.write(piece, 0, length)
    }
}

private const val PIECE_BYTES = 64 * 1024
