package com.youssefsolh.personalwallet.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.pdf.Paper
import com.youssefsolh.personalwallet.domain.pdf.PdfSummary
import com.youssefsolh.personalwallet.domain.pdf.PdfTransaction
import com.youssefsolh.personalwallet.presentation.exporting.ExportStep
import com.youssefsolh.personalwallet.presentation.pdf.PdfActions
import com.youssefsolh.personalwallet.presentation.pdf.PdfContent
import com.youssefsolh.personalwallet.presentation.pdf.PdfUiState
import com.youssefsolh.personalwallet.presentation.pdf.ReadyPdf
import com.youssefsolh.personalwallet.presentation.pdf.ReportPainter
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Locale

/** The page on which a report is made, and the pages of the report: they are drawn here as they are in the file. */
class PdfPicturesTest : ScreenPictures() {

    // The paper

    private fun use(tag: String) {
        RuntimeEnvironment.setQualifiers(if (tag == "ar") "+ar-ldrtl" else "+$tag-ldltr")
        Locale.setDefault(Locale.forLanguageTag(tag))
    }

    private fun report(summary: PdfSummary, rows: List<PdfTransaction> = emptyList(), paper: Paper = Paper.A4) =
        ReportPainter(ApplicationProvider.getApplicationContext(), paper).apply {
            begin(summary)
            add(rows)
        }

    private fun ReportPainter.pictureOf(index: Int): Bitmap =
        Bitmap.createBitmap(paper.width * SCALE, paper.height * SCALE, Bitmap.Config.ARGB_8888).also { picture ->
            val canvas = Canvas(picture)
            canvas.drawColor(Color.WHITE)
            canvas.scale(SCALE.toFloat(), SCALE.toFloat())
            draw(canvas, index)
        }

    private fun ReportPainter.save(name: String, vararg pages: Int) = pages.forEach { page ->
        assertStaysOnThePaper(pictureOf(page), "$name $page")
        pictureOf(page).captureRoboImage("src/test/screenshots/pdf_page_${name}_${page + 1}.png", EXACT)
    }

    /** Nothing reaches into the margin, where a printer would cut it off. */
    private fun assertStaysOnThePaper(picture: Bitmap, name: String) {
        val margin = 30 * SCALE
        val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
        val outside = pixels.indices.firstOrNull { index ->
            val x = index % picture.width
            val y = index / picture.width
            pixels[index] != Color.WHITE && (x < margin || y < margin || x >= picture.width - margin || y >= picture.height - margin)
        }
        assertWithMessage("In the margin of $name, at x ${outside?.rem(picture.width)} and y ${outside?.div(picture.width)}").that(outside).isNull()
    }

    @Test
    fun `an ordinary year`() {
        val report = report(PdfSamples.summary(title = "Household 2026"), PdfSamples.transactions(120))
        report.save("year", 0, 1, 2, report.count - 1)
    }

    @Test
    fun `without income there is no list of it`() = report(PdfSamples.withoutIncome).save("without_income", 0)

    @Test
    fun `an ordinary year in Arabic`() {
        use("ar")
        val rows = PdfSamples.transactions(60, listOf("تسوّق أسبوعي", "", "Bus ticket", "قهوة مع Sam", "كتب المدرسة"), listOf("بقالة", "إيجار", "مواصلات"))
        report(PdfSamples.summary(title = "مصاريف البيت 2026"), rows).save("ar", 0, 1, 2)
    }

    @Test
    fun `in Hindi, Bengali and Chinese`() {
        for ((tag, words) in listOf(
            "hi" to listOf("साप्ताहिक ख़रीदारी", "किताबें", "क्षत्रिय स्टेशन की टिकट"), "bn" to listOf("সাপ্তাহিক বাজার", "বইপত্র", "ট্রেনের টিকিট, শ্রীমঙ্গল"),
            "zh" to listOf("每周购物", "课本", "地铁车票")
        )) {
            use(tag)
            report(PdfSamples.summary(title = words.first()), PdfSamples.transactions(20, words, words)).save(tag, 0, 1)
        }
    }

    @Test
    fun `in the other languages the headings fit`() {
        for (tag in listOf("es", "fr", "in", "pt", "ru")) {
            use(tag)
            val report = report(PdfSamples.summary(), PdfSamples.transactions(10))
            repeat(report.count) { assertStaysOnThePaper(report.pictureOf(it), "$tag, page $it") }
            // The longest words
            if (tag == "fr" || tag == "ru") report.save(tag, 0, 1)
        }
    }

    @Test
    fun `everything as long as it can be, on Letter`() {
        val report = report(PdfSamples.long, PdfSamples.longTransactions, Paper.LETTER)
        repeat(report.count) { assertStaysOnThePaper(report.pictureOf(it), "the long one, page $it") }
        report.save("long", 0, 3)
    }

    @Test
    fun `twenty thousand transactions are laid out without holding all of them`() {
        val report = report(PdfSamples.summary(count = 20_000))
        val rows = PdfSamples.transactions(2_000)
        repeat(10) { report.add(rows) }
        assertThat(report.count).isIn(Range.closed(400, 900))
        assertStaysOnThePaper(report.pictureOf(report.count - 1), "the last of many")
    }

    // The page in the app

    private val wallets = listOf("Everyday account" to WalletKind.NORMAL, "Cash" to WalletKind.NORMAL, "🏖️ Holiday" to WalletKind.SAVINGS)
        .map { (name, kind) -> Wallet(id = name, name = name, balance = BigDecimal.TEN, currency = "EUR", kind = kind) }

    private val choice = PdfUiState(period = ReportPeriod.YEAR, range = PdfSamples.year, wallets = wallets)
    private val narrowed = choice.copy(chosenWalletIds = setOf("Cash", "Everyday account"), withTransactions = true, title = "Household 2026", canGoForward = true)
    private val ready = PdfUiState(step = ExportStep.READY, file = ReadyPdf("${BuildConfig.PLAIN_NAME}-report-2026-01-01-to-2026-12-31.pdf", 184_320, 14))

    @Test
    fun choice() = capture("pdf_choice") { PdfContent(choice, PdfActions()) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun `choice of some wallets and all transactions`() = capture("pdf_choice_narrowed") { PdfContent(narrowed, PdfActions()) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun `choice in Arabic`() = captureArabic("pdf_choice") { PdfContent(narrowed, PdfActions()) }

    @Test
    @Config(qualifiers = "+h2200dp")
    fun `choice in large text`() = captureLargeText("pdf_choice") { PdfContent(narrowed, PdfActions()) }

    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun `choice on a phone held sideways`() = capture("pdf_choice_landscape") { PdfContent(choice, PdfActions()) }

    @Test
    fun ready() = capture("pdf_ready") { PdfContent(ready, PdfActions()) }

    @Test
    fun `ready in Arabic`() = captureArabic("pdf_ready") { PdfContent(ready, PdfActions()) }

    private companion object {
        /** Large enough to read each letter. */
        const val SCALE = 2
    }
}
