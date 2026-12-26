package com.youssefsolh.personalwallet.data.reminders

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.eventually
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import com.youssefsolh.personalwallet.widget.WidgetProvider
import dagger.hilt.internal.GeneratedComponent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Gives the receivers and the worker what Hilt gives them in the app. */
class ReminderTestApp : Application(), GeneratedComponent, ReminderReceiverDependencies, ReminderWorker.Dependencies,
    WidgetProvider.Dependencies {
    val planner: ReminderPlanner = mockk(relaxed = true)
    val answers: ReminderAnswers = mockk(relaxed = true)
    val runs: ReminderRuns = mockk(relaxed = true)
    override fun reminderPlanner() = planner
    override fun reminderAnswers() = answers
    override fun reminderRuns() = runs

    // The widgets hear of the same occasions
    override fun updater(): BalanceWidgetUpdater = mockk(relaxed = true)
}

/** Where the system gets hold of the app: broadcasts and the worker. */
@RunWith(RobolectricTestRunner::class)
@Config(application = ReminderTestApp::class)
class ReminderReceiversTest {

    private val app = ApplicationProvider.getApplicationContext<ReminderTestApp>()

    @Test
    fun `a new time, a new time zone, a restart and an update all lead to a new plan`() {
        val occasions = listOf(
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED
        )
        occasions.forEachIndexed { index, action ->
            // The app has to be registered for it while it is not running
            val receivers = app.packageManager.queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0)
            assertThat(receivers.map { it.activityInfo.name }).contains(ClockChangeReceiver::class.java.name)

            app.sendBroadcast(Intent(action))
            shadowOf(Looper.getMainLooper()).idle()
            eventually { coVerify(exactly = index + 1) { app.planner.plan(any(), any()) } }
        }
    }

    @Test
    fun `other broadcasts are ignored`() {
        ClockChangeReceiver().onReceive(app, Intent("something.else"))
        ReminderActionReceiver().onReceive(app, Intent("something.else"))
        ReminderActionReceiver().onReceive(app, Intent(ReminderAction.ADD.name))
        coVerify(exactly = 0) { app.planner.plan(any(), any()) }
        coVerify(exactly = 0) { app.answers.answer(any(), any(), any(), any()) }
    }

    @Test
    fun `each button of each bill sends its own answer`() {
        fun tap(action: ReminderAction, ruleId: String, index: Int) = ReminderActionReceiver.pendingIntent(app, action, ruleId, index)
        val taps = listOf(
            tap(ReminderAction.ADD, "power", 3), tap(ReminderAction.LATER, "power", 3),
            tap(ReminderAction.ADD, "rent", 3), tap(ReminderAction.ADD, "rent", 4)
        )
        assertThat(taps.toSet()).hasSize(4)
        taps.forEach { it.send() }
        shadowOf(Looper.getMainLooper()).idle()
        eventually { coVerify(exactly = 1) { app.answers.answer(ReminderAction.ADD, "power", 3, any()) } }
        eventually { coVerify(exactly = 1) { app.answers.answer(ReminderAction.LATER, "power", 3, any()) } }
        eventually { coVerify(exactly = 1) { app.answers.answer(ReminderAction.ADD, "rent", 3, any()) } }
        eventually { coVerify(exactly = 1) { app.answers.answer(ReminderAction.ADD, "rent", 4, any()) } }
    }

    private fun worker(run: String, attempt: Int = 0, ruleId: String? = null, index: Int = -1): ReminderWorker {
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns ReminderWorker.input(run, ruleId, index)
            every { runAttemptCount } returns attempt
        }
        return ReminderWorker(app as Context, parameters)
    }

    @Test
    fun `each run does its part and asks for the next one`() = runBlocking<Unit> {
        assertThat(worker(ReminderWorker.DAILY).doWork()).isEqualTo(ListenableWorker.Result.success())
        coVerify(exactly = 1) { app.runs.daily(any()) }
        worker(ReminderWorker.EVENING).doWork()
        coVerify(exactly = 1) { app.runs.evening(any()) }
        worker(ReminderWorker.LATER, ruleId = "power", index = 3).doWork()
        coVerify(exactly = 1) { app.runs.later("power", 3, any()) }
        coVerify(exactly = 3) { app.planner.plan(any(), any()) }
    }

    @Test
    fun `a run that is over is not planned for the same day again, also when it has failed`() = runBlocking<Unit> {
        coEvery { app.runs.daily(any()) } throws IllegalStateException("busy")
        worker(ReminderWorker.DAILY, attempt = 3).doWork()
        coVerify(exactly = 1) { app.planner.plan(any(), ReminderWorker.DAILY) }
        worker(ReminderWorker.EVENING).doWork()
        coVerify(exactly = 1) { app.planner.plan(any(), ReminderWorker.EVENING) }
    }

    @Test
    fun `a run that fails is tried again a few times, and then waits for the next day`() = runBlocking<Unit> {
        coEvery { app.runs.daily(any()) } throws IllegalStateException("busy")
        assertThat(worker(ReminderWorker.DAILY).doWork()).isEqualTo(ListenableWorker.Result.retry())
        assertThat(worker(ReminderWorker.DAILY, attempt = 2).doWork()).isEqualTo(ListenableWorker.Result.retry())
        coVerify(exactly = 0) { app.planner.plan(any(), any()) }

        assertThat(worker(ReminderWorker.DAILY, attempt = 3).doWork()).isEqualTo(ListenableWorker.Result.success())
        coVerify(exactly = 1) { app.planner.plan(any(), any()) }
    }

    private val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))

    private fun tap(action: ReminderAction) {
        ReminderActionReceiver.pendingIntent(app, action, "power", 0).send()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `on a phone that stays locked nothing is booked, and a notification that leads to the bill says so`() {
        keyguard.setIsDeviceLocked(true)
        ReminderAction.entries.forEach(::tap)
        eventually { coVerify(exactly = 1) { app.answers.answer(ReminderAction.LATER, "power", 0, any()) } }
        eventually(timeoutMillis = 10_000) { coVerify(exactly = 1) { app.answers.addInTheApp("power", 0) } }
        coVerify(exactly = 0) { app.answers.answer(ReminderAction.ADD, any(), any(), any()) }

        keyguard.setIsDeviceLocked(false)
        tap(ReminderAction.ADD)
        eventually { coVerify(exactly = 1) { app.answers.answer(ReminderAction.ADD, "power", 0, any()) } }
        coVerify(exactly = 1) { app.answers.addInTheApp(any(), any()) }
    }

    @Test
    fun `a tap that comes just before the phone counts as unlocked books the bill, and two taps book it once`() {
        val store = InMemoryWalletStore().apply {
            addCurrency("USD", "1", isDefault = true)
            addWallet("bank", "1000")
            recurring["power"] = RecurringTransaction(
                id = "power", amount = BigDecimal("84.20"), type = TransactionType.EXPENSE, description = "Electricity",
                categoryId = "home", fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY,
                startDate = System.currentTimeMillis(), asksFirst = true
            )
        }
        val bill = AnswerBillUseCase(
            store.recurringRepository,
            store.walletRepository,
            AddTransactionUseCase(
                store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards
            ),
            store.runner
        )
        // The database, too, does one after the other
        val oneByOne = Mutex()
        val outcomes = CopyOnWriteArrayList<Boolean>()
        coEvery { app.answers.answer(ReminderAction.ADD, any(), any(), any()) } coAnswers {
            oneByOne.withLock { outcomes += bill.add(secondArg(), thirdArg(), System.currentTimeMillis()).getOrThrow() }
        }

        keyguard.setIsDeviceLocked(true)
        repeat(2) { tap(ReminderAction.ADD) }
        Thread.sleep(300)
        assertThat(outcomes).isEmpty()

        keyguard.setIsDeviceLocked(false)
        eventually { assertThat(outcomes).containsExactly(true, false) }
        assertThat(store.transactions).hasSize(1)
        coVerify(exactly = 0) { app.answers.addInTheApp(any(), any()) }
    }
}
