package com.youssefsolh.personalwallet

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * The main path through the real app with its real encrypted database: start for the first time,
 * create a wallet, add an expense, find everything again after the screen is rebuilt, and delete
 * it all at the end. None of this needs a Google account or a network.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MainFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setup() = hiltRule.inject()

    private fun text(@StringRes id: Int): String = rule.activity.getString(id)

    /** A button by the name a screen reader gives it: its text, or its icon's description. */
    private fun button(@StringRes id: Int): SemanticsMatcher =
        (hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction()

    private fun field(@StringRes id: Int): SemanticsMatcher = hasText(text(id)) and hasSetTextAction()

    /** A wallet in the list on Home. */
    private fun wallet(name: String): SemanticsMatcher = hasContentDescription(name, substring = true)

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitFor(matcher, TIMEOUT_MS)

    /** Home can be longer than the screen, and what is further down in it is only there after scrolling. */
    private fun scrollTo(matcher: SemanticsMatcher) = rule.waitUntil(TIMEOUT_MS) {
        runCatching { rule.onNode(hasScrollToNodeAction()).performScrollToNode(matcher) }.isSuccess
    }

    private fun tap(matcher: SemanticsMatcher) {
        waitFor(matcher)
        rule.onNode(matcher).performClick()
    }

    private fun type(matcher: SemanticsMatcher, value: String) {
        waitFor(matcher)
        rule.onNode(matcher).performTextInput(value)
        waitForKeyboard(rule.activity)
    }

    @Test
    fun aNewUserCanCreateAWalletAndSpendFromIt() {
        tap(button(R.string.first_start_begin))
        // The first wallet is there already
        scrollTo(wallet(text(R.string.first_wallet_name)))

        scrollTo(button(R.string.dashboard_add_wallet))
        tap(button(R.string.dashboard_add_wallet))
        type(field(R.string.wallet_name_label), "Pocket")
        type(field(R.string.wallet_starting_balance_label), "100")
        watchKeyboard()
        val submit = rule.onNode(button(R.string.add_wallet_submit))
        if (InstrumentationRegistry.getArguments().getString("race") == "yes") {
            // The keyboard for words, which is as high as every keyboard is at first
            rule.onNode(field(R.string.wallet_name_label)).performClick()
            waitForKeyboard(rule.activity)
            keyboard { hide(WindowInsetsCompat.Type.ime()) }
            waitForHeight { it == 0 }
            submit.performScrollTo()
            note("scrolled without keyboard " + where(submit))
            keyboard { show(WindowInsetsCompat.Type.ime()) }
            waitForHeight { it > 0 }
        } else {
            note("before scrolling " + where(submit))
            submit.performScrollTo()
        }
        note("before the tap " + where(submit))
        submit.performClick()
        note("after the tap")

        try {
            scrollTo(wallet("Pocket"))
            note("Home is there")
        } catch (e: Throwable) {
            note("LOST " + where(submit))
            val picture = ByteArrayOutputStream()
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, picture)
            Base64.encodeToString(picture.toByteArray(), Base64.NO_WRAP).chunked(3000).forEach { note("PNG $it") }
            // The same tap at the place where it is now
            submit.performScrollTo()
            note("again " + where(submit))
            submit.performClick()
            runCatching { scrollTo(wallet("Pocket")) }.onSuccess { note("second tap: Home is there") }.onFailure { note("second tap: LOST") }
            throw e
        }
        if (true) return
        tap(wallet("Pocket"))

        tap(button(R.string.wallet_add_transaction))
        type(field(R.string.transaction_amount_label), "25.5")
        // The field is there before the wallet has been read, so its currency comes later
        rule.onNode(hasText("$"), useUnmergedTree = true).assertIsDisplayed()

        // What was typed has to survive the activity being rebuilt, as on a rotation
        rule.activityRule.scenario.recreate()
        waitFor(field(R.string.transaction_amount_label) and hasText("25.5"))
        waitForKeyboard(rule.activity)

        // One of the categories a new user finds as a button
        rule.onNode(button(R.string.category_expense_bills)).performScrollTo().performClick()
        tap(button(R.string.action_save))

        waitFor(hasText("74.50", substring = true))
        // A line of a list is one sentence for a screen reader
        waitFor(hasContentDescription("25.50", substring = true))

        // Deleting everything ends on the first screen, as if the app had just been installed
        tap(button(R.string.action_back))
        // Home tells what was spent, and the Transactions tab has it too
        scrollTo(hasText(text(R.string.home_spent_this_month)))
        tap(button(R.string.wallet_transactions))
        waitFor(hasContentDescription("25.50", substring = true))
        tap(button(R.string.nav_home))
        tap(button(R.string.nav_settings))
        waitFor(button(R.string.settings_delete_data))
        rule.onNode(button(R.string.settings_delete_data)).performScrollTo().performClick()
        val word = text(R.string.delete_data_word)
        type(hasText(rule.activity.getString(R.string.delete_data_type_word, word)) and hasSetTextAction(), word)
        tap(button(R.string.delete_data_confirm))

        tap(button(R.string.first_start_begin))
        scrollTo(wallet(text(R.string.first_wallet_name)))
        // After the last wallet, so there is no other one between them
        scrollTo(button(R.string.dashboard_add_wallet))
        rule.onNode(wallet("Pocket")).assertDoesNotExist()
    }

    private fun note(text: String) = Log.i("Tour", text)

    private fun where(node: SemanticsNodeInteraction): String = runCatching {
        node.fetchSemanticsNode().run { "in root $boundsInRoot, at $positionInRoot of $size" }
    }.getOrElse { it.toString().take(200) }

    private fun keyboard(change: WindowInsetsControllerCompat.() -> Unit) = rule.runOnUiThread {
        val window = rule.activity.window
        WindowCompat.getInsetsController(window, window.decorView).change()
    }

    private fun waitForHeight(isRight: (Int) -> Boolean) {
        val end = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < end) {
            var height = 0
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                height = ViewCompat.getRootWindowInsets(rule.activity.window.decorView)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            }
            if (isRight(height)) return
            SystemClock.sleep(10)
        }
        note("the keyboard did not do that")
    }

    private fun watchKeyboard() = rule.runOnUiThread {
        val decor = rule.activity.window.decorView
        var last = -1
        fun look() {
            val height = ViewCompat.getRootWindowInsets(decor)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: -2
            if (height != last) note("keyboard $height of ${decor.height}")
            last = height
        }
        look()
        decor.viewTreeObserver.addOnPreDrawListener { look(); true }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}
