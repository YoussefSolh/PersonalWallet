package com.youssefsolh.personalwallet.presentation.entry

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.view.View
import android.widget.FrameLayout
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.DashboardRoute
import com.youssefsolh.personalwallet.presentation.navigation.OpenRequests
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.math.BigDecimal

/** The ways into the form from outside the app: the shortcuts on its icon and the button on the widget. */
@RunWith(RobolectricTestRunner::class)
class AppShortcutsTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val expense = AddTransactionRoute()
    private val income = AddTransactionRoute(type = TransactionType.INCOME.name)

    @After
    fun forgetRequests() {
        OpenRequests.take()
    }

    private fun published(): List<ShortcutInfo> {
        AppShortcuts.publish(context)
        return context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.sortedBy { it.id }
    }

    @Test
    fun `each shortcut asks for an empty form of its type`() {
        val shortcuts = published()
        assertThat(shortcuts.map { it.id }).containsExactly("add_expense", "add_income").inOrder()
        assertThat(shortcuts.map { it.shortLabel }).containsExactly("Add expense", "Add income").inOrder()

        for ((shortcut, route) in shortcuts.zip(listOf(expense, income))) {
            val intent = shortcut.intent!!
            assertThat(intent.component).isEqualTo(ComponentName(context, OpenScreenActivity::class.java))
            Robolectric.buildActivity(OpenScreenActivity::class.java, intent).create()
            assertThat(OpenRequests.take()).isEqualTo(route)
        }
    }

    @Test
    fun `their names follow the language`() {
        published()
        RuntimeEnvironment.setQualifiers("+es")
        assertThat(published().map { it.shortLabel }).containsExactly("Agregar gasto", "Agregar ingreso").inOrder()
    }

    private fun widget(state: BalanceWidgetState, hasRoom: Boolean = true): View =
        BalanceWidgetViews.build(context, state, hasRoom).apply(context, FrameLayout(context)).findViewById(R.id.widget_add)

    @Test
    fun `the button on the widget is there also while app lock hides the amount`() {
        val balance = BalanceWidgetState.Balance(BigDecimal.TEN, MoneyUnit("$"))
        assertThat(widget(balance).visibility).isEqualTo(View.VISIBLE)
        assertThat(widget(balance).contentDescription).isEqualTo("Add expense")
        assertThat(widget(BalanceWidgetState.Locked).visibility).isEqualTo(View.VISIBLE)
        // Not without data to add to, and not where it would push the amount away
        assertThat(widget(BalanceWidgetState.OpenApp).visibility).isEqualTo(View.GONE)
        assertThat(widget(balance, hasRoom = false).visibility).isEqualTo(View.GONE)
    }

    @Test
    fun `the button on the widget asks for an empty expense`() {
        widget(BalanceWidgetState.Locked).performClick()
        val started = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertThat(started.filterEquals(OpenScreenActivity.intent(context, OutsideScreen.ADD_EXPENSE))).isTrue()
    }

    private lateinit var navigation: NavHostController

    @SuppressLint("RestrictedApi")
    private fun openForms() = navigation.currentBackStack.value
        .filter { it.destination.hasRoute<AddTransactionRoute>() }
        .map { it.toRoute<AddTransactionRoute>() }

    @Test
    fun `an empty form gives way to the next one, and a form that was started waits below it`() {
        rule.setContent {
            navigation = rememberNavController()
            NavHost(navigation, startDestination = DashboardRoute) {
                composable<DashboardRoute> { Text("Home") }
                composable<AddTransactionRoute> { Text("Form") }
            }
        }
        rule.runOnIdle { navigation.openForm(expense) }
        rule.runOnIdle { navigation.currentBackStackEntry!!.noteUntouched(true) }

        rule.runOnIdle { navigation.openForm(income) }
        rule.runOnIdle { assertThat(openForms()).containsExactly(income) }

        rule.runOnIdle {
            navigation.currentBackStackEntry!!.noteUntouched(false)
            navigation.openForm(expense)
        }
        rule.runOnIdle { assertThat(openForms()).containsExactly(income, expense).inOrder() }
    }
}
