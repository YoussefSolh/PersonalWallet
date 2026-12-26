package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.youssefsolh.personalwallet.domain.model.ReportBucket
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.BiggestEntry
import com.youssefsolh.personalwallet.domain.usecase.YearCategory
import com.youssefsolh.personalwallet.domain.usecase.YearReview
import com.youssefsolh.personalwallet.domain.usecase.YearSubscriptions
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.people.StatementPainter
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.year.YearActions
import com.youssefsolh.personalwallet.presentation.year.YearContent
import com.youssefsolh.personalwallet.presentation.year.YearUiState
import com.youssefsolh.personalwallet.presentation.year.YearWords
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

/** The look back at a year, on the screen and as the picture that is sent. */
class YearPicturesTest : ScreenPictures() {

    @get:Rule
    val shownAmounts = ShownAmounts()

    private fun millis(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day).toEpochDay() * DAY

    private val euros = SampleData.wallets[2].unit
    private val flight = Transaction(
        id = "t", amount = BigDecimal("1289.00"), type = TransactionType.EXPENSE, description = "Flight to Lisbon", categoryId = "expense_travel",
        fromWalletId = "w3", toWalletId = null, timestamp = millis(2025, 7, 12)
    )
    private val review = YearReview(
        year = 2025, start = millis(2025, 1, 1), end = millis(2026, 1, 1) - 1, isOver = true, currencyCode = "USD", unit = SampleData.wallets.first().unit,
        income = BigDecimal("48900.00"), expense = BigDecimal("35170.55"),
        topMonth = ReportBucket(millis(2025, 7, 1), millis(2025, 8, 1) - 1, BigDecimal("3200.00"), BigDecimal("4310.75")),
        categories = listOf(
            YearCategory("expense_rent", null, BigDecimal("14400.00"), 0.0), YearCategory("expense_groceries", null, BigDecimal("6120.45"), 0.124),
            YearCategory("expense_travel", null, BigDecimal("4980.30"), -0.08)
        ),
        biggest = BiggestEntry(flight, flight.amount, euros, BigDecimal("1401.09"), SampleData.wallets.first().unit),
        putAside = BigDecimal("2400.00"), subscriptions = YearSubscriptions(4, BigDecimal("431.40")), quietDays = 118, countedDays = 365, hasConvertedAmounts = true
    )
    private val state = YearUiState(review = review, now = millis(2026, 3, 18), isLoading = false)

    @Composable
    private fun Page(state: YearUiState = this.state) = YearContent(state, YearActions(), onNavigateBack = {})

    private fun paint(name: String, withAmounts: Boolean) {
        val words = YearWords(ApplicationProvider.getApplicationContext(), withAmounts)
        StatementPainter.paint(words.linesOf(review, state.now), words.isRightToLeft).captureRoboImage("src/test/screenshots/$name.png", EXACT)
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun year() = capture("year") { Page() }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun yearArabic() = captureArabic("year") { Page() }

    @Test
    fun yearLarge() = captureLargeText("year") { Page() }

    @Test
    @Config(qualifiers = "+w1000dp-h700dp")
    fun yearTablet() = capture("year_tablet") { Page() }

    @Test
    fun withoutAmounts() = capture("year_without_amounts") { Page(state.copy(withAmounts = false)) }

    @Test
    fun hiddenAmounts() {
        areAmountsHidden = true
        capture("hidden_year") { Page() }
    }

    /** Little was noted, and the year is not over. */
    @Test
    fun littleData() = capture("year_little") {
        Page(
            state.copy(
                review = review.copy(
                    isOver = false, topMonth = null, categories = review.categories.take(1).map { it.copy(change = null) }, putAside = null, subscriptions = null,
                    quietDays = null, hasConvertedAmounts = false
                )
            )
        )
    }

    @Test
    fun picture() = paint("year_picture", withAmounts = true)

    @Test
    fun pictureWithoutAmounts() = paint("year_picture_without_amounts", withAmounts = false)

    @Test
    fun pictureArabic() {
        RuntimeEnvironment.setQualifiers("+ar-ldrtl")
        Locale.setDefault(Locale.forLanguageTag("ar"))
        paint("year_picture_ar", withAmounts = true)
    }

    @Test
    fun reports() = capture("reports_with_year") {
        TabScreen(TopLevelTab.REPORTS) {
            ReportsContent(SampleData.reportsYear.copy(yearToReview = SampleData.reportsYear.startDate), ReportsActions(onAsk = {}))
        }
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
