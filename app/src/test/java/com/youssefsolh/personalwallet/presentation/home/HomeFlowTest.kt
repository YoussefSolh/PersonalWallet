package com.youssefsolh.personalwallet.presentation.home

import android.content.ComponentName
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dataStore
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.di.DatabaseModule
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.navigation.OpenRequests
import com.youssefsolh.personalwallet.presentation.navigation.TransactionsRoute
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * One transaction on its way through the whole app: Home, the tabs, the details and the reports. The
 * parts are tested one by one elsewhere; this is about how they fit together, on a real database that
 * is only not encrypted.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h1200dp-xhdpi")
class HomeFlowTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private val app: WalletApplication = ApplicationProvider.getApplicationContext()
    private val database = WalletDatabase.buildDatabase(app)
    private lateinit var activity: ActivityController<MainActivity>

    @Before
    fun openTheAppWithOneTransaction() {
        mockkObject(DatabaseModule, WorkManager.Companion)
        every { DatabaseModule.provideWalletDatabase(any()) } returns database
        // On a phone it is started by a provider, and there is none in these tests
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        runBlocking {
            UserPreferences(app, app.dataStore).setAppLockEnabled(false)
            app.dataStore.edit { it[stringPreferencesKey("data_owner")] = OWNER }
            database.currencyDao().insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true).toEntity())
            database.walletDao().insertWallet(
                Wallet(id = "pocket", name = "Pocket", balance = BigDecimal("74.50"), openingBalance = BigDecimal("100")).toEntity(OWNER)
            )
            database.transactionDao().insertTransaction(
                Transaction(
                    id = "shop", amount = BigDecimal("25.50"), type = TransactionType.EXPENSE, description = "Weekly shop",
                    categoryId = "expense_groceries", fromWalletId = "pocket", toWalletId = null
                ).toEntity(OWNER)
            )
        }
        activity = Robolectric.buildActivity(
            MainActivity::class.java, Intent.makeMainActivity(ComponentName(app, MainActivity::class.java))
        ).setup()
    }

    @After
    fun close() {
        activity.close()
        unmockkObject(DatabaseModule, WorkManager.Companion)
    }

    private fun name(@StringRes id: Int): String = app.getString(id)

    /** A line of a list, by a part of what a screen reader says for it. */
    private fun line(text: String) = hasContentDescription(text, substring = true) and hasClickAction()

    private fun button(@StringRes id: Int) = (hasText(name(id)) or hasContentDescription(name(id))) and hasClickAction()

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(matcher, TIMEOUT_MS)

    private fun tap(matcher: SemanticsMatcher) {
        waitFor(matcher)
        rule.onNode(matcher).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `a transaction that was deleted by mistake comes back, and so does the balance`() {
        waitFor(line("$74.50"))
        tap(line("Weekly shop"))
        tap(button(R.string.action_delete))

        waitFor(hasText(name(R.string.transaction_deleted)))
        waitFor(line("$100.00"))
        // It was the only one
        waitFor(hasText(name(R.string.home_first_title)))

        tap(button(R.string.action_undo))
        waitFor(line("Weekly shop"))
        waitFor(line("$74.50"))
    }

    @Test
    fun `what was deleted some time ago is put back from the list's menu`() {
        tap(line("Weekly shop"))
        tap(button(R.string.action_delete))
        waitFor(line("$100.00"))

        tap(button(R.string.wallet_transactions))
        tap(button(R.string.action_more))
        tap(button(R.string.deleted_title))
        tap(line("Weekly shop") and isOff())
        waitFor(line("Weekly shop") and isOn())
        tap(button(R.string.deleted_put_back_action))
        waitFor(hasText(name(R.string.deleted_empty_title)))

        tap(button(R.string.action_back))
        waitFor(line("Weekly shop"))
        tap(button(R.string.nav_home))
        waitFor(line("$74.50"))
    }

    @Test
    fun `what is entered from Home is there at once, undone or repeated with a tap`() {
        tap(button(R.string.action_add))
        // The form has found the wallet by itself
        val amount = hasSetTextAction() and hasText(name(R.string.transaction_amount_label))
        waitFor(amount)
        rule.onNode(amount).performTextInput("4.5")
        tap(button(R.string.action_save))
        waitFor(line("$4.50"))
        waitFor(line("$70.00"))

        tap(button(R.string.action_undo))
        waitFor(line("$74.50"))

        tap(line("Weekly shop"))
        tap(button(R.string.action_repeat))
        waitFor(hasSetTextAction() and hasText("25.5", substring = true))
        tap(button(R.string.action_save))
        waitFor(line("$49.00"))
        rule.waitUntilNodeCount(line("Weekly shop"), 2, TIMEOUT_MS)
    }

    @Test
    fun `the search and the list behind a number in the report find it, too`() {
        tap(button(R.string.wallet_transactions))
        waitFor(line("Weekly shop"))
        tap(button(R.string.action_search))
        waitFor(hasSetTextAction())
        rule.onNode(hasSetTextAction()).performTextInput("weekly")
        waitFor(hasText("1 transaction") and hasText("Out $25.50"))

        tap(button(R.string.nav_reports))
        val groceries = hasText(name(R.string.category_expense_groceries)) and hasClickAction()
        waitFor(groceries)
        rule.onNode(groceries).performScrollTo().performClick()
        waitFor(hasText("1 transaction") and hasText("Out $25.50"))
        waitFor(line("Weekly shop"))

        tap(button(R.string.action_back))
        waitFor(hasText(name(R.string.nav_reports)) and isSelected())
    }

    @Test
    fun `a wallet is compared with the bank, and what is missing here is added`() {
        tap(line("$74.50"))
        tap(button(R.string.action_more))
        tap(button(R.string.compare_title))

        // The bank has taken a fee of 2.50, too
        val balance = hasSetTextAction() and hasText(name(R.string.compare_bank_label))
        waitFor(balance)
        rule.onNode(balance).performTextInput("72")
        val shop = isToggleable() and hasContentDescription("Weekly shop", substring = true)
        waitFor(shop and isOff())
        rule.onNode(shop).performClick()
        waitFor(hasText("$2.50 less than what you marked"))

        tap(button(R.string.compare_add_missing))
        waitFor(hasSetTextAction() and hasText("2.50"))
        tap(button(R.string.action_save))

        // What was entered from here is found already
        waitFor(hasText(name(R.string.compare_match)))
        waitFor(isToggleable() and isOn() and hasContentDescription("$2.50", substring = true))
        tap(button(R.string.action_back))
        waitFor(line("Weekly shop") and hasContentDescription(name(R.string.cd_compare_found), substring = true))
    }

    @Test
    fun `a transfer from the menu of a wallet says what arrived in another currency, and can be put right`() {
        runBlocking {
            database.currencyDao().insertCurrency(
                Currency("EUR", "Euro", "€", exchangeRateToDefault = BigDecimal("0.90")).toEntity()
            )
            database.walletDao().insertWallet(
                Wallet(id = "trip", name = "Trip", balance = BigDecimal("10"), openingBalance = BigDecimal("10"), currency = "EUR").toEntity(OWNER)
            )
        }
        tap(line("$74.50"))
        tap(button(R.string.action_more))
        tap(button(R.string.wallet_menu_transfer))

        // From the wallet it was opened from, and there is only one other
        val received = hasSetTextAction() and hasText(name(R.string.transfer_received_label))
        waitFor(received)
        rule.onNode(hasSetTextAction() and hasText(name(R.string.transaction_amount_label))).performTextInput("20")
        waitFor(received and hasText("18.00"))
        tap(button(R.string.action_save))
        waitFor(hasText("$54.50"))

        // The bank had another rate
        tap(line("Trip"))
        tap(button(R.string.action_edit))
        waitFor(received and hasText("18.00"))
        rule.onNode(received).performTextReplacement("17.40")
        tap(button(R.string.action_save))
        waitFor(hasText("$54.50"))
        tap(button(R.string.action_back))
        waitFor(line("€27.40"))
    }

    @Test
    fun `the wallet, the plans and the settings are one tap away, and Back leads home`() {
        val home = hasText(name(R.string.nav_home)) and isSelected()
        // The line of the wallet
        tap(line("$74.50"))
        waitFor(line("Weekly shop"))
        tap(button(R.string.action_back))
        waitFor(home)

        tap(button(R.string.nav_settings))
        waitFor(hasText(name(R.string.settings_section_app)))
        tap(button(R.string.action_back))
        waitFor(home)

        tap(button(R.string.planning_title))
        waitFor(hasText(name(R.string.budgets_title)))
        activity.get().onBackPressedDispatcher.onBackPressed()
        waitFor(home)
    }

    @Test
    fun `a form with something on it is not lost by going back or by a notification`() {
        val home = hasText(name(R.string.nav_home)) and isSelected()
        val amount = hasSetTextAction() and hasText(name(R.string.transaction_amount_label))
        fun goBack() = activity.get().onBackPressedDispatcher.onBackPressed()

        // Nothing is asked about one that was only opened
        tap(button(R.string.action_add))
        waitFor(amount)
        goBack()
        waitFor(home)

        tap(button(R.string.action_add))
        waitFor(amount)
        rule.onNode(amount).performTextInput("4.5")
        rule.waitForIdle()
        goBack()
        tap(button(R.string.discard_keep))
        val typed = hasSetTextAction() and hasText("4.5", substring = true)
        waitFor(typed)

        OpenRequests.ask(TransactionsRoute)
        waitFor(line("Weekly shop"))
        tap(button(R.string.action_back))
        waitFor(typed)

        tap(button(R.string.action_back))
        tap(button(R.string.discard_confirm))
        waitFor(home)
        waitFor(line("$74.50"))
    }

    @Test
    fun `a budget leads to what was spent from it, from there to its form, and is gone after deleting`() {
        val groceries = name(R.string.category_expense_groceries)
        val budget = Budget(id = "b", categoryId = "expense_groceries", amount = BigDecimal("100"), currency = "USD")
        runBlocking { database.budgetDao().insertBudget(budget.toEntity(OWNER)) }

        tap(button(R.string.planning_title))
        tap(hasContentDescription(app.getString(R.string.cd_planning_show_all, name(R.string.budgets_title))))
        val card = hasText(groceries) and hasText("$25.50 of $100.00 spent") and hasClickAction()
        val pencil = hasContentDescription(app.getString(R.string.cd_category_edit, groceries)) and hasClickAction()
        val form = hasSetTextAction() and hasText("100.00", substring = true)
        tap(pencil)
        waitFor(form)
        tap(button(R.string.action_back))

        tap(card)
        waitFor(line("Weekly shop"))
        tap(button(R.string.budget_edit))
        waitFor(form)
        tap(button(R.string.action_delete))
        // Not back to the page of a budget that is not there any more
        waitFor(hasText(name(R.string.budgets_empty_title)))
        tap(button(R.string.action_undo))
        waitFor(card)
    }

    @Test
    fun `what was deleted on one screen can be brought back on the next`() {
        val climbing = Category("climbing", "Climbing", "🧗", "#009688", TransactionType.EXPENSE, isCustom = true)
        runBlocking { database.categoryDao().insertCategory(climbing.toEntity(OWNER)) }
        val inTheList = hasContentDescription(app.getString(R.string.cd_category_delete, climbing.name)) and hasClickAction()
        fun isThere() = runBlocking { database.categoryDao().getCategoryById(OWNER, climbing.id) } != null

        tap(button(R.string.nav_settings))
        tap(button(R.string.settings_categories))
        tap(inTheList)
        waitFor(hasText(app.getString(R.string.deleted_notice, climbing.name)))
        assertThat(isThere()).isFalse()

        tap(button(R.string.action_back))
        waitFor(hasText(name(R.string.settings_section_app)))
        tap(button(R.string.action_undo))
        tap(button(R.string.settings_categories))
        waitFor(inTheList)
        assertThat(isThere()).isTrue()
    }

    private companion object {
        const val OWNER = "alex"
        const val TIMEOUT_MS = 60_000L
    }
}
