package com.youssefsolh.personalwallet.data.receipts

import android.content.Context
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * The files with which printed receipts are read, see scripts/make_receipt_networks.py. The build leaves them out when
 * gradle.properties says so. A file that is missing or not the one that belongs here counts as none.
 */
internal object ReceiptNetworks {
    private const val TAG = "ReceiptNetworks"
    private const val LARGEST_FILE = 1_000_000

    private const val LATIN = "43388d126a789269c11d080d9ab23f65f2331d337111428b071e5a5495d53be5"
    private const val ARABIC = "f73114e2e9d4356af03b672d819791d426b5fb1cbff46aac4d476b3776b922b5"

    fun load(context: Context): PrintedText? = open { context.assets.open("receipts/$it") }

    fun open(file: (name: String) -> InputStream): PrintedText? = try {
        PrintedText(latin = network(file("latin.net"), LATIN), arabic = network(file("arabic.net"), ARABIC))
    } catch (e: IOException) {
        Log.w(TAG, "The files for reading receipts are not there", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "The files for reading receipts are damaged", e)
        null
    }

    private fun network(stream: InputStream, checksum: String): LineNetwork {
        val file = stream.use { it.readUpTo(LARGEST_FILE) }
        val found = MessageDigest.getInstance("SHA-256").digest(file).joinToString("") { "%02x".format(Locale.ROOT, it) }
        require(found == checksum) { "Not the file that belongs here" }
        return LineNetwork.of(file)
    }

    private fun InputStream.readUpTo(most: Int): ByteArray {
        val file = ByteArrayOutputStream()
        val piece = ByteArray(16_384)
        while (file.size() <= most) {
            val count = read(piece)
            if (count < 0) break
            file.write(piece, 0, count)
        }
        return file.toByteArray()
    }
}
