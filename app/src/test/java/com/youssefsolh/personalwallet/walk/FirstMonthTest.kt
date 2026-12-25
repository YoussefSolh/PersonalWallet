package com.youssefsolh.personalwallet.walk

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import com.youssefsolh.personalwallet.data.local.entity.RecurringTransactionEntity
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
        app.submit(R.string.action_save_changes, R.string.wallet_current_balance_label)
    }

    private fun spend(amount: String) {
        app.type(R.string.transaction_amount_label, amount)
        app.tap(R.string.category_expense_groceries)
        app.submit(R.string.action_save, R.string.transaction_amount_label)
    }

    /** Stored straight away: in the form for it a category is chosen in a dialog that these tests can't use. */
    private fun addBillDueToday(name: String, amount: String) = runBlocking(Dispatchers.IO) {
        val (wallet, owner) = app.database.query("SELECT id, userId FROM wallets", null).use {
            it.moveToFirst()
            it.getString(0) to it.getString(1)
        }
        val now = System.currentTimeMillis()
        app.database.recurringTransactionDao().insert(
            RecurringTransactionEntity(
                id = "bill", userId = owner, amount = amount, type = TransactionType.EXPENSE.name, description = name,
                categoryId = "expense_bills", fromWalletId = wallet, toWalletId = null,
                frequency = RecurrenceFrequency.MONTHLY.name, startDate = now, nextIndex = 0, isPaused = false,
                createdAt = now, updatedAt = now, asksFirst = true
            )
        )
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
        app.submit(R.string.action_save_changes, R.string.wallet_current_balance_label)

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
        app.submit(R.string.action_save, R.string.transaction_amount_label)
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
        app.tap(hasText(app.text(R.string.account_bank)) and hasClickAction())
        app.type(R.string.wallet_name_label, "Trip")
        app.type(R.string.wallet_starting_balance_label, "150")
        app.tap(hasText(app.text(R.string.wallet_currency_label)) and hasClickAction())
        app.search("KWD")
        app.tap(hasText("KWD", substring = true) and hasClickAction() and !hasSetTextAction())
        app.submit(R.string.add_wallet_submit, R.string.wallet_name_label)

        // It has three decimals of its own, and is left out of the total by name
        app.see("150.000")
        app.see(R.string.without_rate_note, "Trip (KWD)")
        app.tap(R.string.home_set_rate)
        app.tap(app.line("KWD"))
        val rate = app.text(R.string.currency_rate_label, "USD", 1)
        app.type(rate, "0.3")
        app.submit(R.string.action_save_changes, rate)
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
        app.submit(R.string.budget_add, R.string.budget_amount_label)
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
        addBillDueToday("Electricity", "30")

        app.see(R.string.notice_bill_title, "Electricity")
        app.tap(R.string.notice_bill_action)
        app.type(R.string.transaction_amount_label, "33.40")
        app.submit(R.string.bill_add, R.string.transaction_amount_label)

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
        app.submit(R.string.goal_submit, R.string.goal_name_label)

        app.tap(R.string.goal_put_aside)
        app.type(R.string.transaction_amount_label, "60")
        app.submit(R.string.goal_put_aside, R.string.transaction_amount_label)
        app.see(R.string.goal_reached_title)

        app.pressBack()
        app.tap(R.string.nav_home)
        app.see("$100.00")
        app.see(R.string.home_put_aside, "$60.00")
    }
}
