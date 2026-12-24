package com.youssefsolh.personalwallet.presentation.left

import android.content.ComponentName
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dataStore
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.di.DatabaseModule
import com.youssefsolh.personalwallet.di.PreferencesModule
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

/** From the question on Home to the number, to the page behind it and back, in the whole app. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h1200dp-xhdpi")
class LeftTourTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private val app: WalletApplication = ApplicationProvider.getApplicationContext()
    private val database = WalletDatabase.buildDatabase(app)
    private lateinit var activity: ActivityController<MainActivity>

    private fun openTheApp(asBefore: Boolean) {
        mockkObject(DatabaseModule, WorkManager.Companion, PreferencesModule)
        runBlocking { app.dataStore.edit { it.clear() } }
        if (asBefore) every { PreferencesModule.provideSettingsStore(any()) } returns app.dataStore
        every { DatabaseModule.provideWalletDatabase(any()) } returns database
        // On a phone it is started by a provider, and there is none in these tests
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        runBlocking {
            UserPreferences(app, app.dataStore).setAppLockEnabled(false)
            app.dataStore.edit { it[stringPreferencesKey("data_owner")] = OWNER }
            database.currencyDao().insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true).toEntity())
            database.walletDao().insertWallet(
                Wallet(id = "pocket", name = "Pocket", balance = BigDecimal("900"), openingBalance = BigDecimal("1000")).toEntity(OWNER)
            )
            database.transactionDao().insertTransaction(
                Transaction(
                    id = "shop", amount = BigDecimal("100"), type = TransactionType.EXPENSE, description = "Weekly shop",
                    categoryId = "expense_groceries", fromWalletId = "pocket", toWalletId = null
                ).toEntity(OWNER)
            )
            // It is used up, so it takes nothing from the number
            database.budgetDao().insertBudget(
                Budget(
                    id = "b", categoryId = "expense_groceries", amount = BigDecimal("100"), currency = "USD", period = BudgetPeriod.MONTH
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
    private fun button(@StringRes id: Int) = (hasText(name(id)) or hasContentDescription(name(id))) and hasClickAction()
    private fun line(text: String) = hasContentDescription(text, substring = true) and hasClickAction()
    private fun card(amount: String) = hasText(name(R.string.left_title)) and hasText(amount) and hasClickAction()
    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(matcher, TIMEOUT_MS)

    private fun tap(matcher: SemanticsMatcher) {
        waitFor(matcher)
        rule.onNode(matcher).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `as before`() = check(asBefore = true)

    @Test
    fun `corrected`() = check(asBefore = false)

    private fun check(asBefore: Boolean) {
        openTheApp(asBefore)
        // The budget and the pay day both go by the calendar month, so the day of the test makes no difference
        tap(button(R.string.left_ask_first))
        waitFor(card("$900.00"))

        tap(button(R.string.action_add))
        val amount = hasSetTextAction() and hasText(name(R.string.transaction_amount_label))
        waitFor(amount)
        rule.onNode(amount).performTextInput("40")
        tap(button(R.string.action_save))
        tap(card("$860.00"))

        // From the page to the wallet and back
        tap(line("Pocket, $860.00"))
        waitFor(line("Weekly shop"))
        tap(button(R.string.action_back))
        waitFor(line("Pocket, $860.00"))

        rule.onNode(hasScrollAction()).performScrollToNode(button(R.string.left_on_home_title))
        // The settings are busy with something else at this moment
        val busy = CompletableDeferred<Unit>()
        val began = CompletableDeferred<Unit>()
        CoroutineScope(Dispatchers.IO).launch { app.dataStore.edit { began.complete(Unit); busy.await() } }
        runBlocking { began.await() }
        tap(button(R.string.left_on_home_title))
        tap(button(R.string.action_back))
        waitFor(line("Weekly shop"))
        busy.complete(Unit)
        rule.waitUntilDoesNotExist(card("$860.00"), TIMEOUT_MS)

        tap(button(R.string.nav_settings))
        tap(button(R.string.left_title))
        waitFor(line("Pocket, $860.00"))
    }

    private companion object {
        const val OWNER = "alex"
        const val TIMEOUT_MS = 20_000L
    }
}
