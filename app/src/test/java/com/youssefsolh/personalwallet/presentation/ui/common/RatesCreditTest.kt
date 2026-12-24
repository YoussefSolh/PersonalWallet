package com.youssefsolh.personalwallet.presentation.ui.common

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.remote.rates.OpenExchangeRateSource
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class RatesCreditTest {

    @get:Rule
    val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun show() = rule.setContent { RatesCredit() }

    private fun tap() = rule.onNodeWithText(app.getString(R.string.rates_credit)).performClick()

    @Test
    fun `the credit leads to the page of the rates service`() {
        tap()
        val started = shadowOf(app).nextStartedActivity
        assertThat(started.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(started.dataString).isEqualTo(OpenExchangeRateSource.WEBSITE)
    }

    @Test
    fun `it is only text on a phone without a browser`() {
        shadowOf(app).checkActivities(true)
        tap()
        rule.onNodeWithText(app.getString(R.string.rates_credit)).assertExists()
    }
}
