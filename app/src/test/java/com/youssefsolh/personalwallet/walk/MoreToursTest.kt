package com.youssefsolh.personalwallet.walk

import android.app.NotificationManager
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.OpenRequests
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every tour from its beginning to its end, on the real pages and with a real database, by someone who does what it
 * says. A place that a page no longer marks is passed over by the tour, and then the words are missed here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h800dp-xhdpi")
class MoreToursTest {

    @get:Rule(order = 0)
    val rule = createEmptyComposeRule()

    @get:Rule(order = 1)
    val app = WholeApp(rule)

    /** Otherwise there would never be anything to ask for. */
    @Before
    fun allowNoNotifications() = shadowOf(app.context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)

    private fun says(id: Int, vararg names: Int) = app.waitFor(hasText(app.text(id, *names.map { app.text(it) }.toTypedArray())))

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

    private fun toTheKinds() {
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
        app.tap(R.string.guide_show_place)
    }

    private fun letPass(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            Thread.sleep(20)
        }
    }

    @Test
    fun `after the purse a debit card can be added`() {
        toTheKinds()
        app.tap(R.string.debit_card_title)
        letPass(4000)
        assertThat(app.isShown(R.string.guide_expense)).isFalse()
        assertThat(app.isShown(R.string.debit_card_add)).isTrue()
    }

    @Test
    fun `without the purse a debit card can be added`() {
        beginTheFirst()
        app.tap(R.string.guide_not_now)
        says(R.string.guide_elsewhere)
        app.tap(R.string.dashboard_add_wallet)
        says(R.string.guide_wallet_kind)
        app.tap(R.string.guide_show_place)
        app.tap(R.string.debit_card_title)
        letPass(4000)
        assertThat(app.isShown(R.string.guide_expense)).isFalse()
        assertThat(app.isShown(R.string.debit_card_add)).isTrue()
    }

    @Test
    fun `a form that is opened from a widget stays open`() {
        toTheKinds()
        OpenRequests.ask(AddTransactionRoute())
        letPass(4000)
        assertThat(app.isShown(R.string.transaction_amount_label)).isTrue()
    }

    @Test
    fun `the currency can be changed when the tour speaks of it`() {
        toTheKinds()
        app.tap(R.string.account_bank)
        says(R.string.guide_wallet_name)
        app.type(R.string.wallet_name_label, "My bank")
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_balance)
        app.type(R.string.wallet_starting_balance_label, "500")
        app.tap(R.string.guide_next)
        says(R.string.guide_wallet_currency)
        rule.onAllNodes(hasText("USD", substring = true) and hasClickAction()).onFirst().performTouchInput { click() }
        letPass(2000)
        assertThat(app.isShown(R.string.guide_wallet_currency)).isFalse()
    }
}
