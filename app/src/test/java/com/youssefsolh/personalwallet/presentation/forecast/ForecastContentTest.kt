package com.youssefsolh.personalwallet.presentation.forecast

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.model.ForecastMonth
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.testutil.FixedTime
import java.math.BigDecimal
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForecastContentTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    @get:Rule
    val compose = createComposeRule()

    /** Whoever can't see the line gets all of its numbers, each month as one sentence. */
    @Test
    fun `the table says every month as one sentence`() {
        val month = ForecastMonth(
            time.at("2026-03-01"), time.at("2026-04-01") - 1, income = BigDecimal("300"), planned = BigDecimal("200"),
            estimated = BigDecimal("50"), balance = BigDecimal("1050")
        )
        val forecast = Forecast(time.at("2026-03-15"), MoneyUnit("$"), BigDecimal("1000"), listOf(month))
        compose.setContent { ForecastContent(ForecastUiState(forecast), ForecastActions(), onNavigateBack = {}) }

        compose.onNodeWithContentDescription("Show as table").performClick()
        val sentence = hasContentDescription("Mar 31, 2026: about $1,050.00. In: $300.00 · Out: $250.00")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(sentence)
        compose.onNode(sentence).assertIsDisplayed()
    }
}
