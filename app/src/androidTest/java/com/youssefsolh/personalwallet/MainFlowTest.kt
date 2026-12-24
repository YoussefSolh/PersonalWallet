package com.youssefsolh.personalwallet

import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The main path through the real app with its real encrypted database: start as a guest,
 * create a wallet, add an expense, and find everything again after the screen is rebuilt.
 * Guest mode needs no Google account and no network.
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

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(matcher, TIMEOUT_MS)

    private fun tap(matcher: SemanticsMatcher) {
        waitFor(matcher)
        rule.onNode(matcher).performClick()
    }

    private fun type(matcher: SemanticsMatcher, value: String) {
        waitFor(matcher)
        rule.onNode(matcher).performTextInput(value)
    }

    @Test
    fun aGuestCanCreateAWalletAndSpendFromIt() {
        tap(button(R.string.login_guest))

        tap(button(R.string.dashboard_add_wallet))
        type(field(R.string.wallet_name_label), "Pocket")
        type(field(R.string.wallet_starting_balance_label), "100")
        rule.onNode(button(R.string.add_wallet_submit)).performScrollTo().performClick()

        tap(hasContentDescription("Pocket", substring = true))

        tap(button(R.string.wallet_add_transaction))
        type(field(R.string.transaction_amount_label), "25.5")

        // What was typed has to survive the activity being rebuilt, as on a rotation
        rule.activityRule.scenario.recreate()
        waitFor(field(R.string.transaction_amount_label) and hasText("25.5"))

        rule.onNode(button(R.string.transaction_category_select)).performScrollTo().performClick()
        // Near the top of the alphabetical list, so it is on screen without scrolling
        tap(button(R.string.category_expense_bills))
        rule.onNode(button(R.string.add_transaction_submit)).performScrollTo().performClick()

        waitFor(hasText("74.50", substring = true))
        // A line of a list is one sentence for a screen reader
        waitFor(hasContentDescription("25.50", substring = true))

        // Signing out leaves nothing behind that would act on the next session
        tap(button(R.string.action_back))
        // Home tells what was spent, and the Transactions tab has it too
        waitFor(hasText(text(R.string.home_spent_this_month)))
        tap(button(R.string.wallet_transactions))
        waitFor(hasContentDescription("25.50", substring = true))
        tap(button(R.string.nav_home))
        tap(button(R.string.nav_settings))
        waitFor(button(R.string.settings_sign_out))
        rule.onNode(button(R.string.settings_sign_out)).performScrollTo().performClick()
        tap(button(R.string.settings_sign_out) and hasAnyAncestor(isDialog()))
        tap(button(R.string.login_guest))
        waitFor(hasContentDescription("Pocket", substring = true))
        tap(button(R.string.nav_settings))
        waitFor(button(R.string.settings_sign_out))
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}
