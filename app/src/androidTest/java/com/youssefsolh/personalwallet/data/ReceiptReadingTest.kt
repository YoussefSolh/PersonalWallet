package com.youssefsolh.personalwallet.data

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.data.receipts.ReceiptPictureReader
import com.youssefsolh.personalwallet.domain.receipt.ReceiptContext
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReading
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.receipts.DrawnReceipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import kotlin.system.measureTimeMillis

/** Reading a photo of a receipt on a device: in time, and without more memory than a small phone gives an app. */
@RunWith(AndroidJUnit4::class)
class ReceiptReadingTest {
    private val today = LocalDays.number(System.currentTimeMillis())
    private val reader = ReceiptPictureReader(InstrumentationRegistry.getInstrumentation().targetContext, object : ReceiptReading {
        override val isOn = flowOf(true)
        override suspend fun setOn(isOn: Boolean) = Unit
    })

    /** [scale] 2 is about the size in which the app keeps photos. */
    private fun read(number: Int, scale: Float) = runBlocking {
        val receipt = DrawnReceipt.of(number, today)
        val photo = receipt.photo(seed = number, scale)
        System.gc()
        val runtime = Runtime.getRuntime()
        fun used() = runtime.totalMemory() - runtime.freeMemory()
        val before = used()
        var most = before
        val watch = launch(Dispatchers.IO) {
            while (isActive) {
                most = maxOf(most, used())
                delay(20)
            }
        }
        var amount: BigDecimal? = null
        val time = measureTimeMillis {
            amount = ReceiptReader().readPicture(reader.read(photo), ReceiptContext(today, receipt.currency, receipt.decimals)).amount
        }
        watch.cancel()
        Log.i("ReceiptReadingTest", "Receipt $number, ${receipt.language}, size $scale: $time ms, ${(most - before) / 1_000_000} MB more than before, read $amount of ${receipt.total}")
        amount?.let { assertThat(it).isEquivalentAccordingToCompareTo(receipt.total) }
        assertThat(time).isLessThan(25_000)
        assertThat(most - before).isLessThan(64_000_000)
        amount
    }

    @Test
    fun receiptsAreReadInTimeAndInLittleMemory() {
        assumeTrue(BuildConfig.READS_PRINTED_RECEIPTS)
        assertThat((0 until 12).count { read(it, scale = 1f) != null }).isAtLeast(3)
        (0 until 3).forEach { read(it, scale = 2f) }
        // Small print on a large photo is read in its full size
        read(1, scale = 1.9f)
    }
}
