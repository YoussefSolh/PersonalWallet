package com.youssefsolh.personalwallet.data.receipts

import com.google.zxing.BinaryBitmap
import com.google.zxing.Binarizer
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** Finds the QR code on a picture. */
internal object QrCodes {

    /** The first way is for uneven light, the second for a grainy picture, and the third for a pale one. */
    fun find(picture: GreyPicture, mayGoOn: () -> Unit = {}): String? =
        decode(picture) { HybridBinarizer(it) }
            ?: mayGoOn().let { decode(smooth(picture)) { HybridBinarizer(it) } }
            ?: mayGoOn().let { decode(picture) { GlobalHistogramBinarizer(it) } }

    private fun decode(picture: GreyPicture, binarizer: (LuminanceSource) -> Binarizer): String? = try {
        val source = PlanarYUVLuminanceSource(picture.pixels, picture.width, picture.height, 0, 0, picture.width, picture.height, false)
        QRCodeReader().decode(BinaryBitmap(binarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
    } catch (_: ReaderException) {
        null
    } catch (_: RuntimeException) {
        // Something that only looks like a code can lead outside of the picture
        null
    }

    /** Every pixel is the mean of itself and its neighbors. */
    private fun smooth(picture: GreyPicture): GreyPicture {
        val width = picture.width
        val pixels = picture.pixels.copyOf()
        for (y in 1 until picture.height - 1) {
            for (x in 1 until width - 1) {
                val place = y * width + x
                var sum = 0
                for (row in place - width..place + width step width) sum += picture[row - 1] + picture[row] + picture[row + 1]
                pixels[place] = (sum / 9).toByte()
            }
        }
        return GreyPicture(width, picture.height, pixels)
    }
}
