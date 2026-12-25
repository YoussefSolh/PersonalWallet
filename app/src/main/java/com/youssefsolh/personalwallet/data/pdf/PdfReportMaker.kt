package com.youssefsolh.personalwallet.data.pdf

import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.domain.exporting.ExportWords
import com.youssefsolh.personalwallet.domain.pdf.Paper
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.pdf.PdfReportTarget
import com.youssefsolh.personalwallet.domain.pdf.WritePdfReportUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** Puts a report on pages. Once all of it is there, each page can be drawn, in a file as well as in a picture. */
interface ReportPages : PdfReportTarget {
    val paper: Paper

    /** Only right when nothing more is added. */
    val count: Int

    /** Draws the page with this [index], counted from 0, in points. */
    fun draw(canvas: Canvas, index: Int)
}

/** A report that is ready to be saved or sent. */
class PdfFile(val file: File, val pageCount: Int)

/** Writes reports as PDF files, with what comes with Android. All text in them can be selected and searched. */
@Singleton
class PdfReportMaker @Inject constructor(
    private val folder: ExportFolder,
    private val writeReport: WritePdfReportUseCase,
    // Asked for each time, because the language can change
    private val words: Provider<ExportWords>,
    private val pages: Provider<ReportPages>
) {
    /** [onStep] is told how much is done, from 0 to 1. Cancelled, it leaves nothing behind. */
    suspend fun make(choice: PdfChoice, onStep: (Float) -> Unit): Result<PdfFile> = resultOf {
        val report = pages.get()
        val file = try {
            folder.create(fileName(choice)) { out ->
                writeReport(choice, words.get(), report) { onStep(it * PART_OF_DRAWING) }
                val job = currentCoroutineContext()
                report.writeTo(out, isWanted = { job.isActive }) { onStep(PART_OF_DRAWING + it * (1 - PART_OF_DRAWING)) }
                job.ensureActive()
            }
        } catch (e: OutOfMemoryError) {
            // What it needed is let go by now. It is a failure to report, and not the end of the app
            throw IllegalStateException("Not enough memory for the report", e)
        }
        PdfFile(file, report.count)
    }

    companion object {
        const val MIME_TYPE = "application/pdf"

        /** Writing the file takes much less time than laying out its text. */
        private const val PART_OF_DRAWING = 0.9f

        /** The same in every language, so the files sort by date. */
        fun fileName(choice: PdfChoice): String {
            val days = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
            val (first, last) = listOf(choice.period.start, choice.period.end).map { days.format(Date(it)) }
            return "${BuildConfig.PLAIN_NAME}-report-$first" + (if (first == last) "" else "-to-$last") + ".pdf"
        }
    }
}

/** Writes the pages as one PDF. When it is not wanted any more, it stops and leaves [out] unfinished. */
internal fun ReportPages.writeTo(out: OutputStream, isWanted: () -> Boolean = { true }, onStep: (Float) -> Unit = {}) {
    val document = PdfDocument()
    try {
        for (index in 0 until count) {
            if (!isWanted()) return
            val page = document.startPage(PdfDocument.PageInfo.Builder(paper.width, paper.height, index + 1).create())
            draw(page.canvas, index)
            document.finishPage(page)
            onStep((index + 1f) / count)
        }
        val stream = WatchedStream(out, isWanted)
        document.writeTo(stream)
        stream.failure?.let { throw it }
    } finally {
        document.close()
    }
}

/**
 * Android writes a PDF in one go and says nothing when a part of it could not be written. So this
 * remembers what went wrong, and lets the rest go by, also when nobody wants the file any more.
 */
internal class WatchedStream(private val out: OutputStream, private val isWanted: () -> Boolean) : OutputStream() {
    var failure: IOException? = null
        private set

    override fun write(byte: Int) = write(byteArrayOf(byte.toByte()), 0, 1)

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (failure != null || !isWanted()) return
        try {
            out.write(bytes, offset, length)
        } catch (e: IOException) {
            failure = e
        }
    }

    override fun flush() {
        if (failure == null) {
            try {
                out.flush()
            } catch (e: IOException) {
                failure = e
            }
        }
    }
}
