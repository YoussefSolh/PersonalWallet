package com.youssefsolh.personalwallet.data.receipts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.data.photos.PictureReducer
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.receipt.ReceiptContext
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReading
import com.youssefsolh.personalwallet.receipts.DrawnReceipt
import com.youssefsolh.personalwallet.testutil.TestPictures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReceiptPictureReaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2026, 12, 26).toEpochDay()
    private val sale = "t=20261213T1807&s=1284.60&fn=0000000000000000&i=00000&fp=0000000000&n=1"

    private fun reader(isOn: Boolean = true) = ReceiptPictureReader(context, object : ReceiptReading {
        override val isOn = flowOf(isOn)
        override suspend fun setOn(isOn: Boolean) = Unit
    })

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

    private fun read(jpeg: ByteArray, isOn: Boolean = true): PictureContents = runBlocking { reader(isOn).read(jpeg) }

    @Test
    fun `the code on a receipt is found, large or small`() {
        assumeTrue(BuildConfig.READS_RECEIPTS)
        assertThat(read(photoOf(sale)).codes).containsExactly(sale)
        assertThat(read(photoOf(sale, size = 170, degrees = -4f)).codes).containsExactly(sale)
    }

    @Test
    fun `an empty paper, a file that is no picture, and a reader that is turned off give nothing`() {
        assertThat(read(photoOf(null))).isEqualTo(PictureContents())
        assertThat(read(ByteArray(0))).isEqualTo(PictureContents())
        assertThat(read("no picture".encodeToByteArray())).isEqualTo(PictureContents())
        assertThat(read(photoOf(sale), isOn = false)).isEqualTo(PictureContents())
    }

    /** Drawn with the letters of Android, which the rules were not tried with when they were written. */
    @Test
    fun `printed receipts are read, and no amount and no day is wrong`() {
        assumeTrue(BuildConfig.READS_PRINTED_RECEIPTS)
        val wrong = mutableListOf<String>()
        var totals = 0
        var days = 0
        val receipts = List(RECEIPTS) { DrawnReceipt.of(it, today) }
        val times = receipts.mapIndexed { number, receipt ->
            val photo = receipt.photo(seed = number)
            measureTimeMillis {
                val contents = read(photo)
                val found = ReceiptReader().readPicture(contents, ReceiptContext(today, receipt.currency, receipt.decimals))
                if (found.amount != null) if (receipt.total?.compareTo(found.amount) == 0) totals++ else wrong += "$number: ${found.amount} instead of ${receipt.total}\n${contents.text}"
                if (found.day != null) if (found.day == receipt.day) days++ else wrong += "$number: ${found.day} instead of ${receipt.day}\n${contents.text}"
            }
        }
        println("Of $RECEIPTS receipts, ${receipts.count { it.total != null }} with a total: $totals totals and $days days read, ${times.sorted()[RECEIPTS / 2]} ms, at most ${times.max()} ms")
        assertWithMessage("$totals totals and $days days are right").that(wrong).isEmpty()
        assertThat(totals).isAtLeast(RECEIPTS / 2)
        assertThat(days).isAtLeast(RECEIPTS / 2)
    }

    @Test
    fun `it stops when nobody waits for it any more`() = runBlocking {
        assumeTrue(BuildConfig.READS_PRINTED_RECEIPTS)
        val photo = DrawnReceipt.of(3, today).photo(seed = 3, scale = 2f)
        val reading = async { reader().read(photo) }
        delay(100)
        val time = measureTimeMillis { reading.cancelAndJoin() }
        assertThat(time).isLessThan(2_000)
        try {
            reading.await()
            throw AssertionError("It went on")
        } catch (_: CancellationException) {
        }
    }

    private companion object {
        const val RECEIPTS = 60
    }
}
