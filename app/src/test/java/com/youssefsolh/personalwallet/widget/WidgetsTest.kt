package com.youssefsolh.personalwallet.widget

import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.left.LeftRoute
import com.youssefsolh.personalwallet.presentation.navigation.BudgetsRoute
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.screenshot.LeftSamples
import com.youssefsolh.personalwallet.screenshot.PlanningSampleData
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.eventually
import dagger.hilt.internal.GeneratedComponent
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/** Gives the receivers what Hilt gives them in the app. */
class WidgetTestApp : Application(), GeneratedComponent, WidgetProvider.Dependencies {
    val updater: BalanceWidgetUpdater = mockk(relaxed = true)
    override fun updater() = updater
}

/** The widgets with what is left until pay day and with the budgets: what they show, where they lead, and when they change. */
@RunWith(RobolectricTestRunner::class)
@Config(application = WidgetTestApp::class)
class WidgetsTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val app = ApplicationProvider.getApplicationContext<WidgetTestApp>()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val overview = PlanningSampleData.budgets.overview!!
    private val someBudgets = WidgetState.Ready(BudgetsOnWidget(overview.unit, overview.budgets.take(3)))
    private val large = BudgetsWidgetViews.Size(328, 200)

    @After
    fun tearDown() = unmockkStatic(AppWidgetManager::class)

    private fun View.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun left(state: WidgetState<LeftOnWidget>): View = LeftWidgetViews.build(app, state).apply(app, FrameLayout(app))

    private fun budgets(state: WidgetState<BudgetsOnWidget>, size: BudgetsWidgetViews.Size = large): View =
        BudgetsWidgetViews.build(app, state, size).apply(app, FrameLayout(app))

    private fun View.rows(): List<View> = findViewById<ViewGroup>(R.id.widget_rows).run { (0 until childCount).map(::getChildAt) }

    private fun openedBy(view: View): Intent {
        while (shadowOf(app).nextStartedActivity != null) Unit
        view.performClick()
        return shadowOf(app).nextStartedActivity
    }

    @Test
    fun `money that is missing is said by the title and not by a minus`() {
        val shown = left(WidgetState.Ready(LeftOnWidget(LeftSamples.left.left)))
        assertThat(shown.text(R.id.widget_title)).isEqualTo("Left until pay day")
        assertThat(shown.text(R.id.widget_text)).startsWith("$")

        val missing = left(WidgetState.Ready(LeftOnWidget(LeftSamples.missing.left)))
        assertThat(missing.text(R.id.widget_title)).isEqualTo("Missing without LBP")
        assertThat(missing.text(R.id.widget_text)).startsWith("$")
    }

    @Test
    fun `before pay day is set the widget says so and leads there`() {
        val asking = left(WidgetState.Ready(LeftOnWidget(null)))
        assertThat(asking.text(R.id.widget_text)).isEqualTo("Tap to choose your pay day")
        assertThat(openedBy(asking).getStringExtra("screen")).isEqualTo(OutsideScreen.LEFT.name)
        assertThat(OutsideScreen.LEFT.route(null)).isEqualTo(LeftRoute)
        assertThat(OutsideScreen.BUDGETS.route(null)).isEqualTo(BudgetsRoute)
    }

    @Test
    fun `a tap leads to the page of the widget, and to the app itself where there is nothing to see`() {
        assertThat(openedBy(budgets(WidgetState.Locked)).component).isEqualTo(ComponentName(app, OpenScreenActivity::class.java))
        assertThat(openedBy(budgets(WidgetState.OpenApp)).component).isEqualTo(ComponentName(app, MainActivity::class.java))
        assertThat(openedBy(left(WidgetState.OpenApp)).component).isEqualTo(ComponentName(app, MainActivity::class.java))
    }

    @Test
    fun `no amount and no name is left when they are to be hidden`() {
        // The home screen changes the widget it has where the layout is the same, and takes a new one where it is not
        for (state in listOf(WidgetState.Hidden, WidgetState.Locked, WidgetState.OpenApp)) {
            for (view in listOf(left(state), budgets(state))) {
                assertThat(view.findViewById<View>(R.id.widget_rows)).isNull()
                assertThat(view.text(R.id.widget_text)).doesNotContain("$")
            }
        }
        val hidden = left(WidgetState.Hidden)
        assertThat(hidden.text(R.id.widget_text)).isEqualTo("•••")
        assertThat(hidden.findViewById<View>(R.id.widget_text).contentDescription).isEqualTo("hidden")
        LeftWidgetViews.build(app, WidgetState.Ready(LeftOnWidget(LeftSamples.left.left))).reapply(app, hidden)
        assertThat(hidden.findViewById<View>(R.id.widget_text).contentDescription).isNull()
        assertThat(budgets(WidgetState.Hidden).text(R.id.widget_text)).isEqualTo("•••")
    }

    @Test
    fun `each budget says in words what its bar shows`() {
        val rows = budgets(someBudgets).rows()
        assertThat(rows.map { it.text(R.id.widget_budget_rest) })
            .containsExactly("$32.40 over the limit", "$8.80 left", "$122.75 left").inOrder()
        assertThat(rows.map { it.findViewById<ProgressBar>(R.id.widget_budget_bar).progress }.first()).isEqualTo(1000)
    }

    @Test
    fun `there are as many budgets as fit, and the rows of the last update are gone`() {
        val view = budgets(someBudgets)
        assertThat(view.rows()).hasSize(3)
        BudgetsWidgetViews.build(app, someBudgets, large).reapply(app, view)
        assertThat(view.rows()).hasSize(3)

        assertThat(budgets(someBudgets, BudgetsWidgetViews.USUAL_SIZE).rows()).hasSize(1)
        val lowest = budgets(someBudgets, BudgetsWidgetViews.Size(110, 48))
        assertThat(lowest.rows()).hasSize(1)
        assertThat(lowest.findViewById<View>(R.id.widget_title).visibility).isEqualTo(View.GONE)
    }

    @Test
    fun `without a budget the widget says so`() {
        val none = budgets(WidgetState.Ready(BudgetsOnWidget(MoneyUnit("$"), emptyList())))
        assertThat(none.text(R.id.widget_text)).isEqualTo("No budgets yet")
        // There is one, but nobody knows what it is worth
        val unknown = budgets(WidgetState.Ready(BudgetsOnWidget(MoneyUnit("$"), emptyList(), withoutRate = listOf("LBP"))))
        assertThat(unknown.text(R.id.widget_title)).isEqualTo("Budgets without LBP")
        assertThat(unknown.text(R.id.widget_text)).isEqualTo("Tap to open the app")
    }

    // --- When they change

    private val manager: AppWidgetManager = mockk {
        every { getAppWidgetIds(any()) } returns intArrayOf()
        every { getAppWidgetOptions(any()) } returns Bundle()
        every { updateAppWidget(any<Int>(), any()) } just Runs
    }
    private val balanceLoader: BalanceWidgetLoader = mockk { coEvery { load() } returns BalanceWidgetState.Locked }
    private val leftLoader: LeftWidgetLoader = mockk { coEvery { load() } returns WidgetState.Locked }
    private val budgetsLoader: BudgetsWidgetLoader = mockk { coEvery { load(any()) } returns someBudgets }
    private val look: LookSettings = mockk { every { wallpaperColors } returns MutableStateFlow(true) }

    private fun place(provider: Class<out WidgetProvider>, vararg ids: Int) =
        every { manager.getAppWidgetIds(ComponentName(app, provider)) } returns ids

    private fun update() {
        mockkStatic(AppWidgetManager::class)
        every { AppWidgetManager.getInstance(any()) } returns manager
        runBlocking { BalanceWidgetUpdater(app, balanceLoader, leftLoader, budgetsLoader, look, WidgetDays(app)).update() }
    }

    @Test
    fun `nothing is read for a widget that is not there`() {
        update()
        place(LeftWidgetProvider::class.java, 7, 8)
        update()
        verify(exactly = 1) { manager.updateAppWidget(7, any()) }
        verify(exactly = 1) { manager.updateAppWidget(8, any()) }
        coVerify(exactly = 1) { leftLoader.load() }
        coVerify(exactly = 0) { balanceLoader.load() }
        coVerify(exactly = 0) { budgetsLoader.load(any()) }
    }

    @Test
    fun `the next midnight is waited for as long as there is a widget that changes with the day`() {
        place(BalanceWidgetProvider::class.java, 1)
        update()
        assertThat(alarms.scheduledAlarms).isEmpty()

        place(BudgetsWidgetProvider::class.java, 2)
        update()
        update()
        assertThat(alarms.scheduledAlarms).hasSize(1)

        place(BudgetsWidgetProvider::class.java)
        update()
        assertThat(alarms.scheduledAlarms).isEmpty()
    }

    @Test
    fun `midnight is the one of the clock on the wall, also when the clocks change`() {
        time.moveTo("Europe/Berlin")
        WidgetDays(app).planNext(now = time.at("2026-03-28T15:00"))
        assertThat(alarms.scheduledAlarms.single().triggerAtMs).isEqualTo(time.at("2026-03-29T00:00"))
        WidgetDays(app).planNext(now = time.at("2026-03-29T00:00"))
        assertThat(alarms.scheduledAlarms.single().triggerAtMs).isEqualTo(time.at("2026-03-30T00:00"))
    }

    @Test
    fun `a new day, another clock, a restart and an update of the app all lead to new numbers`() {
        val system = listOf(
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED
        )
        system.forEach { action ->
            val receivers = app.packageManager.queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0)
            assertThat(receivers.map { it.activityInfo.name }).contains(WidgetDayReceiver::class.java.name)
        }
        WidgetDays(app).planNext()
        alarms.scheduledAlarms.single().operation!!.send()
        shadowOf(Looper.getMainLooper()).idle()
        eventually { verify(exactly = 1) { app.updater.updateInBackground(any()) } }
    }
}
