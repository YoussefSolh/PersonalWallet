package com.youssefsolh.personalwallet.presentation.pdf

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import com.youssefsolh.personalwallet.screenshot.PdfSamples
import com.youssefsolh.personalwallet.screenshot.SampleData
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** The way to the report, and the page on which it is chosen, under the user's fingers. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp-xhdpi")
class PdfPagesTest {

    @get:Rule(order = 0)
    val time = FixedTime(locale = Locale.US)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `the menu of the reports leads to the period on screen`() {
        val routes = mutableListOf<PdfRoute>()
        val state = SampleData.reports
        rule.setContent { ReportsContent(state, ReportsActions(onOpenPdf = { routes += it })) }
        rule.onNodeWithContentDescription(context.getString(R.string.action_more)).performClick()
        rule.onNodeWithText(context.getString(R.string.pdf_title)).performClick()
        assertThat(routes).containsExactly(PdfRoute(state.period.name, state.startDate, state.endDate))
    }

    @Test
    fun `what can be chosen is handed over`() {
        val said = mutableListOf<String>()
        rule.setContent {
            PdfContent(
                PdfUiState(period = ReportPeriod.YEAR, range = PdfSamples.year),
                PdfActions(
                    onPeriodSelected = { said += it.name },
                    onPreviousPeriod = { said += "back" },
                    onChooseTransactions = { said += "all $it" },
                    onTitleChanged = { said += it },
                    onCreate = { said += "create" }
                )
            )
        }
        // One wallet is no choice
        rule.onNodeWithText(context.getString(R.string.export_wallets_title)).assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.reports_period_month)).performClick()
        rule.onNodeWithContentDescription(context.getString(R.string.cd_reports_previous)).performClick()
        rule.onNode(isToggleable() and hasText(context.getString(R.string.pdf_transactions_title))).performScrollTo().assertIsOff().performClick()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("Tax")
        rule.onNodeWithText(context.getString(R.string.export_create)).performClick()
        assertThat(said).containsExactly("MONTH", "back", "all true", "Tax", "create").inOrder()
    }
}
