package com.youssefsolh.personalwallet.presentation.ui.screen

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.local.RecoveryNotice
import com.youssefsolh.personalwallet.presentation.help.CrashReportActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class StartupFailedScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var retries = 0
    private var emptyStarts = 0

    private fun text(@StringRes id: Int) = context.getString(id)

    private fun showPage() = rule.setContent {
        StartupFailedContent(onRetry = { retries++ }, onStartEmpty = { emptyStarts++ })
    }

    private fun tapInDialog(@StringRes id: Int) {
        rule.onNode(hasText(text(id)) and hasAnyAncestor(isDialog())).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `it can be tried again, and says not to uninstall the app`() {
        showPage()
        rule.onNodeWithText(text(R.string.startup_failed_keep_app)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_retry)).performScrollTo().performClick()
        rule.waitForIdle()
        assertThat(retries).isEqualTo(1)
        assertThat(emptyStarts).isEqualTo(0)
    }

    @Test
    fun `the report about the failure can be read and sent from here`() {
        CrashNotes.of(context).record(IllegalStateException("file is not a database"))
        showPage()
        val button = hasText(text(R.string.crash_send_report))
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(button).performScrollTo().performClick()
        val opened = shadowOf(context as Application).nextStartedActivity
        assertThat(opened.component!!.className).isEqualTo(CrashReportActivity::class.java.name)
    }

    @Test
    fun `starting empty has to be confirmed`() {
        showPage()
        rule.onNodeWithText(text(R.string.startup_start_empty)).performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.startup_start_empty_message)).assertIsDisplayed()
        assertThat(emptyStarts).isEqualTo(0)

        tapInDialog(R.string.action_cancel)
        rule.onNodeWithText(text(R.string.startup_start_empty_message)).assertDoesNotExist()
        assertThat(emptyStarts).isEqualTo(0)

        rule.onNodeWithText(text(R.string.startup_start_empty)).performScrollTo().performClick()
        tapInDialog(R.string.startup_start_empty)
        assertThat(emptyStarts).isEqualTo(1)
        assertThat(retries).isEqualTo(0)
    }

    @Test
    @Config(fontScale = 2f)
    fun `with large text the whole explanation can be read before confirming`() {
        showPage()
        rule.onNodeWithText(text(R.string.startup_start_empty)).performScrollTo().performClick()
        rule.onNode(hasScrollAction() and hasAnyAncestor(isDialog())).performTouchInput { swipeUp() }
        rule.onNode(hasText(text(R.string.startup_start_empty)) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        tapInDialog(R.string.startup_start_empty)
        assertThat(emptyStarts).isEqualTo(1)
    }

    @Test
    fun `what happened to the data is said once`() {
        var dismissed = 0
        rule.setContent { RecoveryNoticeDialog(RecoveryNotice.BROUGHT_BACK, onDismiss = { dismissed++ }) }
        rule.onNodeWithText(text(R.string.recovery_brought_back)).assertIsDisplayed()
        tapInDialog(R.string.action_ok)
        assertThat(dismissed).isEqualTo(1)
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
