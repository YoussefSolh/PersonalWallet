package com.youssefsolh.personalwallet

import android.os.ParcelFileDescriptor
import android.util.DisplayMetrics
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/**
 * The real app in a window that becomes wide and narrow again, as on a phone that is unfolded and folded. The
 * emulator is a small phone. It is told that its screen is larger.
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
    private var hasOtherDensity = false

    private fun text(@StringRes id: Int): String = context.getString(id)

    private fun button(@StringRes id: Int): SemanticsMatcher =
        (hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction()

    /** The first heading on the page with the categories. */
    private fun categories(): SemanticsMatcher = hasText(text(R.string.categories_expense))

    private fun shell(command: String) {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { stream -> stream.readBytes() }
    }

    private fun rebuildWith(command: String) = rebuildScreen(TIMEOUT_MS) { thread { shell(command) } }

    /** Before Android 8 a display can't be made larger than twice what it is. On a small one, things have to be smaller, too. */
    private fun makeWide() {
        val metrics = context.resources.displayMetrics
        val widest = 2 * minOf(metrics.widthPixels, metrics.heightPixels)
        val width = minOf((WIDTH_DP * metrics.density).toInt(), widest)
        val dpi = width * DisplayMetrics.DENSITY_DEFAULT / WIDTH_DP
        isWide = true
        if (dpi < metrics.densityDpi) {
            hasOtherDensity = true
            rebuildWith("wm density $dpi")
        }
        rebuildWith("wm size ${width}x${HEIGHT_DP * dpi / DisplayMetrics.DENSITY_DEFAULT}")
    }

    @After
    fun setBack() {
        if (isWide) shell("wm size reset")
        if (hasOtherDensity) shell("wm density reset")
    }

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitFor(matcher, TIMEOUT_MS)

    private fun open(@StringRes line: Int) {
        waitFor(button(line))
        rule.onAllNodes(button(line)).onFirst().performScrollTo().performClick()
    }

    @Test
    fun settingsStayBesideWhatIsOpenedFromThem() {
        // Another test may have set the app up before
        rule.waitUntil(TIMEOUT_MS) {
            listOf(R.string.first_start_begin, R.string.nav_settings).any { id ->
                rule.onAllNodes(button(id)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
        }
        if (rule.onAllNodes(button(R.string.first_start_begin)).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(button(R.string.first_start_begin)).performClick()
            waitFor(button(R.string.guide_offer_later))
            rule.onNode(button(R.string.guide_offer_later)).performClick()
        }
        waitFor(button(R.string.nav_settings))
        rule.onNode(button(R.string.nav_settings)).performClick()
        waitFor(button(R.string.settings_categories))

        makeWide()
        waitFor(hasText(text(R.string.panes_nothing_open)))
        open(R.string.settings_categories)
        waitFor(categories())
        // The list is still there, and leads on
        open(R.string.settings_currencies)
        rule.waitUntilGone(categories(), TIMEOUT_MS)
        waitFor(button(R.string.settings_categories))

        // Folded: what was open is there alone, and the way back leads to the list
        rebuildWith("wm size reset")
        isWide = false
        rule.waitUntilGone(button(R.string.settings_categories), TIMEOUT_MS)
        waitFor(button(R.string.action_back))
        rule.onNode(button(R.string.action_back)).performClick()
        waitFor(button(R.string.settings_categories))
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
        const val WIDTH_DP = 900
        const val HEIGHT_DP = 700
    }
}
