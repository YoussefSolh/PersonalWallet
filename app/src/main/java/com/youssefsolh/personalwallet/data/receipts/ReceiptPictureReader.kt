package com.youssefsolh.personalwallet.data.receipts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.receipt.PictureReader
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReading
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Looks at the photo of a receipt, on the device: first for a QR code of a tax office, and without one for what is
 * printed. The picture is only in memory, and of what was read nothing is written down anywhere.
 */
class ReceiptPictureReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val setting: ReceiptReading
) : PictureReader {

    override suspend fun read(jpeg: ByteArray): PictureContents {
        if (!BuildConfig.READS_RECEIPTS || !setting.isOn.first()) return PictureContents()
        return withContext(Dispatchers.Default) {
            // Who has waited that long has typed the amount by then
            withTimeoutOrNull(TIME_LIMIT_MS) {
                try {
                    contentsOf(jpeg) { ensureActive() }
                } catch (_: OutOfMemoryError) {
                    PictureContents()
                }
            }
        } ?: PictureContents()
    }

    private fun contentsOf(jpeg: ByteArray, mayGoOn: () -> Unit): PictureContents {
        // Half the size is enough for most receipts, and takes a quarter of the time and the memory
        var picture = greyOf(jpeg, step = 2) ?: return PictureContents()
        var code = QrCodes.find(picture, mayGoOn)
        val isSmall = PageLines(picture).run {
            find(mayGoOn)
            letterHeight < READABLE_LETTER
        }
        if (isSmall || code == null) {
            val whole = greyOf(jpeg, step = 1) ?: return PictureContents()
            code = code ?: QrCodes.find(whole, mayGoOn)
            if (isSmall) picture = whole
        }
        val codes = listOfNotNull(code)
        if (!BuildConfig.READS_PRINTED_RECEIPTS || codes.any(ReceiptReader::isReceiptCode)) return PictureContents(codes)
        return PictureContents(codes, ReceiptNetworks.load(context)?.read(picture, mayGoOn).orEmpty())
    }

    /** Line by line, so that the colors of the whole picture are not there twice. Every [step]th pixel is taken. */
    private fun greyOf(jpeg: ByteArray, step: Int): GreyPicture? {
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
            return GreyPicture(picture.width, picture.height, pixels)
        } finally {
            picture.recycle()
        }
    }

    private companion object {
        const val TIME_LIMIT_MS = 20_000L

        /** In pixels. The networks have learned with lines of about that size. */
        const val READABLE_LETTER = 15f
    }
}
