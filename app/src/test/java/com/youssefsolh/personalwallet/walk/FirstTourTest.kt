package com.youssefsolh.personalwallet.walk

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The tour after the first start, on the real pages and with a real database, by someone who does what it says. */
@RunWith(RobolectricTestRunner::class)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h800dp-xhdpi")
class FirstTourTest {

    @get:Rule(order = 0)
    val rule = createEmptyComposeRule()

    @get:Rule(order = 1)
    val app = WholeApp(rule)

    private fun says(id: Int, vararg names: Any) = app.waitFor(hasText(app.text(id, *names)))

    private fun begin() {
        app.open()
        app.tap(R.string.first_start_begin)
        says(R.string.guide_offer_text)
        app.tap(R.string.guide_offer_yes)
    }

    @Test
    fun `an expense that is entered on the way is seen on Home`() {
        begin()
        says(R.string.guide_purse)
        app.tap(R.string.guide_not_now)
        says(R.string.guide_elsewhere)
        app.tap(R.string.guide_not_now)

        says(R.string.guide_expense)
        app.tap(R.string.shortcut_add_expense)
        says(R.string.guide_expense_amount)
        app.type(R.string.transaction_amount_label, "3.50")
        app.tap(R.string.guide_next)
        says(R.string.guide_expense_category)
        app.tap(R.string.category_expense_groceries)
        says(R.string.guide_expense_save, app.text(R.string.action_save))
        app.tap(R.string.action_save)

        says(R.string.guide_latest)
        app.waitFor(hasContentDescription("3.50", substring = true))
        app.tap(R.string.guide_next)
        says(R.string.guide_total)
        app.tap(R.string.guide_next)
        says(R.string.guide_manual, app.text(R.string.manual_title))
        app.tap(R.string.guide_done)
        rule.waitForIdle()
        assertThat(app.isShown(R.string.guide_pane)).isFalse()
        app.tap(R.string.nav_settings)
        app.see(R.string.manual_title)
    }

    @Test
    fun `whoever enters nothing gets to the end as well, and nothing was saved`() {
        begin()
        listOf(R.string.guide_purse, R.string.guide_elsewhere, R.string.guide_expense).forEach {
            says(it)
            app.tap(R.string.guide_not_now)
        }
        says(R.string.guide_total)
        app.tap(R.string.guide_next)
        app.tap(R.string.guide_done)
        app.see(R.string.home_first_title)
    }

    @Test
    fun `the manual starts a tour that finds its way`() {
        app.setUp()
        app.tap(R.string.nav_settings)
        app.tap(app.line(app.text(R.string.manual_title)))
        app.tap(app.line(app.text(R.string.manual_entries_title)))
        app.tap(R.string.manual_show_me)
        says(R.string.guide_entry_open)
        app.tap(R.string.shortcut_add_expense)
        says(R.string.guide_entry_sentence, app.text(R.string.sentence_example))
    }
}
