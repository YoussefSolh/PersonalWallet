package com.youssefsolh.personalwallet.presentation.people

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ProviderInfo
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.FileProvider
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
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.navigation.OpenRequests
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.testutil.FixedTime
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Debts with people on their way through the whole app, on a real database that is only not encrypted.
 * The parts are tested one by one elsewhere; this is about how they fit together.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h1600dp-xhdpi")
class PeopleFlowTest {

    @get:Rule(order = 0)
    val time = FixedTime(locale = Locale.US)

    @get:Rule(order = 1)
    val rule = createEmptyComposeRule()

    private val app: WalletApplication = ApplicationProvider.getApplicationContext()
    private val database = WalletDatabase.buildDatabase(app)
    private lateinit var activity: ActivityController<MainActivity>

    @Before
    fun openTheAppWithSomeDebts() {
        mockkObject(DatabaseModule, WorkManager.Companion)
        every { DatabaseModule.provideWalletDatabase(any()) } returns database
        // On a phone these are started by the system, and there is none in these tests
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        val info = ProviderInfo().apply { authority = "${app.packageName}.fileprovider"; grantUriPermissions = true }
        Robolectric.buildContentProvider(FileProvider::class.java).create(info)
        runBlocking {
            UserPreferences(app, app.dataStore).setAppLockEnabled(false)
            app.dataStore.edit { it[stringPreferencesKey("data_owner")] = OWNER }
            database.currencyDao().insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true).toEntity())
            database.walletDao().insertWallet(
                Wallet(id = "pocket", name = "Pocket", balance = BigDecimal("100"), openingBalance = BigDecimal("100")).toEntity(OWNER)
            )
            listOf(
                debt("tickets", "60.00", "Sam", "Concert tickets", dueDate = time.at("2099-01-01")),
                debt("lunch", "20.00", "sam", "Lunch"),
                debt("taxi", "30.00", "Sam", "Taxi home", DebtDirection.BORROWED),
                debt("books", "12.00", "Sammy", "Books")
            ).forEach { database.personDebtDao().insertDebt(it.toEntity(OWNER)) }
        }
        activity = Robolectric.buildActivity(
            MainActivity::class.java, Intent.makeMainActivity(ComponentName(app, MainActivity::class.java))
        ).setup()
    }

    private fun debt(
        id: String,
        amount: String,
        person: String,
        description: String,
        direction: DebtDirection = DebtDirection.LENT,
        dueDate: Long? = null
    ) = PersonDebt(
        id = id, person = person, direction = direction, amount = BigDecimal(amount), currency = "USD", description = description,
        // Its transaction is not there: only that there was one matters
        date = time.at("2026-02-01"), dueDate = dueDate, transactionId = "gone", createdAt = 1
    )

    @After
    fun close() {
        activity.close()
        unmockkObject(DatabaseModule, WorkManager.Companion)
    }

    private fun name(@StringRes id: Int, vararg args: Any): String = app.getString(id, *args)

    /** A line of a list, by a part of what a screen reader says for it. */
    private fun line(text: String) = hasContentDescription(text, substring = true) and hasClickAction()

    private fun button(text: String) = (hasText(text) or hasContentDescription(text)) and hasClickAction()

    private fun button(@StringRes id: Int) = button(name(id))

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(matcher, TIMEOUT_MS)

    private fun tap(matcher: SemanticsMatcher) {
        waitFor(matcher)
        rule.onNode(matcher).performClick()
        rule.waitForIdle()
    }

    private fun back() {
        activity.get().onBackPressedDispatcher.onBackPressed()
        rule.waitForIdle()
    }

    private fun openDebts() {
        tap(button(R.string.planning_title))
        tap(hasContentDescription(name(R.string.cd_planning_show_all, name(R.string.debts_title))))
    }

    private fun balance(): BigDecimal =
        BigDecimal(runBlocking { database.walletDao().getWalletById("pocket", OWNER)!!.balance })

    @Test
    fun `one payment goes to several debts and through the wallet, and Undo takes all of it back`() {
        openDebts()
        // 60.00 and 20.00 less 30.00
        tap(line("Sam, Owes you, $50.00"))
        tap(button(R.string.debt_payment_add))
        val amount = hasSetTextAction() and hasText(name(R.string.transaction_amount_label))
        waitFor(amount)
        rule.onNode(amount).performTextReplacement("70")
        waitFor(hasText("$10.00 stays open"))
        rule.onAllNodes(button(R.string.debt_payment_add))[0].performClick()

        waitFor(hasText(name(R.string.debt_payment_saved)))
        // Now the user owes more: 30.00 less the 10.00 that are left of the lunch
        waitFor(hasText(name(R.string.person_difference_you_owe)))
        assertThat(balance()).isEquivalentAccordingToCompareTo(BigDecimal("170"))

        tap(button(R.string.action_undo))
        waitFor(hasText(name(R.string.person_difference_owes_you)))
        assertThat(balance()).isEquivalentAccordingToCompareTo(BigDecimal("100"))
    }

    @Test
    fun `settling up leaves nothing open, and only the difference reaches the wallet`() {
        openDebts()
        tap(line("Sam, Owes you, $50.00"))
        tap(button(R.string.settle_up))
        waitFor(hasText(name(R.string.settle_up_person_pays, "Sam", "$50.00")))
        rule.onAllNodes(button(R.string.settle_up))[0].performClick()

        waitFor(hasText(name(R.string.settle_up_done)))
        waitFor(hasText(name(R.string.person_nothing_open)))
        assertThat(balance()).isEquivalentAccordingToCompareTo(BigDecimal("150"))
        back()
        waitFor(hasText(app.resources.getQuantityString(R.plurals.people_show_settled, 1, 1)))
    }

    @Test
    fun `a reminder still opens its debt, and from there it is one tap to the person and back`() {
        waitFor(hasText(name(R.string.nav_home)) and isSelected())
        rule.runOnIdle { OpenRequests.ask(OutsideScreen.DEBT.route("tickets")!!) }
        waitFor(hasText(name(R.string.debt_payments_title)))
        waitFor(hasText("Concert tickets"))

        tap(button(name(R.string.person_all_debts, "Sam")))
        waitFor(button(R.string.settle_up))
        tap(hasText("Lunch") and hasClickAction())
        waitFor(hasText(name(R.string.debt_payments_title)))
        // Not a second page of the person on top of the first one
        tap(button(name(R.string.person_all_debts, "sam")))
        waitFor(button(R.string.settle_up))
        back()
        waitFor(hasText(name(R.string.debt_payments_title)))
        back()
        waitFor(hasText(name(R.string.nav_home)) and isSelected())
    }

    @Test
    fun `an amount that was typed is not lost without a question`() {
        openDebts()
        tap(line("Sam, Owes you, $50.00"))
        tap(button(R.string.debt_payment_add))
        val amount = hasSetTextAction() and hasText(name(R.string.transaction_amount_label))
        waitFor(amount)
        rule.onNode(amount).performTextReplacement("70")
        waitFor(hasText("$10.00 stays open"))
        back()
        waitFor(hasText(name(R.string.discard_title)))
        tap(button(R.string.discard_keep))
        waitFor(hasText("$10.00 stays open"))
        back()
        tap(button(R.string.discard_confirm))
        waitFor(hasText(name(R.string.person_difference_owes_you)))
        assertThat(balance()).isEquivalentAccordingToCompareTo(BigDecimal("100"))
    }

    @Test
    fun `another debt with the same person is one tap away`() {
        openDebts()
        tap(line("Sammy, Owes you, $12.00"))
        tap(button(R.string.debt_add))
        waitFor(hasSetTextAction() and hasText("Sammy"))
        val amount = hasSetTextAction() and hasText(name(R.string.transaction_amount_label))
        rule.onNode(amount).performTextInput("8")
        rule.onAllNodes(button(R.string.debt_submit))[0].performClick()
        waitFor(hasText("$20.00"))
        assertThat(balance()).isEquivalentAccordingToCompareTo(BigDecimal("92"))
    }

    private fun sent(): Intent {
        rule.waitForIdle()
        val chooser = shadowOf(activity.get()).nextStartedActivity
        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        @Suppress("DEPRECATION")
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!
    }

    @Test
    fun `the summary goes to the share sheet, as text and as a picture`() {
        openDebts()
        tap(line("Sam, Owes you, $50.00"))
        tap(button(R.string.statement_send))
        waitFor(hasText("Lent to Sam", substring = true))
        tap(button(R.string.statement_share))
        val text = sent()
        assertThat(text.type).isEqualTo("text/plain")
        assertThat(text.getStringExtra(Intent.EXTRA_TEXT)).contains("Still to be paid back by Sam: $50.00")
        assertThat(text.getStringExtra(Intent.EXTRA_TEXT)).doesNotContain("Pocket")

        tap(hasText(name(R.string.statement_as_picture)) and hasClickAction())
        waitFor(button(R.string.statement_share) and isEnabled())
        tap(button(R.string.statement_share))
        rule.waitUntil(TIMEOUT_MS) {
            // Lets the app go on with what has been done in the background
            rule.waitForIdle()
            shadowOf(activity.get()).peekNextStartedActivity() != null
        }
        val picture = sent()
        assertThat(picture.type).isEqualTo("image/png")
        assertThat(picture.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
        @Suppress("DEPRECATION")
        val address: Uri = picture.getParcelableExtra(Intent.EXTRA_STREAM)!!
        assertThat(address.toString()).doesNotContain("Sam")
        val read = app.contentResolver.openInputStream(address)!!.use { BitmapFactory.decodeStream(it) }
        assertThat(read.width).isEqualTo(1080)
    }

    private companion object {
        const val OWNER = "alex"
        const val TIMEOUT_MS = 60_000L
    }
}
