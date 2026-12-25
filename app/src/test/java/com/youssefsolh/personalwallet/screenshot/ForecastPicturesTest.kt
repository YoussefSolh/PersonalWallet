package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.model.ForecastMonth
import com.youssefsolh.personalwallet.domain.model.SpendingEstimate
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.presentation.forecast.ForecastActions
import com.youssefsolh.personalwallet.presentation.forecast.ForecastContent
import com.youssefsolh.personalwallet.presentation.forecast.ForecastUiState
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import java.math.BigDecimal
import java.util.TimeZone
import org.junit.Test
import org.robolectric.annotation.Config

/** The next twelve months, with a dip below zero in between. */
class ForecastPicturesTest : ScreenPictures() {

    private fun forecast(changes: List<Int> = listOf(320, -640, 180, -1900, -650, 420, 460, 900, 460, 380, -260, 460, 440)): Forecast {
        val periods = Periods(zone = TimeZone.getTimeZone("UTC"))
        val months = generateSequence(periods.month(SampleData.NOW)) { periods.month(it.end + 1) }.take(changes.size).toList()
        var balance = BigDecimal("1840.50")
        return Forecast(
            now = SampleData.NOW,
            unit = SampleData.usd.unit,
            balance = balance,
            months = months.zip(changes) { month, change ->
                balance += BigDecimal(change)
                val estimated = BigDecimal("812.40")
                ForecastMonth(month.start, month.end, BigDecimal(3200), BigDecimal(3200 - change) - estimated, estimated, balance)
            },
            estimate = SpendingEstimate(BigDecimal("812.40"), periods.month(months.first().start - 1).start, months.first().start - 1),
            hasIncome = true,
            notCounted = listOf(SampleData.wallets.first()),
            withoutRate = listOf("XAU")
        )
    }

    @Composable
    private fun Page(forecast: Forecast = forecast(), asTable: Boolean = false) =
        ForecastContent(state = ForecastUiState(forecast), actions = ForecastActions(), onNavigateBack = {}, startsWithTable = asTable)

    @Test
    fun page() = capture("forecast") { Page() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun pageInArabic() = captureArabic("forecast") { Page() }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun pageInLargeText() = captureLargeText("forecast") { Page() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun table() = capture("forecast_table") { Page(asTable = true) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun tableInArabic() = captureArabic("forecast_table") { Page(asTable = true) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun tableInLargeText() = captureLargeText("forecast_table") { Page(asTable = true) }

    /** Without income and without a full month behind it. */
    @Test
    @Config(qualifiers = "+h1100dp")
    fun aFreshStart() = capture("forecast_fresh") {
        Page(forecast(List(13) { -90 }).copy(estimate = null, hasIncome = false, notCounted = emptyList(), withoutRate = emptyList()))
    }

    @Test
    fun hidden() {
        areAmountsHidden = true
        try {
            capture("forecast_hidden") { Page() }
        } finally {
            areAmountsHidden = false
        }
    }
}
