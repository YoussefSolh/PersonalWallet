package com.youssefsolh.personalwallet.data.pdf

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class WatchedStreamTest {

    @get:Rule
    val time = FixedTime("Asia/Dhaka")

    @Test
    fun `a full phone is remembered, because Android says nothing about it`() {
        var written = 0
        val full = object : OutputStream() {
            override fun write(byte: Int) = error("Only whole pieces")
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                if (++written == 2) throw IOException("No space left on device")
            }
        }
        val stream = WatchedStream(full) { true }
        repeat(4) { stream.write(ByteArray(10)) }
        stream.flush()
        assertThat(stream.failure).hasMessageThat().contains("No space left")
        assertThat(written).isEqualTo(2)
    }

    @Test
    fun `nothing more is written when nobody wants it`() {
        val out = ByteArrayOutputStream()
        var isWanted = true
        val stream = WatchedStream(out) { isWanted }
        stream.write(1)
        isWanted = false
        stream.write(2)
        assertThat(out.toByteArray()).isEqualTo(byteArrayOf(1))
        assertThat(stream.failure).isNull()
    }

    @Test
    fun `the name of the file says which days it is about`() {
        fun name(from: String, to: String) = PdfReportMaker.fileName(PdfChoice(ReportBuckets.Range(time.at(from), time.at(to) - 1)))
        assertThat(name("2026-03-01", "2026-04-01")).isEqualTo("${BuildConfig.PLAIN_NAME}-report-2026-03-01-to-2026-03-31.pdf")
        assertThat(name("2026-03-01", "2026-03-02")).isEqualTo("${BuildConfig.PLAIN_NAME}-report-2026-03-01.pdf")
    }
}
