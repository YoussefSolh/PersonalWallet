package com.youssefsolh.personalwallet.data.photos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.testutil.TestPictures
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QrPictureReaderTest {
    private val sale = "t=20261213T1807&s=1284.60&fn=0000000000000000&i=00000&fp=0000000000&n=1"

    /** A receipt that lies a little crooked on a table, as the app stores a photo of it. */
    private fun photoOf(text: String?, size: Int = 300, degrees: Float = 7f): ByteArray {
        val photo = Bitmap.createBitmap(1500, 2200, Bitmap.Config.ARGB_8888)
        Canvas(photo).apply {
            drawColor(Color.DKGRAY)
            rotate(degrees, 750f, 1100f)
            val paper = Bitmap.createBitmap(1000, 1800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(225, 222, 215)) }
            if (text != null) {
                val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
                for (y in 0 until size) for (x in 0 until size) if (code[x, y]) paper.setPixel(350 + x, 1300 + y, Color.rgb(50, 50, 55))
            }
            drawBitmap(paper, 250f, 200f, null)
        }
        return PictureReducer.reduce(TestPictures.source(TestPictures.jpeg(photo)))
    }

    private fun read(jpeg: ByteArray): PictureContents = runBlocking { QrPictureReader().read(jpeg) }

    @Test
    fun `the code on a receipt is found, large or small`() {
        assertThat(read(photoOf(sale)).codes).containsExactly(sale)
        assertThat(read(photoOf(sale, size = 170, degrees = -4f)).codes).containsExactly(sale)
    }

    @Test
    fun `a receipt without a code, and a file that is no picture, hold nothing`() {
        assertThat(read(photoOf(null))).isEqualTo(PictureContents())
        assertThat(read(ByteArray(0))).isEqualTo(PictureContents())
        assertThat(read("no picture".encodeToByteArray())).isEqualTo(PictureContents())
    }
}
