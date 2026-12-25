package com.youssefsolh.personalwallet

import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
    val mainThread = MainThreadWatch()

    @get:Rule(order = 1)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 2)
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
        // The tour is offered once, right at the beginning
        tap(button(R.string.guide_offer_later))
        // The first wallet is there already
        scrollTo(wallet(text(R.string.first_wallet_name)))

        scrollTo(button(R.string.dashboard_add_wallet))
        tap(button(R.string.dashboard_add_wallet))
        tap(button(R.string.account_bank))
        type(field(R.string.wallet_name_label), "Pocket")
        type(field(R.string.wallet_starting_balance_label), "100")
        rule.onNode(button(R.string.add_wallet_submit)).performScrollTo().performClick()

        scrollTo(wallet("Pocket"))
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
        tap(button(R.string.guide_offer_later))
        scrollTo(wallet(text(R.string.first_wallet_name)))
        // After the last wallet, so there is no other one between them
        scrollTo(button(R.string.dashboard_add_wallet))
        rule.onNode(wallet("Pocket")).assertDoesNotExist()
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}
