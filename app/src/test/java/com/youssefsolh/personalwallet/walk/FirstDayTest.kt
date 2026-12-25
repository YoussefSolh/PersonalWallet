package com.youssefsolh.personalwallet.walk

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config

/**
 * The first minutes with the app, on phones as they are sold in different countries. Each has its
 * own currency, digits and separators, and the amounts are typed the way people there write them.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h1100dp-xhdpi")
class FirstDayTest(private val phone: Phone) {

    /** What someone in the country sees and types. */
    data class Phone(val tag: String, val currency: String, val has: String, val spends: String, val left: String) {
        override fun toString() = tag
    }

    @get:Rule(order = 0)
    val rule = createEmptyComposeRule()

    @get:Rule(order = 1)
    val app = WholeApp(rule)

    @Test
    fun `from the first screen to the first expense`() {
        app.open(phone.tag)
        app.see(phone.currency)
        app.tap(R.string.first_start_begin)
        app.tap(R.string.guide_offer_later)

        app.tap(R.string.home_first_balance)
        app.type(R.string.wallet_current_balance_label, phone.has)
        app.submit(R.string.action_save_changes, R.string.wallet_current_balance_label)

        app.tap(R.string.shortcut_add_expense)
        app.type(R.string.transaction_amount_label, phone.spends)
        app.tap(R.string.category_expense_groceries)
        app.submit(R.string.action_save, R.string.transaction_amount_label)

        // The total, and that it can be taken back
        app.see(phone.left)
        app.waitFor(app.button(R.string.action_undo))
        app.waitFor(app.line(app.text(R.string.category_expense_groceries)))
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0}")
        fun phones(): List<Array<Any>> = listOf(
            Phone("ar-EG", currency = "EGP", has = "١٠٠٠", spends = "١٢٫٥٠", left = "٩٨٧٫٥٠"),
            Phone("pt-BR", currency = "BRL", has = "1.000,00", spends = "12,50", left = "987,50"),
            Phone("hi-IN", currency = "INR", has = "1,00,000", spends = "12.50", left = "99,987.50"),
            Phone("de-DE", currency = "EUR", has = "1.000", spends = "12,50", left = "987,50")
        ).map { arrayOf(it) }
    }
}
