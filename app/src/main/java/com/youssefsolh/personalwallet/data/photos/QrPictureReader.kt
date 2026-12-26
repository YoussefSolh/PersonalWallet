package com.youssefsolh.personalwallet.data.photos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.zxing.BinaryBitmap
import com.google.zxing.Binarizer
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.receipt.PictureReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Finds the QR code on a receipt. It does not read what is printed. */
class QrPictureReader @Inject constructor() : PictureReader {

    override suspend fun read(jpeg: ByteArray): PictureContents = withContext(Dispatchers.Default) {
        // Half the size is enough for most codes and takes a quarter of the time
        for (step in listOf(2, 1)) {
            ensureActive()
            val code = try {
                greyOf(jpeg, step)?.let(::codeIn)
            } catch (_: OutOfMemoryError) {
                null
            }
            if (code != null) return@withContext PictureContents(codes = listOf(code))
        }
        PictureContents()
    }

    /** The first way is for uneven light, the second for a grainy picture, and the third for a pale one. */
    private fun codeIn(grey: Grey): String? =
        decode(grey) { HybridBinarizer(it) } ?: decode(grey.smooth()) { HybridBinarizer(it) } ?: decode(grey) { GlobalHistogramBinarizer(it) }

    private fun decode(grey: Grey, binarizer: (LuminanceSource) -> Binarizer): String? = try {
        val source = PlanarYUVLuminanceSource(grey.pixels, grey.width, grey.height, 0, 0, grey.width, grey.height, false)
        QRCodeReader().decode(BinaryBitmap(binarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
    } catch (_: ReaderException) {
        null
    } catch (_: RuntimeException) {
        // Something that only looks like a code can lead outside of the picture
        null
    }

    private class Grey(val width: Int, val height: Int, val pixels: ByteArray) {
        /** Every pixel is the mean of itself and its neighbors. */
        fun smooth(): Grey {
            val smooth = pixels.copyOf()
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    val place = y * width + x
                    var sum = 0
                    for (row in place - width..place + width step width) sum += grey(row - 1) + grey(row) + grey(row + 1)
                    smooth[place] = (sum / 9).toByte()
                }
            }
            return Grey(width, height, smooth)
        }

        private fun grey(place: Int): Int = pixels[place].toInt() and 0xFF
    }

    /** Line by line, so that the colors of the whole picture are not there twice. */
    private fun greyOf(jpeg: ByteArray, step: Int): Grey? {
        val options = BitmapFactory.Options().apply {
            inSampleSize = step
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val picture = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options) ?: return null
        try {
            val pixels = ByteArray(picture.width * picture.height)
            val line = IntArray(picture.width)
            for (y in 0 until picture.height) {
                picture.getPixels(line, 0, picture.width, 0, y, picture.width, 1)
                for (x in line.indices) {
                    val color = line[x]
                    pixels[y * picture.width + x] = (((color shr 16 and 0xFF) + 2 * (color shr 8 and 0xFF) + (color and 0xFF)) / 4).toByte()
                }
            }
            return Grey(picture.width, picture.height, pixels)
        } finally {
            picture.recycle()
        }
    }
}
