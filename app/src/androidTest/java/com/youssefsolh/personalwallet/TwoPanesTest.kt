package com.youssefsolh.personalwallet

import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/**
 * The real app in a window that becomes wide and narrow again, as on a phone that is unfolded and folded. The
 * emulator is a small phone. It gets a wide window by drawing everything smaller.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TwoPanesTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private var isWide = false

    private fun text(@StringRes id: Int): String = context.getString(id)

    private fun button(@StringRes id: Int): SemanticsMatcher =
        (hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction()

    /** A line on the page with the categories. */
    private fun groceries(): SemanticsMatcher =
        hasContentDescription(context.getString(R.string.cd_category_edit, text(R.string.category_expense_groceries)))

    private fun shell(command: String) {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    /** Only one setting is changed, so that the screen is built anew only once. */
    private fun setDensity(density: String) = rebuildScreen(TIMEOUT_MS) { thread { shell("wm density $density") } }

    @After
    fun setBack() {
        if (isWide) shell("wm density reset")
    }

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitFor(matcher, TIMEOUT_MS)

    private fun open(@StringRes line: Int) {
        waitFor(button(line))
        rule.onAllNodes(button(line)).onFirst().performScrollTo().performClick()
    }

    @Test
    fun settingsStayBesideWhatIsOpenedFromThem() {
        val pixels = context.resources.displayMetrics.widthPixels
        val density = pixels * 160 / WIDTH_DP
        // Android draws nothing smaller than that
        assumeTrue("The screen has too few pixels", density >= 72)

        // Another test may have set the app up before
        rule.waitUntil(TIMEOUT_MS) {
            listOf(R.string.first_start_begin, R.string.nav_settings).any { id ->
                rule.onAllNodes(button(id)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
        }
        if (rule.onAllNodes(button(R.string.first_start_begin)).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(button(R.string.first_start_begin)).performClick()
        }
        waitFor(button(R.string.nav_settings))
        rule.onNode(button(R.string.nav_settings)).performClick()
        waitFor(button(R.string.settings_categories))

        isWide = true
        setDensity(density.toString())
        waitFor(hasText(text(R.string.panes_nothing_open)))
        open(R.string.settings_categories)
        waitFor(groceries())
        // The list is still there, and leads on
        open(R.string.settings_currencies)
        rule.waitUntilGone(groceries(), TIMEOUT_MS)
        waitFor(button(R.string.settings_categories))

        // Folded: what was open is there alone, and the way back leads to the list
        setDensity("reset")
        isWide = false
        rule.waitUntilGone(button(R.string.settings_categories), TIMEOUT_MS)
        waitFor(button(R.string.action_back))
        rule.onNode(button(R.string.action_back)).performClick()
        waitFor(button(R.string.settings_categories))
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
        const val WIDTH_DP = 900
    }
}
