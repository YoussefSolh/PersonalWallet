package com.youssefsolh.personalwallet.presentation.ui.common

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.remote.rates.OpenExchangeRateSource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class RatesCreditTest {

    @get:Rule
    val rule = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun tapCredit() {
        rule.setContent { RatesCredit() }
        rule.onNodeWithText(app.getString(R.string.rates_credit)).performClick()
    }

    @Test
    fun `it opens the page of the rates service`() {
        tapCredit()

        val request = shadowOf(app).nextStartedActivity
        assertThat(request.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(request.dataString).isEqualTo(OpenExchangeRateSource.WEBSITE)
    }

    @Test
    fun `on a phone without a browser it does nothing`() {
        shadowOf(app).checkActivities(true)
        tapCredit()

        rule.onNodeWithText(app.getString(R.string.rates_credit)).assertIsDisplayed()
    }
}
