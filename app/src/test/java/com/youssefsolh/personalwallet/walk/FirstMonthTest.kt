package com.youssefsolh.personalwallet.walk

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What people do in their first month, from screen to screen in the whole app, and what the screens say about it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h1100dp-xhdpi")
class FirstMonthTest {

    @get:Rule(order = 0)
    val rule = createEmptyComposeRule()

    @get:Rule(order = 1)
    val app = WholeApp(rule)

    /** The first wallet, with what is in it. */
    private fun startWith(balance: String) {
        app.setUp()
        app.tap(R.string.home_first_balance)
        app.type(R.string.wallet_current_balance_label, balance)
        app.tap(R.string.action_save_changes)
        app.waitFor(app.button(R.string.nav_home))
    }

    private fun spend(amount: String) {
        app.type(R.string.transaction_amount_label, amount)
        app.tap(R.string.category_expense_groceries)
        app.tap(R.string.action_save)
    }

    private val groceries get() = app.line(app.text(R.string.category_expense_groceries))

    @Test
    fun `whoever starts with an expense learns why the total is below zero`() {
        app.setUp()
        app.tap(R.string.shortcut_add_expense)
        spend("45")
        app.see(R.string.notice_below_zero_title, app.text(R.string.first_wallet_name))

        app.tap(R.string.notice_below_zero_action)
        app.type(R.string.wallet_current_balance_label, "500")
        app.tap(R.string.action_save_changes)

        app.see("$500.00")
        app.waitUntilGone(R.string.notice_below_zero_text)
    }

    @Test
    fun `a mistake is corrected, and what was deleted comes back`() {
        app.setUp()
        app.tap(R.string.shortcut_add_expense)
        spend("45")

        app.tap(groceries)
        app.tap(R.string.action_edit)
        app.type(R.string.transaction_amount_label, "54")
        app.tap(R.string.action_save)
        app.see("-$54.00")

        app.tap(groceries)
        app.tap(R.string.action_delete)
        app.waitFor(hasText(app.text(R.string.transaction_deleted)))
        app.tap(R.string.action_undo)
        app.see("-$54.00")
    }

    @Test
    fun `a wallet in another currency counts as soon as there is a rate`() {
        app.setUp()
        app.tap(R.string.dashboard_add_wallet)
        app.type(R.string.wallet_name_label, "Trip")
        app.type(R.string.wallet_starting_balance_label, "150")
        app.tap(hasText(app.text(R.string.wallet_currency_label)) and hasClickAction())
        app.search("KWD")
        app.tap(hasText("KWD", substring = true) and hasClickAction() and !hasSetTextAction())
        app.tap(R.string.add_wallet_submit)

        // It has three decimals of its own, and is left out of the total by name
        app.see("150.000")
        app.see(R.string.without_rate_note, "Trip (KWD)")
        app.tap(R.string.home_set_rate)
        app.tap(app.line("KWD"))
        app.type(app.text(R.string.currency_rate_label, "USD", 1), "0.3")
        app.tap(R.string.action_save_changes)
        app.pressBack()
        app.see("$500.00")
    }

    @Test
    fun `a budget says by how much it was exceeded, on Planning and on Home`() {
        app.setUp()
        app.tap(R.string.planning_title)
        app.tap(R.string.planning_start_budget)
        app.tap(R.string.budget_all_spending)
        app.type(R.string.budget_amount_label, "50")
        app.tap(R.string.budget_add)
        app.see(R.string.budget_left, "$50.00")

        app.tap(R.string.nav_home)
        app.tap(R.string.shortcut_add_expense)
        spend("54")
        app.see(R.string.budget_over, "$4.00")
        app.tap(R.string.planning_title)
        app.see(R.string.budget_over, "$4.00")
    }

    @Test
    fun `a bill asks on its day and can be another amount`() {
        app.setUp()
        app.tap(R.string.planning_title)
        app.tap(R.string.planning_start_bill)
        app.type(R.string.transaction_amount_label, "30")
        app.type(R.string.transaction_description_optional_label, "Electricity")
        app.tap(hasText(app.text(R.string.recurring_asks_title)) and hasClickAction())
        app.tap(R.string.recurring_submit)

        app.tap(R.string.nav_home)
        app.see(R.string.notice_bill_title, "Electricity")
        app.tap(R.string.notice_bill_action)
        app.type(R.string.transaction_amount_label, "33.40")
        app.tap(R.string.bill_add)

        app.see("-$33.40")
        app.waitUntilGone(R.string.notice_bill_title, "Electricity")
    }

    @Test
    fun `money put aside for a goal was not spent`() {
        startWith("100")
        app.tap(R.string.planning_title)
        app.tap(R.string.goal_add)
        app.type(R.string.goal_name_label, "Bike")
        app.type(R.string.goal_target_label, "60")
        app.tap(R.string.goal_submit)

        app.tap(R.string.goal_put_aside)
        app.type(R.string.transaction_amount_label, "60")
        app.tap(R.string.goal_put_aside)
        app.see(R.string.goal_reached_title)

        app.pressBack()
        app.tap(R.string.nav_home)
        app.see("$100.00")
        app.see(R.string.home_put_aside, "$60.00")
    }
}
