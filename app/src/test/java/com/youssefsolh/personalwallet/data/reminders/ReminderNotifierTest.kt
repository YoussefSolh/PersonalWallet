package com.youssefsolh.personalwallet.data.reminders

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.screenshot.SoonSamples
import io.mockk.verifyOrder
import io.mockk.verify
import io.mockk.unmockkStatic
import io.mockk.spyk
import io.mockk.mockkStatic
import io.mockk.clearMocks
import androidx.core.app.NotificationManagerCompat
import com.youssefsolh.personalwallet.data.local.Look
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.text.Spanned
import android.text.style.TtsSpan
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.CircleNews
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.model.toTransaction
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/** What notifications say, with and without app lock, and what their buttons do. */
@RunWith(RobolectricTestRunner::class)
class ReminderNotifierTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val appLock = MutableStateFlow(false)
    private val preferences: UserPreferences = mockk { every { appLockEnabled } returns appLock }
    private val areHidden = MutableStateFlow(false)
    private val lookState = MutableStateFlow<Look?>(Look())
    private val hiddenAmounts: HiddenAmountsStore = mockk { every { areHidden } returns this@ReminderNotifierTest.areHidden }
    private val look: LookSettings = mockk { every { look } returns lookState }
    private val store = InMemoryWalletStore()
    private val categories: CategoryRepository = mockk()
    private val notifier = ReminderNotifier(
        app, preferences, hiddenAmounts, look, { store.walletRepository }, { categories }, { store.currencyRepository }
    )

    @Before
    fun setup() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        store.addWallet("bank", "1000")
        store.wallets["bank"] = store.wallets.getValue("bank").copy(currencySymbol = "$")
        store.addCurrency("EUR", "1")
        store.currencies["EUR"] = store.currencies.getValue("EUR").copy(symbol = "€")
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(emptyList())
    }

    private fun bill(id: String, name: String, amount: String, daysLeft: Int = 0) = Reminder.Bill(
        rule = RecurringTransaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = name, categoryId = "food",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = DATE, nextIndex = 3,
            asksFirst = true
        ),
        index = 3,
        date = DATE,
        daysLeft = daysLeft
    )

    private fun debt(id: String, person: String, direction: DebtDirection = DebtDirection.LENT, daysLeft: Int = 0) = Reminder.Debt(
        PersonDebtWithPayments(
            PersonDebt(
                id = id, person = person, direction = direction, amount = BigDecimal("77.70"), currency = "EUR",
                date = DATE, dueDate = DATE
            ),
            listOf(DebtPayment("p", id, BigDecimal("10"), DATE))
        ),
        date = DATE,
        daysLeft = daysLeft
    )

    private fun added(name: String, amount: String): Transaction = bill("r", name, amount).rule.toTransaction(now = DATE)

    private fun shown(): List<Notification> = manager.activeNotifications.map { it.notification }

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    /** Everything another app, the lock screen or a watch could read in it. */
    private fun everythingIn(notification: Notification): String = buildString {
        fun add(value: Any?) {
            when (value) {
                null -> Unit
                is Bundle -> value.keySet().forEach { key -> append(key).append('='); @Suppress("DEPRECATION") add(value.get(key)) }
                is Array<*> -> value.forEach(::add)
                is PendingIntent -> shadowOf(value).savedIntent.let { append(it.toUri(0)).append(' ') }
                is Notification -> append(everythingIn(value))
                // Which app it is. As text it has a random number, in which any amount can turn up by chance
                is ApplicationInfo -> append(value.packageName).append(' ')
                else -> append(value).append(' ')
            }
        }
        add(notification.extras)
        add(notification.tickerText)
        add(notification.publicVersion)
        add(notification.contentIntent)
        notification.actions.orEmpty().forEach { add(it.title); add(it.actionIntent); add(it.extras) }
    }

    /** The screen that a tap opens. */
    private fun PendingIntent.opens(): String {
        assertThat(shadowOf(this).isActivityIntent).isTrue()
        assertThat(shadowOf(this).isImmutable).isTrue()
        val intent = shadowOf(this).savedIntent
        assertThat(intent.component).isEqualTo(ComponentName(app, OpenScreenActivity::class.java))
        return listOfNotNull(intent.getStringExtra("screen"), intent.getStringExtra("id")).joinToString(" ")
    }

    private fun PendingIntent.isDoneByTheApp(): Boolean {
        assertThat(shadowOf(this).isImmutable).isTrue()
        return shadowOf(this).isBroadcastIntent &&
            shadowOf(this).savedIntent.component == ComponentName(app, ReminderActionReceiver::class.java)
    }

    @Test
    fun `a bill says what is due, with buttons that do it right away`() = runBlocking<Unit> {
        notifier.show(listOf(bill("power", "Electricity", "84.2")))

        val notification = shown().single()
        assertThat(notification.title()).isEqualTo("Electricity")
        assertThat(notification.text()).isEqualTo("Due today · $84.20")
        assertThat(notification.channelId).isEqualTo("bills")
        assertThat(notification.contentIntent.opens()).isEqualTo("BILL power")

        val (add, later) = notification.actions.toList()
        assertThat(add.title.toString()).isEqualTo("Add")
        assertThat(add.actionIntent.isDoneByTheApp()).isTrue()
        // Not without unlocking the phone
        assertThat(add.isAuthenticationRequired).isTrue()
        assertThat(later.title.toString()).isEqualTo("Later")
        assertThat(later.actionIntent.isDoneByTheApp()).isTrue()
        assertThat(later.isAuthenticationRequired).isTrue()
    }

    /** Due on a Sunday. */
    private fun cardBill(id: String, name: String, kind: AlertKind = AlertKind.NORMAL, daysLeft: Int = 0) = Reminder.CardBill(
        Wallet(id = id, name = name, balance = BigDecimal("-99"), currencySymbol = "$", kind = WalletKind.CARD), BigDecimal("88.8"),
        closingDay = 20_510, date = DATE, daysLeft = daysLeft, kind = kind
    )

    private fun Notification.lines() = extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().lines()

    @Test
    fun `the bill of a card can be answered or put off, and nothing is booked by a tap`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("visa", "Visa")))
        val (paid, tomorrow) = shown().single().actions.toList()
        assertThat(paid.title.toString()).isEqualTo("Already paid")
        assertThat(paid.actionIntent.opens()).isEqualTo("PAY_CARD visa/20510")
        assertThat(PayCardRoute.fromId("visa/20510")).isEqualTo(PayCardRoute("visa", 20_510))
        assertThat(tomorrow.title.toString()).isEqualTo("Remind me tomorrow")
        assertThat(tomorrow.actionIntent.isDoneByTheApp()).isTrue()
    }

    @Test
    fun `before the day it asks whether the amount is right, and it knows the weekend`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("visa", "Visa", daysLeft = 3)))
        assertThat(shown().single().lines())
            .containsExactly("Due on Mar 15, 2026", "Does the amount match your bank?", "Banks may be closed that day.").inOrder()
        notifier.show(listOf(cardBill("visa", "Visa", daysLeft = -1)))
        assertThat(shown().single().lines()).containsExactly("Due since Mar 15, 2026")
        notifier.show(listOf(cardBill("visa", "Visa").copy(date = null, daysLeft = null)))
        assertThat(shown().single().lines()).containsExactly("The due day is not entered")
    }

    @Test
    fun `each way to tell has a group of its own, and one that is silenced is not got round`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("a", "A", AlertKind.IN_APP)))
        assertThat(shown()).isEmpty()
        for ((kind, group) in listOf(AlertKind.QUIET to "cards_quiet", AlertKind.NORMAL to "cards", AlertKind.URGENT to "cards_urgent")) {
            notifier.show(listOf(cardBill("a", "A", kind)))
            assertThat(shown().single().channelId).isEqualTo(group)
        }
        assertThat(manager.getNotificationChannel("cards_quiet").importance).isEqualTo(NotificationManager.IMPORTANCE_LOW)
        assertThat(manager.getNotificationChannel("cards_urgent").importance).isEqualTo(NotificationManager.IMPORTANCE_HIGH)

        manager.cancelAll()
        manager.createNotificationChannel(NotificationChannel("cards", "Cards", NotificationManager.IMPORTANCE_NONE))
        for (kind in AlertKind.entries) notifier.show(listOf(cardBill("a", "A", kind)))
        assertThat(shown()).isEmpty()
        assertThat(notifier.showTest(AlertKind.URGENT)).isFalse()
    }

    @Test
    fun `several cards on one day are one group with one sound, the loudest`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("a", "A"), cardBill("b", "B", AlertKind.URGENT), bill("power", "Electricity", "84.2")))
        val (summary, others) = shown().partition { it.flags and Notification.FLAG_GROUP_SUMMARY != 0 }
        assertThat(summary.single().title()).isEqualTo("2 card bills to pay")
        assertThat(summary.single().channelId).isEqualTo("cards_urgent")
        assertThat(others).hasSize(3)
        for (notification in others) assertThat(notification.groupAlertBehavior).isEqualTo(Notification.GROUP_ALERT_SUMMARY)

        // The rest of the group stays until the last one is gone, and nothing is heard of that
        notifier.removeCard("a")
        assertThat(shown().map { it.title() }).containsExactly("1 card bill to pay", "B: $88.80 to pay", "Electricity")
        val rest = shown().single { it.flags and Notification.FLAG_GROUP_SUMMARY != 0 }
        assertThat(rest.flags and Notification.FLAG_ONLY_ALERT_ONCE).isNotEqualTo(0)
        assertThat(rest.channelId).isEqualTo("cards_urgent")
        notifier.keepOnly(emptySet(), emptySet())
        assertThat(shown().map { it.title() }).containsExactly("Electricity")
    }

    @Test
    fun `a reminder that is still there from yesterday is taken away first, so that the new one is heard`() = runBlocking<Unit> {
        // Each makes its sound only once. Changing the old one would be silent
        val phone = spyk(NotificationManagerCompat.from(app))
        mockkStatic(NotificationManagerCompat::class)
        try {
            every { NotificationManagerCompat.from(any()) } returns phone
            notifier.show(listOf(cardBill("a", "A")))
            assertThat(shown().single().flags and Notification.FLAG_ONLY_ALERT_ONCE).isNotEqualTo(0)
            clearMocks(phone, answers = false)
            notifier.show(listOf(cardBill("a", "A", daysLeft = -1)))
            verifyOrder {
                phone.cancel("card:a", 1)
                phone.notify("card:a", 1, any())
            }
            clearMocks(phone, answers = false)
            // The same with a whole group, and nothing that is new is taken away again
            notifier.show(listOf(cardBill("a", "A"), cardBill("b", "B")))
            verifyOrder {
                phone.cancel("card:a", 1)
                phone.notify("card:a", 1, any())
                phone.cancel("card:b", 1)
                phone.notify("card:b", 1, any())
                phone.notify("cards_summary", 1, match { it.flags and Notification.FLAG_ONLY_ALERT_ONCE == 0 })
            }
            // Together with it Android would take away the bills
            verify(exactly = 0) { phone.cancel("cards_summary", 1) }
        } finally {
            unmockkStatic(NotificationManagerCompat::class)
        }
    }

    @Test
    fun `what is left of a bill is called that`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("visa", "Visa", daysLeft = 1).copy(isRest = true)))
        assertThat(shown().single().lines())
            .containsExactly("Due tomorrow", "You have paid a part. This is what is left.", "Banks may be closed that day.").inOrder()
    }

    private fun account(id: String, name: String) =
        Wallet(id = id, name = name, balance = BigDecimal("41.5"), currencySymbol = "$", lowBalance = BigDecimal("200"))

    @Test
    fun `a low balance is told of quietly, and leads to the account`() = runBlocking<Unit> {
        assertThat(notifier.showLowBalances(listOf(account("bank", "Bank"), account("other", "Other")))).isTrue()
        val notification = shown().single { it.title() == "Bank" }
        assertThat(notification.lines()).containsExactly("Balance: $41.50", "Less than the $200.00 you want to keep here").inOrder()
        assertThat(notification.contentIntent.opens()).isEqualTo("WALLET bank")
        assertThat(manager.getNotificationChannel(notification.channelId).importance).isEqualTo(NotificationManager.IMPORTANCE_LOW)
        for (secret in listOf("Bank", "41.5", "200")) assertThat(everythingIn(notification.publicVersion)).doesNotContain(secret)
        // One of them has enough again
        notifier.keepOnly(emptySet(), setOf("bank"))
        assertThat(shown().map { it.title() }).containsExactly("Bank")
    }

    @Test
    fun `with app lock on a low balance names nothing, and one that is silenced is not told of`() = runBlocking<Unit> {
        appLock.value = true
        notifier.showLowBalances(listOf(account("bank", "My bank"), account("other", "Other")))
        assertThat(shown().single().title()).isEqualTo("An account has a low balance")
        assertThat(shown().single().contentIntent.opens()).isEqualTo("ALERTS")
        for (secret in listOf("My bank", "Other", "41.5", "200")) assertThat(everythingIn(shown().single())).doesNotContain(secret)

        manager.cancelAll()
        manager.createNotificationChannel(NotificationChannel("low_balance", "Low", NotificationManager.IMPORTANCE_NONE))
        assertThat(notifier.showLowBalances(listOf(account("bank", "My bank")))).isFalse()
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `money that runs short is told of quietly, and stays as long as it does`() = runBlocking<Unit> {
        assertThat(notifier.showRunsShort(listOf(SoonSamples.account))).isTrue()
        val notification = shown().single()
        assertThat(notification.title()).isEqualTo("Everyday account may fall below zero")
        assertThat(notification.lines()).hasSize(3)
        assertThat(notification.lines().first()).endsWith("230.00")
        assertThat(notification.lines().last()).isEqualTo("Planned that day: Rent")
        assertThat(notification.contentIntent.opens()).isEqualTo("RUNS_SHORT")
        assertThat(manager.getNotificationChannel(notification.channelId).importance).isEqualTo(NotificationManager.IMPORTANCE_LOW)
        for (secret in listOf("Everyday", "230", "Rent")) assertThat(everythingIn(notification.publicVersion)).doesNotContain(secret)
        notifier.keepOnly(emptySet(), emptySet(), shortIds = setOf(SoonSamples.account.subject.id))
        assertThat(shown()).hasSize(1)
        notifier.keepOnly(emptySet(), emptySet())
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `with app lock on neither a shortfall nor a free trial names anything`() = runBlocking<Unit> {
        appLock.value = true
        val other = SoonSamples.account.copy(subject = Shortfall.Subject.Everyday("EUR", MoneyUnit("€"), emptyList()))
        notifier.showRunsShort(listOf(SoonSamples.account, other))
        notifier.showTrials(listOf(SoonSamples.trial.copy(id = "r1")))
        assertThat(shown().map { it.title() }).containsExactly("An account may run short of money", "A free trial ends soon")
        for (secret in listOf("Everyday", "230", "Rent", "Audiobooks", "14.95")) shown().forEach { assertThat(everythingIn(it)).doesNotContain(secret) }
        // One of the two is over
        notifier.keepOnly(emptySet(), emptySet(), shortIds = setOf(other.subject.id), trialIds = setOf("r1"))
        assertThat(shown()).hasSize(2)
        notifier.keepOnly(emptySet(), emptySet())
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `when app lock is switched on, what names a shortfall or a trial is covered`() = runBlocking<Unit> {
        notifier.showRunsShort(listOf(SoonSamples.account))
        notifier.showTrials(listOf(SoonSamples.trial))
        assertThat(shown().map { it.title() }).containsExactly("Everyday account may fall below zero", "Free trial ends: Audiobooks")
        notifier.coverNames()
        assertThat(shown().map { it.title() }).containsExactly("An account may run short of money", "A free trial ends soon")
    }

    @Test
    fun `with app lock on, the one for all cards stays until the last of them is dealt with`() = runBlocking<Unit> {
        appLock.value = true
        notifier.show(listOf(cardBill("a", "A"), cardBill("b", "B", AlertKind.URGENT)))
        // Nothing has changed, as whenever the app is opened
        notifier.keepOnly(setOf("a", "b", "other"), emptySet())
        assertThat(shown().single().contentIntent.opens()).isEqualTo("ALERTS")
        notifier.removeCard("other")
        assertThat(shown()).hasSize(1)

        notifier.removeCard("a")
        with(shown().single()) {
            assertThat(contentIntent.opens()).isEqualTo("WALLET b")
            assertThat(actions.map { it.actionIntent.opens() }).containsExactly("PAY_CARD b/20510", "CARDS_LATER").inOrder()
            assertThat(channelId).isEqualTo("cards_urgent")
            assertThat(flags and Notification.FLAG_ONLY_ALERT_ONCE).isNotEqualTo(0)
        }
        notifier.keepOnly(setOf("other"), emptySet())
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `with app lock on, what is still open from yesterday is not lost when another one comes`() = runBlocking<Unit> {
        appLock.value = true
        notifier.show(listOf(cardBill("a", "A"), bill("power", "Electricity", "84.2")))
        notifier.show(listOf(cardBill("b", "B"), bill("rent", "Rent", "1200")))
        notifier.removeCard("b")
        notifier.removeBill("rent")
        assertThat(shown().map { it.contentIntent.opens() }).containsExactly("WALLET a", "BILL power")
        notifier.removeCard("a")
        notifier.removeBill("power")
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `a card from yesterday stays when another one comes today`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("a", "A"), cardBill("b", "B")))
        notifier.show(listOf(cardBill("c", "C")))
        assertThat(shown().map { it.title() })
            .containsExactly("3 card bills to pay", "A: $88.80 to pay", "B: $88.80 to pay", "C: $88.80 to pay")
    }

    @Test
    fun `a group that is silenced takes the sound from nobody`() = runBlocking<Unit> {
        manager.createNotificationChannel(NotificationChannel("cards_urgent", "Urgent", NotificationManager.IMPORTANCE_NONE))
        manager.createNotificationChannel(NotificationChannel("bills", "Bills", NotificationManager.IMPORTANCE_NONE))
        notifier.show(listOf(cardBill("a", "A", AlertKind.URGENT), cardBill("b", "B")))
        with(shown().single()) {
            assertThat(title()).startsWith("B:")
            assertThat(channelId).isEqualTo("cards")
            assertThat(groupAlertBehavior).isNotEqualTo(Notification.GROUP_ALERT_SUMMARY)
        }
        manager.cancelAll()
        notifier.show(listOf(cardBill("a", "A", AlertKind.URGENT), bill("power", "Electricity", "84.2"), debt("d1", "Ana")))
        assertThat(shown().single { it.channelId == "debts" }.group).isNull()
    }

    @Test
    fun `when app lock is switched on, cards that are due are still told of, without their names`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("a", "My card"), cardBill("b", "Other card")))
        notifier.showLowBalances(listOf(account("bank", "My bank")))
        notifier.coverNames()
        assertThat(shown().map { it.title() }).containsExactly("A card bill is due", "An account has a low balance")
        for (secret in listOf("My card", "Other card", "My bank", "88.8", "41.5")) {
            assertThat(shown().joinToString { everythingIn(it) }).doesNotContain(secret)
        }
        notifier.removeCard("a")
        assertThat(shown().single { it.channelId == "cards" }.contentIntent.opens()).isEqualTo("WALLET b")
        notifier.keepOnly(emptySet(), emptySet())
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `a test names nothing`() {
        assertThat(notifier.showTest(AlertKind.URGENT)).isTrue()
        assertThat(shown().single().title()).isEqualTo("This is a test")
        assertThat(shown().single().channelId).isEqualTo("cards_urgent")
        assertThat(notifier.showTest(AlertKind.IN_APP)).isFalse()
    }

    @Test
    fun `the bill of a card says how much is to pay, and opens the card`() = runBlocking<Unit> {
        notifier.show(listOf(cardBill("visa", "Visa")))
        val notification = shown().single()
        assertThat(notification.title()).isEqualTo("Visa: $88.80 to pay")
        assertThat(notification.text()).isEqualTo("Due today")
        assertThat(notification.channelId).isEqualTo("cards")
        assertThat(notification.contentIntent.opens()).isEqualTo("WALLET visa")
        assertThat(notification.publicVersion.title()).isEqualTo("A card bill is due")
    }

    @Test
    fun `with app lock on the bill of a card names neither the card nor the amount`() = runBlocking<Unit> {
        appLock.value = true
        notifier.show(listOf(cardBill("visa", "Visa")))
        assertThat(shown().single().contentIntent.opens()).isEqualTo("WALLET visa")
        manager.cancelAll()
        notifier.show(listOf(cardBill("visa", "Visa"), cardBill("master", "Master")))
        val notification = shown().single()
        assertThat(notification.title()).isEqualTo("A card bill is due")
        assertThat(notification.contentIntent.opens()).isEqualTo("ALERTS")
        assertThat(notification.actions.map { it.actionIntent.opens() }).containsExactly("CARDS_LATER")
        for (secret in listOf("Visa", "Master", "88.8")) assertThat(everythingIn(notification)).doesNotContain(secret)
    }

    @Test
    fun `on a phone that hides content on its lock screen, only that something is due is shown`() = runBlocking<Unit> {
        notifier.show(listOf(bill("power", "Electricity", "84.2"), debt("d1", "Ana")))
        notifier.showAdded(listOf(added("Rent", "1200")))

        assertThat(shown()).hasSize(3)
        for (notification in shown()) {
            assertThat(notification.visibility).isEqualTo(Notification.VISIBILITY_PRIVATE)
            val public = everythingIn(notification.publicVersion)
            for (secret in listOf("Electricity", "84.2", "Ana", "67.7", "Rent", "1,200")) assertThat(public).doesNotContain(secret)
        }
        assertThat(shown().map { it.publicVersion.title() })
            .containsExactly("A bill is due", "A debt is due", "Recurring transactions were added")
    }

    @Test
    fun `with app lock on nothing in a notification names a bill, a person or an amount`() = runBlocking<Unit> {
        appLock.value = true
        notifier.show(
            listOf(bill("power", "Electricity", "84.2"), bill("rent", "Rent", "1200"), debt("d1", "Ana"), debt("d2", "Ben"))
        )
        notifier.showAdded(listOf(added("Phone", "15.5"), added("Gym", "39.9")))
        notifier.showEvening()
        // From a notification that was there before the lock was switched on
        notifier.showBillFailed(bill("power", "Electricity", "84.2").rule)

        // One for each kind, because they could not be told apart
        assertThat(shown().map { it.title() }).containsExactly(
            "A bill is due", "A debt is due", "Recurring transactions were added", "Anything to write down for today?"
        )
        val everything = shown().joinToString { everythingIn(it) }
        val secrets = listOf("Electricity", "84.2", "Rent", "1,200", "1200", "Ana", "Ben", "67.7", "Phone", "15.5", "Gym", "39.9")
        for (secret in secrets) assertThat(everything).doesNotContain(secret)
    }

    @Test
    fun `a bill that could not be added says what to do, and that the phone was locked if it was`() = runBlocking<Unit> {
        val rule = bill("power", "Electricity", "84.2").rule
        notifier.showBillFailed(rule)
        assertThat(everythingIn(shown().single())).contains("Open the app to see why.")

        notifier.showBillFailed(rule, wasLocked = true)
        assertThat(everythingIn(shown().single())).contains("Unlock the phone, then add it in the app.")
    }

    @Test
    fun `with app lock on every button opens the app instead of doing something`() = runBlocking<Unit> {
        appLock.value = true
        notifier.show(listOf(bill("power", "Electricity", "84.2"), debt("d1", "Ana")))

        val (bills, debts) = listOf("bills", "debts").map { kind -> shown().single { it.channelId == kind } }
        assertThat(bills.contentIntent.opens()).isEqualTo("BILL power")
        assertThat(bills.actions.map { it.title.toString() to it.actionIntent.opens() })
            .containsExactly("Add" to "BILL power", "Later" to "BILLS_LATER").inOrder()
        assertThat(debts.contentIntent.opens()).isEqualTo("DEBTS")
        assertThat(debts.actions.orEmpty()).isEmpty()

        // With several there is no telling which one, so the list opens
        manager.cancelAll()
        notifier.show(listOf(bill("power", "Electricity", "84.2"), bill("rent", "Rent", "1200")))
        assertThat(shown().single().contentIntent.opens()).isEqualTo("RECURRING")
    }

    @Test
    fun `amounts that are hidden in the app are hidden in notifications too`() = runBlocking<Unit> {
        // Nobody has opened the app since the phone was started, so only the settings know
        areHidden.value = true
        notifier.show(listOf(bill("power", "Electricity", "84.2"), debt("d1", "Ana")))
        notifier.showAdded(listOf(added("Phone", "15.5"), added("Gym", "39.9")))

        assertThat(shown().map { it.title() })
            .containsExactly("Electricity", "Ana owes you •••", "2 recurring transactions added")
        assertThat(shown().map { it.text() }).containsAtLeast("Due today · •••", "Phone · •••")
        val everything = shown().joinToString { everythingIn(it) }
        for (secret in listOf("84.2", "67.7", "15.5", "39.9")) assertThat(everything).doesNotContain(secret)

        // Somebody who listens hears a word instead of dots
        val text = shown().first { it.title() == "Electricity" }.extras.getCharSequence(Notification.EXTRA_TEXT) as Spanned
        val span = text.getSpans(0, text.length, TtsSpan::class.java).single()
        assertThat(text.substring(text.getSpanStart(span), text.getSpanEnd(span))).isEqualTo("•••")
        assertThat(span.args.getString(TtsSpan.ARG_TEXT)).isEqualTo("hidden")
    }

    @Test
    fun `when the amounts are hidden, what shows one gives way to one that names nothing`() = runBlocking<Unit> {
        notifier.show(listOf(bill("power", "Electricity", "84.2"), debt("d1", "Ana")))
        notifier.showAdded(listOf(added("Phone", "15.5")))
        notifier.showEvening()

        notifier.coverNames()

        assertThat(shown().map { it.title() }).containsExactly(
            "A bill is due", "A debt is due", "Recurring transactions were added", "Anything to write down for today?"
        )
        val everything = shown().joinToString { everythingIn(it) }
        for (secret in listOf("Electricity", "84.2", "Ana", "67.7", "Phone", "15.5")) assertThat(everything).doesNotContain(secret)
        // Still about the same bill, and without a sound
        assertThat(shown().single { it.channelId == "bills" }.contentIntent.opens()).isEqualTo("BILL power")
        assertThat(shown().filter { it.channelId != "evening" }.all { it.group != null }).isTrue()
    }

    @Test
    fun `a debt says who owes what is still open`() = runBlocking<Unit> {
        notifier.show(listOf(debt("d1", "Ana", daysLeft = -1), debt("d2", "Ben", DebtDirection.BORROWED, daysLeft = 1)))
        assertThat(shown().map { it.title() to it.text() }).containsExactly(
            "Ana owes you €67.70" to "Due since Mar 15, 2026",
            "You owe Ben €67.70" to "Due tomorrow"
        )
        assertThat(shown().map { it.contentIntent.opens() }).containsExactly("DEBT d1", "DEBT d2")
    }

    private fun circle(kind: CircleNews.Kind, amount: String, round: Int = 1, id: String = "c1") = Reminder.Circle(
        CircleBook(SavingsCircle(id, "Family", "EUR", BigDecimal("100"), RecurrenceFrequency.MONTHLY, startDay = 20_527, rounds = 10)),
        CircleNews(kind, round, day = 20_527, amount = BigDecimal(amount)),
        daysLeft = 0
    )

    @Test
    fun `a savings circle says what to do, and names nothing while app lock is on`() = runBlocking<Unit> {
        val both = listOf(circle(CircleNews.Kind.PAY_IN, "100"), circle(CircleNews.Kind.GET_POT, "1000"))
        notifier.show(both)
        assertThat(shown().map { it.title() })
            .containsExactly("Family: pay in €100.00", "Family: it is your turn to get €1,000.00")
        assertThat(shown().map { it.contentIntent.opens() }.distinct()).containsExactly("CIRCLE c1")
        assertThat(shown().all { it.actions.isNullOrEmpty() }).isTrue()

        notifier.coverNames()
        val covered = shown().single()
        assertThat(covered.title()).isEqualTo("Something is due in a savings group")
        assertThat(covered.contentIntent.opens()).isEqualTo("CIRCLE c1")
        assertThat(everythingIn(covered)).doesNotContain("Family")
    }

    @Test
    fun `a round that was dealt with takes away its own notification, and the next one takes its place`() = runBlocking<Unit> {
        val pot = circle(CircleNews.Kind.GET_POT, "1000")
        notifier.show(listOf(circle(CircleNews.Kind.PAY_IN, "100"), pot, circle(CircleNews.Kind.PAY_IN, "300", id = "c2")))
        notifier.keepOfCircle("c1", setOf("c1/GET_POT/1", "c1/PAY_IN/2"))
        assertThat(shown().map { it.title() })
            .containsExactly("Family: it is your turn to get €1,000.00", "Family: pay in €300.00")

        notifier.show(listOf(circle(CircleNews.Kind.PAY_IN, "100", round = 2)))
        notifier.show(listOf(circle(CircleNews.Kind.PAY_IN, "200", round = 3)))
        assertThat(shown().map { it.title() })
            .containsExactly("Family: it is your turn to get €1,000.00", "Family: pay in €300.00", "Family: pay in €200.00")

        // As the list behind the bell has it
        notifier.keepOnly(emptySet(), emptySet(), circleNewsIds = setOf("c1/PAY_IN/3"))
        assertThat(shown().single().title()).isEqualTo("Family: pay in €200.00")
    }

    @Test
    fun `without names a notification stays until the last round it is about was dealt with`() = runBlocking<Unit> {
        notifier.show(listOf(circle(CircleNews.Kind.PAY_IN, "100"), circle(CircleNews.Kind.PAY_IN, "300", id = "c2")))
        notifier.coverNames()
        assertThat(shown().single().contentIntent.opens()).isEqualTo("CIRCLES")
        notifier.keepOfCircle("c1", emptySet())
        assertThat(shown().single().contentIntent.opens()).isEqualTo("CIRCLE c2")
        notifier.keepOfCircle("c2", emptySet())
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `what the app added is told quietly, in one notification`() = runBlocking<Unit> {
        notifier.showAdded(listOf(added("Rent", "1200")))
        assertThat(shown().single().title()).isEqualTo("Added: Rent")
        assertThat(shown().single().text()).isEqualTo("$1,200.00")
        assertThat(manager.getNotificationChannel("added").importance).isEqualTo(NotificationManager.IMPORTANCE_LOW)

        notifier.showAdded(listOf(added("Rent", "1200"), added("Phone", "15.5")))
        with(shown().single()) {
            assertThat(title()).isEqualTo("2 recurring transactions added")
            assertThat(extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)!!.map { it.toString() })
                .containsExactly("Rent · $1,200.00", "Phone · $15.50").inOrder()
            assertThat(contentIntent.opens()).isEqualTo("TRANSACTIONS")
        }
    }

    @Test
    fun `the question in the evening names nothing and opens the form`() {
        notifier.showEvening()
        with(shown().single()) {
            assertThat(title()).isEqualTo("Anything to write down for today?")
            assertThat(contentIntent.opens()).isEqualTo("ADD_EXPENSE")
            assertThat(channelId).isEqualTo("evening")
        }
    }

    @Test
    fun `several at once make one sound`() = runBlocking<Unit> {
        notifier.show(listOf(bill("power", "Electricity", "84.2"), bill("rent", "Rent", "1200"), debt("d1", "Ana")))
        assertThat(shown()).hasSize(3)
        assertThat(shown().count { it.group == null }).isEqualTo(1)
    }

    @Test
    fun `an answered bill disappears, the others stay`() = runBlocking<Unit> {
        notifier.show(listOf(bill("power", "Electricity", "84.2"), bill("rent", "Rent", "1200")))
        notifier.removeBill("power")
        assertThat(shown().single().title()).isEqualTo("Rent")

        // What was shown while app lock was on can not say any more whether it is still true
        appLock.value = true
        notifier.show(listOf(bill("rent", "Rent", "1200")))
        notifier.removeBill("rent")
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `when a bill could not be added, its notification says so and leads to it`() = runBlocking<Unit> {
        val bill = bill("power", "Electricity", "84.2")
        notifier.show(listOf(bill))
        notifier.showBillFailed(bill.rule)
        with(shown().single()) {
            assertThat(title()).isEqualTo("Couldn't add: Electricity")
            assertThat(contentIntent.opens()).isEqualTo("BILL power")
        }
    }

    @Test
    fun `without the permission nothing is shown`() = runBlocking<Unit> {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertThat(notifier.isAllowed()).isFalse()
        notifier.show(listOf(bill("power", "Electricity", "84.2")))
        notifier.showAdded(listOf(added("Rent", "1200")))
        notifier.showEvening()
        assertThat(shown()).isEmpty()

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertThat(notifier.isAllowed()).isTrue()
        shadowOf(manager).setNotificationsEnabled(false)
        assertThat(notifier.isAllowed()).isFalse()
    }

    @Test
    fun `it knows which kinds the user has silenced in the phone's settings`() {
        assertThat(notifier.blockedKinds()).isEmpty()
        // What the phone's settings do when a kind is switched off there
        manager.createNotificationChannel(NotificationChannel("debts", "Debts", NotificationManager.IMPORTANCE_NONE))
        assertThat(notifier.blockedKinds()).containsExactly(ReminderKind.DEBTS)
        assertThat(manager.notificationChannels.map { it.id }).containsExactly("bills", "debts", "cards", "cards_quiet", "cards_urgent", "low_balance", "runs_short", "added", "evening")
    }

    @Test
    fun `texts and the names of the groups follow the language`() = runBlocking<Unit> {
        notifier.show(listOf(bill("power", "Electricity", "84.2")))
        assertThat(manager.getNotificationChannel("bills").name.toString()).isEqualTo("Bills that are due")

        RuntimeEnvironment.setQualifiers("fr")
        notifier.show(listOf(bill("power", "Electricity", "84.2")))
        assertThat(shown().single().text()).startsWith("Échéance")
        assertThat(manager.getNotificationChannel("bills").name.toString()).isEqualTo("Factures à échéance")
    }

    private companion object {
        /** Mar 15, 2026 at noon in UTC. */
        const val DATE = 1_773_576_000_000L
    }

    @Test
    fun `the emoji of a savings goal is in a notification only when somebody has chosen emoji`() = runBlocking<Unit> {
        store.wallets["trip"] = store.wallets.getValue("bank").copy(id = "trip", name = "🏖️ Holiday", kind = WalletKind.SAVINGS)
        val saved = added("", "50").copy(type = TransactionType.TRANSFER, categoryId = SystemCategories.TRANSFER, toWalletId = "trip")
        for ((drawn, name) in listOf(true to "Holiday", false to "🏖️ Holiday")) {
            lookState.value = Look(drawnIcons = drawn)
            notifier.showAdded(listOf(saved))
            assertThat(everythingIn(shown().single())).contains("Transfer to $name")
        }
    }

    /** A notification in a group that leaves the sound to a summary which is not there. */
    private val Notification.isSilent get() = group == "silent" && groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY

    @Test
    fun `what has made its sound is shown again without one, and takes it from nothing new`() = runBlocking<Unit> {
        val (old, new) = bill("power", "Electricity", "84.2") to bill("water", "Water", "20")
        notifier.show(listOf(old, new), silent = setOf(old))
        assertThat(shown().filterNot { it.isSilent }.map { it.title() }).containsExactly("Water")
        manager.cancelAll()
        notifier.show(listOf(old, new), silent = setOf(old, new))
        assertThat(shown().filterNot { it.isSilent }).isEmpty()
        manager.cancelAll()
        notifier.show(listOf(old, new))
        assertThat(shown().filterNot { it.isSilent }.map { it.title() }).containsExactly("Electricity")

        manager.cancelAll()
        appLock.value = true
        notifier.show(listOf(old), silent = setOf(old))
        assertThat(shown().single().isSilent).isTrue()
    }

    @Test
    fun `where a button can't ask for the phone to be unlocked, the bill opens in the app`() = runBlocking<Unit> {
        val version = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.R)
        try {
            notifier.show(listOf(bill("power", "Electricity", "84.2")))
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", version)
        }
        val (add, later) = shown().single().actions.toList()
        assertThat(add.title.toString()).isEqualTo("Add")
        assertThat(add.actionIntent.opens()).isEqualTo("BILL power")
        assertThat(later.actionIntent.isDoneByTheApp()).isTrue()
    }

    @Test
    fun `what app lock would not let through is replaced, and nothing else`() = runBlocking<Unit> {
        notifier.show(listOf(bill("power", "Electricity", "84.2")))
        notifier.coverLeftovers()
        assertThat(shown().single().title()).isEqualTo("Electricity")

        appLock.value = true
        notifier.coverLeftovers()
        val covered = manager.activeNotifications.single()
        assertThat(everythingIn(covered.notification)).doesNotContain("Electricity")
        // From then on there is nothing to replace
        manager.cancelAll()
        notifier.showEvening()
        notifier.coverLeftovers()
        assertThat(shown()).hasSize(1)
    }

    @Test
    fun `while amounts are hidden only a notification with an amount is replaced`() = runBlocking<Unit> {
        areHidden.value = true
        notifier.show(listOf(bill("power", "Electricity", "84.2")))
        notifier.coverLeftovers()
        assertThat(shown().single().title()).isEqualTo("Electricity")
        manager.cancelAll()

        areHidden.value = false
        notifier.show(listOf(bill("power", "Electricity", "84.2")))
        areHidden.value = true
        notifier.coverLeftovers()
        assertThat(everythingIn(shown().single())).doesNotContain("84.2")
    }
}
