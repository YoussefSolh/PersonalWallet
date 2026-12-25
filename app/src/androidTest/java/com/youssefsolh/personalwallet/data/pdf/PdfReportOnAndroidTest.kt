package com.youssefsolh.personalwallet.data.pdf

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportBucket
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.pdf.Paper
import com.youssefsolh.personalwallet.domain.pdf.PdfChange
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.pdf.PdfShare
import com.youssefsolh.personalwallet.domain.pdf.PdfSummary
import com.youssefsolh.personalwallet.domain.pdf.PdfTransaction
import com.youssefsolh.personalwallet.domain.pdf.PdfWallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.pdf.ReportPainter
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

/** Real PDF files, which only Android itself can write: the other tests look at the pages before that. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PdfReportOnAndroidTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var maker: PdfReportMaker
    @Inject lateinit var folder: ExportFolder
    @Inject lateinit var wallets: WalletRepository
    @Inject lateinit var transactions: TransactionRepository
    @Inject lateinit var currencies: CurrencyRepository
    @Inject lateinit var runner: TransactionRunner
    @Inject lateinit var database: WalletDatabase
    private var hasAddedCurrency = false

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = File(context.cacheDir, "report_test.pdf")
    private val year = ReportBuckets.Range(1_767_225_600_000L, 1_798_761_599_999L)
    @get:Rule val errors = org.junit.rules.ErrorCollector()
    private val seen = ArrayList<String>()
    private var seenPages = 0
    private val dollars = MoneyUnit("$")

    @Before
    fun setUp() = hiltRule.inject()

    /** As if nothing had been there: other tests begin with an empty app. */
    @After
    fun cleanUp() {
        file.delete()
        val tables = database.openHelper.writableDatabase
        tables.execSQL("DELETE FROM transactions WHERE fromWalletId = '$WALLET'")
        tables.execSQL("DELETE FROM wallets WHERE id = '$WALLET'")
        if (hasAddedCurrency) tables.execSQL("DELETE FROM currencies WHERE code = 'USD'")
    }

    private fun summary(title: String, count: Int): PdfSummary {
        val food = CategorySpending("own", Category("own", title, "", "#000000", TransactionType.EXPENSE), BigDecimal("40.00"), 3, 1.0)
        val report = Report(
            year.start, year.end, "USD", dollars, BigDecimal("100.00"), BigDecimal("40.00"), listOf(food),
            listOf(ReportBucket(year.start, year.end, BigDecimal("100.00"), BigDecimal("40.00"))), ReportGranularity.MONTH, transactionCount = count
        )
        val wallet = PdfWallet(title, dollars, BigDecimal.TEN, BigDecimal("100.00"), BigDecimal("40.00"), BigDecimal("70.00"))
        return PdfSummary(PdfChoice(year, withTransactions = true, title = title), year.end, report, null, listOf(wallet), emptyList(), count)
    }

    private fun rows(text: String, count: Int) = List(count) {
        PdfTransaction(year.start + it * 60_000L, "$text $it", listOf(PdfShare(text)), listOf(PdfChange(text, BigDecimal("-$it.25"), dollars)))
    }

    private fun <T> open(file: File, look: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use(look) }

    private fun PdfRenderer.pictureOf(index: Int, scale: Int = 1): Bitmap = openPage(index).use { page ->
        Bitmap.createBitmap(page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            .also { page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
    }

    /** How dark each little square of the page is. */
    private fun inkOf(picture: Bitmap, square: Int = SQUARE): IntArray {
        val columns = picture.width / square + 1
        val ink = IntArray(columns * (picture.height / square + 1))
        val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
        pixels.forEachIndexed { index, pixel ->
            ink[index / picture.width / square * columns + index % picture.width / square] += 255 - Color.green(pixel)
        }
        return ink
    }

    private fun PdfRenderer.assertHasInkOn(index: Int) =
        assertWithMessage("Ink on page $index").that(inkOf(pictureOf(index)).sum()).isGreaterThan(50_000)

    /** The page in the file is the one that the other tests look at: no text is missing, and none is somewhere else. */
    private fun PdfRenderer.assertLooksLike(pages: ReportPages, index: Int) {
        // Large, because thin lines and letters come out paler or darker in a small picture, depending on who draws them
        val drawn = Bitmap.createBitmap(pages.paper.width * LARGE, pages.paper.height * LARGE, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        pages.draw(Canvas(drawn).apply { scale(LARGE.toFloat(), LARGE.toFloat()) }, index)
        val expected = inkOf(drawn, SQUARE * LARGE)
        val difference = inkOf(pictureOf(index, LARGE), SQUARE * LARGE).zip(expected) { a, b -> abs(a - b).toLong() }.sum()
        val part = difference.toDouble() / expected.sumOf { it.toLong() }
        seen += "${Locale.getDefault().language}$index %.3f".format(Locale.US, part)
        if (index != 0 || Locale.getDefault().language !in setOf("ar", "hi", "bn", "zh")) return
        val crop = Bitmap.createBitmap(pictureOf(index), 30, 30, 540, 780)
        val bytes = java.io.ByteArrayOutputStream().also { crop.compress(Bitmap.CompressFormat.WEBP, 15, it) }.toByteArray()
        errors.addError(AssertionError("\nPICTURE ${seenPages++} $index pdf 1 1\nx\nDATA" + android.util.Base64.encodeToString(bytes, android.util.Base64.DEFAULT) + "ENDPICTURE\n"))
    }

    /** The names of the objects in a PDF are not packed. Text that can be selected has a font and a way back from its signs to letters. */
    private fun assertHasText(file: File) {
        val content = file.readBytes().toString(Charsets.ISO_8859_1)
        assertThat(content).contains("/Font")
        assertThat(content).contains("/ToUnicode")
        // No page is a picture of one
        assertThat(content).doesNotContain("/Subtype /Image")
    }

    @Test
    fun everyScriptBecomesTextOnPages() {
        val previous = Locale.getDefault()
        try {
            for ((tag, words) in mapOf(
                "en" to "Weekly shopping", "ar" to "تسوّق أسبوعي", "hi" to "साप्ताहिक ख़रीदारी", "bn" to "সাপ্তাহিক বাজার", "zh" to "每周购物", "ru" to "Продукты"
            )) {
                val locale = Locale.forLanguageTag(tag)
                Locale.setDefault(locale)
                val localized = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale); setLayoutDirection(locale) })
                val pages = ReportPainter(localized, Paper.A4)
                pages.begin(summary(words, 60))
                pages.add(rows(words, 60))
                file.outputStream().use { pages.writeTo(it) }
                assertHasText(file)
                open(file) { pdf ->
                    assertThat(pdf.pageCount).isEqualTo(pages.count)
                    repeat(pdf.pageCount) { pdf.assertLooksLike(pages, it) }
                    pdf.openPage(0).use { assertThat(it.width to it.height).isEqualTo(595 to 842) }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && tag == "en") {
                        val text = TextInPdf.of(pdf, page = 0)
                        assertThat(text).contains("Weekly shopping")
                        assertThat(text).contains("$100.00")
                    }
                }
            }
        } finally {
            Locale.setDefault(previous)
        }
        errors.addError(AssertionError("SEEN $seen"))
    }

    /** Asked for on the main thread, as the screen does it, which goes on drawing meanwhile. */
    @Test
    fun aYearWithTwentyThousandTransactions(): Unit = runBlocking {
        if (currencies.getCurrencyByCode("USD") == null) {
            currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
            hasAddedCurrency = true
        }
        wallets.insertWallet(Wallet(id = WALLET, name = "Report", balance = BigDecimal("-20000"), currency = "USD"))
        runner.runInTransaction {
            repeat(COUNT) { index ->
                transactions.insertTransaction(
                    Transaction(
                        id = "$WALLET $index", amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "Purchase number $index",
                        categoryId = "expense_food", fromWalletId = WALLET, toWalletId = null, timestamp = year.start + index * 1_000_000L
                    )
                )
            }
        }
        val choice = PdfChoice(year, ReportGranularity.YEAR, setOf(WALLET), withTransactions = true)

        val before = Debug.getNativeHeapAllocatedSize()
        var longestWait = 0L
        var last = SystemClock.uptimeMillis()
        val main = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                longestWait = maxOf(longestWait, now - last)
                last = now
                main.postDelayed(this, 10)
            }
        }
        main.post(tick)
        val start = SystemClock.uptimeMillis()
        val made = withContext(Dispatchers.Main) { maker.make(choice) {} }.getOrThrow()
        val taken = SystemClock.uptimeMillis() - start
        main.removeCallbacks(tick)
        Log.i("PdfReport", "${made.pageCount} pages, ${made.file.length()} bytes, $taken ms, native ${(Debug.getNativeHeapAllocatedSize() - before) / 1_000_000} MB, waited $longestWait ms")
        assertWithMessage("The main thread waited").that(longestWait).isLessThan(1_000)
        assertThat(made.pageCount).isGreaterThan(300)
        assertHasText(made.file)
        open(made.file) { pdf ->
            assertThat(pdf.pageCount).isEqualTo(made.pageCount)
            pdf.assertHasInkOn(0)
            pdf.assertHasInkOn(pdf.pageCount - 1)
        }
        folder.delete(made.file)

        // The user does not want to wait for it
        val stopped = async(Dispatchers.Main) { maker.make(choice) {} }
        delay(taken / 4)
        val asked = SystemClock.uptimeMillis()
        stopped.cancel()
        stopped.join()
        assertWithMessage("Milliseconds until it stopped").that(SystemClock.uptimeMillis() - asked).isLessThan(5_000)
        assertThat(File(context.cacheDir, "exports").walk().filter { it.extension == "pdf" }.toList()).isEmpty()
    }

    private companion object {
        const val WALLET = "pdf_test"
        const val COUNT = 20_000

        /** In points. About as large as a word. */
        const val SQUARE = 20
        const val LARGE = 3
    }
}

/** Apart from the test, because older Androids don't know what is in here and could not even open the class. */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private object TextInPdf {
    fun of(pdf: PdfRenderer, page: Int): String = pdf.openPage(page).use { open -> open.textContents.joinToString("\n") { it.text } }
}
