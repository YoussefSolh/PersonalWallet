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
class TempSlowNewTest(private val round: Int) {

    @get:Rule(order = 0)
    val rule = createEmptyComposeRule()

    @get:Rule(order = 1)
    val app = WholeApp(rule)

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
        val isHeld = java.util.concurrent.CountDownLatch(1)
        Thread { app.database.runInTransaction { isHeld.countDown(); Thread.sleep(2_000) } }.start()
        isHeld.await()
        app.tap(R.string.add_wallet_submit)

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

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun rounds(): List<Array<Any>> = (1..5).map { arrayOf<Any>(it) }
    }
}
