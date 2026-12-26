package com.youssefsolh.personalwallet.walk

import android.app.NotificationManager
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every tour from its beginning to its end, on the real pages and with a real database, by someone who does what it
 * says. A place that a page no longer marks is passed over by the tour, and then the words are missed here.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h800dp-xhdpi")
class TempMany2Test(private val round: Int) {

    @get:Rule(order = 0)
    val rule = createEmptyComposeRule()

    @get:Rule(order = 1)
    val app = WholeApp(rule)

    private val burning = java.util.concurrent.atomic.AtomicBoolean(true)

    @Before
    fun burn() = repeat(2) { Thread { while (burning.get()) Math.sqrt(System.nanoTime().toDouble()) }.apply { isDaemon = true }.start() }

    @org.junit.After
    fun stop() = burning.set(false)

    /** Otherwise there would never be anything to ask for. */
    @Before
    fun allowNoNotifications() = shadowOf(app.context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)

    private fun says(id: Int, vararg names: Int) = app.waitFor(hasText(app.text(id, *names.map { app.text(it) }.toTypedArray())))

    /** As it was saved. On Home the wallet may be further down, where nothing is drawn. */
    private fun currencyOf(wallet: String): String? =
        app.database.openHelper.readableDatabase.query("SELECT currency FROM wallets WHERE name = ?", arrayOf<Any?>(wallet)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun isOver() {
        rule.waitForIdle()
        assertThat(app.isShown(R.string.guide_end)).isFalse()
        assertThat(app.isShown(R.string.guide_waits)).isFalse()
        assertThat(app.askedPermissions).isEmpty()
    }

    private fun beginTheFirst() {
        app.open()
        app.tap(R.string.first_start_begin)
        says(R.string.guide_offer_text)
        app.tap(R.string.guide_offer_yes)
        says(R.string.guide_purse)
    }

    /** By way of the manual. */
    private fun begin(chapter: Int) {
        app.setUp()
        app.tap(R.string.nav_settings)
        app.tap(app.line(app.text(R.string.manual_hint)))
        app.tap(app.line(app.text(chapter)))
        app.tap(R.string.manual_show_me)
    }

    private fun enterAnExpense() {
        says(R.string.guide_expense)
        app.tap(R.string.shortcut_add_expense)
        says(R.string.guide_expense_amount)
        app.type(R.string.transaction_amount_label, "3.50")
        app.tap(R.string.guide_next)
        says(R.string.guide_expense_category)
        app.tap(R.string.category_expense_groceries)
        says(R.string.guide_expense_save, R.string.action_save)
        app.tap(R.string.action_save)
        says(R.string.guide_latest)
        app.waitFor(hasContentDescription("3.50", substring = true))
        app.tap(R.string.guide_next)
        says(R.string.guide_total)
    }

    @Test
    fun `the first tour leads a new user from an empty purse to what is left`() {
        beginTheFirst()
        app.tap(R.string.home_first_balance)
        says(R.string.guide_purse_amount)
        app.type(R.string.wallet_current_balance_label, "100")
        app.tap(R.string.guide_next)
        says(R.string.guide_purse_save)
        app.tap(R.string.action_save_changes)

        says(R.string.guide_elsewhere)
        app.tap(R.string.dashboard_add_wallet)
        says(R.string.guide_wallet_kind)
        // There are so many kinds that the words come first
        app.tap(R.string.guide_show_place)
        assertThat(app.isShown(R.string.guide_next)).isFalse()
        app.tap(R.string.account_bank)
        says(R.string.guide_wallet_name)
        assertThat(app.isShown(R.string.guide_next)).isFalse()
        app.type(R.string.wallet_name_label, "My bank")
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_balance)
        app.type(R.string.wallet_starting_balance_label, "500")
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_currency)
        app.tap(app.line("USD"))
        // The tour waits while all currencies are there to choose from
        app.search("Norw")
        app.tap(app.line("NOK"))
        says(R.string.guide_wallet_currency)
        app.see("NOK")
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_save)
        app.tap(R.string.add_wallet_submit)

        // The next step comes when the wallet was saved
        says(R.string.guide_expense)
        assertThat(currencyOf("My bank")).isEqualTo("NOK")
        enterAnExpense()
        // Without a rate the crowns are not in the total
        app.see("96.50")
        app.tap(R.string.guide_next)
        says(R.string.guide_manual, R.string.manual_title)
        app.tap(R.string.guide_done)
        isOver()
    }

    @Test
    fun `whoever adds a credit card is offered reminders, and Android asks nothing before the end`() {
        beginTheFirst()
        app.tap(R.string.guide_not_now)
        says(R.string.guide_elsewhere)
        app.tap(R.string.dashboard_add_wallet)
        says(R.string.guide_wallet_kind)
        // There are so many kinds that the words come first
        app.tap(R.string.guide_show_place)
        app.tap(R.string.card_title)
        says(R.string.guide_wallet_name)
        app.type(R.string.wallet_name_label, "Visa")
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_balance)
        app.tap(R.string.guide_next)
        says(R.string.guide_card_days)
        app.type(R.string.card_statement_day_label, "5")
        app.type(R.string.card_due_day_label, "20")
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_currency)
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_save)
        app.tap(R.string.add_wallet_submit)

        says(R.string.guide_expense)
        app.tap(R.string.guide_not_now)
        says(R.string.guide_total)
        app.tap(R.string.guide_next)
        says(R.string.guide_remind)
        app.tap(R.string.guide_yes)
        says(R.string.guide_remind_kinds)
        assertThat(app.askedPermissions).isEmpty()
        app.tap(R.string.guide_done)
        // It was held back until now: the user has entered a due day
        rule.waitUntil(WholeApp.TIMEOUT_MS) {
            // The main thread of these tests works only while somebody waits for it
            rule.waitForIdle()
            app.askedPermissions.isNotEmpty()
        }
    }

    @Test
    fun `whoever enters nothing gets to the end as well, and nothing was saved`() {
        beginTheFirst()
        listOf(R.string.guide_purse, R.string.guide_elsewhere, R.string.guide_expense).forEach {
            says(it)
            app.tap(R.string.guide_not_now)
        }
        says(R.string.guide_total)
        app.tap(R.string.guide_next)
        app.tap(R.string.guide_done)
        isOver()
        app.see(R.string.home_first_title)
    }

    @Test
    fun `the tour of accounts and cards`() {
        begin(R.string.manual_wallets_title)
        says(R.string.guide_elsewhere)
        app.tap(R.string.guide_not_now)
        says(R.string.guide_wallets_list)
        app.tap(R.string.guide_next)
        says(R.string.guide_wallets_transfer, R.string.action_add, R.string.type_transfer)
        app.tap(R.string.guide_done)
        isOver()
    }

    @Test
    fun `the tour of reminders`() {
        begin(R.string.manual_reminders_title)
        says(R.string.guide_reminders_open)
        app.tap(R.string.nav_settings)
        says(R.string.guide_tap_here)
        app.tap(app.line(app.text(R.string.reminders_hint)))
        says(R.string.guide_remind_kinds)
        app.tap(R.string.guide_next)
        says(R.string.guide_cards_open)
        app.tap(app.line(app.text(R.string.reminders_cards)))
        says(R.string.guide_cards_when)
        app.tap(R.string.guide_next)
        says(R.string.guide_cards_how)
        app.tap(R.string.guide_next)
        says(R.string.guide_bell)
        app.tap(R.string.guide_done)
        isOver()
    }

    @Test
    fun `the tour of backups`() {
        begin(R.string.manual_backup_title)
        says(R.string.guide_backup_open)
        app.tap(R.string.nav_settings)
        says(R.string.guide_tap_here)
        app.tap(app.line(app.text(R.string.settings_backup)))
        listOf(R.string.guide_backup_state, R.string.guide_backup_folder, R.string.guide_backup_drive).forEach {
            says(it)
            app.tap(R.string.guide_next)
        }
        says(R.string.guide_backup_password)
        app.tap(R.string.guide_done)
        isOver()
    }

    @Test
    fun `the tour of budgets`() {
        begin(R.string.manual_planning_title)
        says(R.string.guide_budget_open)
        app.tap(R.string.planning_start_budget)
        says(R.string.guide_budget_purpose)
        assertThat(app.isShown(R.string.guide_next)).isFalse()
        app.tap(R.string.budget_all_spending)
        says(R.string.guide_budget_amount)
        app.type(R.string.budget_amount_label, "300")
        app.tap(R.string.guide_next)
        says(R.string.guide_budget_save)
        app.tap(R.string.budget_add)
        says(R.string.guide_budget_list)
        app.tap(R.string.guide_done)
        isOver()
    }

    @Test
    fun `the tour of quicker ways to enter something`() {
        begin(R.string.manual_entries_title)
        says(R.string.guide_entry_open)
        app.tap(R.string.shortcut_add_expense)
        says(R.string.guide_entry_sentence, R.string.sentence_example)
        app.tap(R.string.guide_next)
        says(R.string.guide_expense_category)
        app.tap(R.string.category_expense_groceries)
        says(R.string.guide_entry_split, R.string.split_action)
        app.tap(R.string.guide_done)
        isOver()
    }

    @Test
    fun `a page says once what it is good for`() {
        app.setUp()
        app.tap(R.string.nav_reports)
        app.see(R.string.guide_tip_reports)
        app.tap(R.string.planning_title)
        app.see(R.string.guide_tip_planning)
        app.tap(R.string.cd_notice_close)
        app.tap(R.string.nav_home)
        app.tap(R.string.planning_title)
        app.see(R.string.planning_start_budget)
        assertThat(app.isShown(R.string.guide_tip_planning)).isFalse()
        app.tap(R.string.nav_home)
        app.tap(R.string.nav_settings)
        app.tap(app.line(app.text(R.string.settings_backup)))
        app.see(R.string.guide_tip_backup)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun rounds(): List<Array<Any>> = (1..12).map { arrayOf<Any>(it) }
    }
}
