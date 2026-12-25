package com.youssefsolh.personalwallet.presentation.navigation

import android.annotation.SuppressLint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsRoute
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.people.PersonRoute
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import com.youssefsolh.personalwallet.presentation.ui.common.stayWhileSaving
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lists with their details beside them, also while the window becomes wider or narrower. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h800dp-mdpi")
class PanesTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var navigation: NavHostController
    private var width by mutableStateOf(WIDE)
    private var isSaving by mutableStateOf(false)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var timesShown = 0

    @Composable
    private fun App() {
        navigation = rememberNavController()
        // As it is while the content is built, and as it becomes later
        val window = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize(width, 800)
            override val containerDpSize = DpSize(width.dp, 800.dp)
        }
        CompositionLocalProvider(LocalWindowInfo provides window, LocalLayoutDirection provides direction) {
            PanesForTests(
                navController = navigation,
                startDestination = HomeRoute,
                pages = { panes ->
                    composable<HomeRoute> { Text("Home") }
                    listPage<TransactionListRoute>(panes, navigation, onlyAlone = true) { entry ->
                        Text("What it was spent on", Modifier.clickable { navigation.from(entry) { navigate(TransactionDetailsRoute("t")) } })
                    }
                    composable<TransactionDetailsRoute> { Text("One transaction") }
                    listPage<PlanningRoute>(panes, navigation) { Text("Planning") }
                    listPage<DebtsRoute>(panes, navigation) { entry ->
                        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { timesShown++ }
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(100) { index ->
                                val name = "Person $index"
                                Text(
                                    name,
                                    Modifier.height(48.dp).markedWhileOpen(name).clickable(
                                        onClick = opening(name) { navigation.from(entry) { navigate(PersonRoute(name)) } }
                                    )
                                )
                            }
                        }
                    }
                    composable<PersonRoute> { entry -> Form(entry.toRoute<PersonRoute>().name) }
                }
            ) { _, content -> content(Modifier.width(width.dp)) }
        }
    }

    @Composable
    private fun Form(name: String) {
        var text by rememberSaveable { mutableStateOf("") }
        val leave = stayWhileSaving(isSaving, askBeforeLeaving(hasChanges = text.isNotEmpty()) { navigation.popBackStack() })
        Column {
            Text("Form of $name", Modifier.clickable(onClick = leave))
            TextField(text, { text = it }, Modifier.testTag("field"))
        }
    }

    private fun open(vararg routes: Any) {
        rule.setContent { App() }
        go { routes.forEach { navigate(it) } }
    }

    private fun go(action: NavHostController.() -> Unit) {
        rule.runOnIdle { navigation.action() }
        rule.waitForIdle()
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    private fun assertShown(vararg texts: String) = texts.forEach { rule.onNodeWithText(it).assertIsDisplayed() }

    private fun assertGone(vararg texts: String) = texts.forEach { rule.onNodeWithText(it).assertDoesNotExist() }

    @SuppressLint("RestrictedApi")
    private fun pages(): Int = navigation.currentBackStack.value.count { it.destination !is NavGraph }

    @Test
    fun `just below the width for two panes a page covers the list, as it always did`() {
        width = 839
        open(DebtsRoute)
        assertGone(NOTHING_OPEN)
        tap("Person 1")
        assertShown("Form of Person 1")
        assertGone("Person 1")
    }

    @Test
    fun `from that width on the list stays, and another line takes the place of the first`() {
        width = 840
        open(DebtsRoute)
        assertShown("Person 1", NOTHING_OPEN)
        tap("Person 1")
        assertShown("Person 1", "Form of Person 1")
        rule.onNodeWithText("Person 1").assertIsSelected()
        tap("Person 2")
        assertShown("Person 1", "Form of Person 2")
        assertGone("Form of Person 1")
        assertThat(pages()).isEqualTo(3)
    }

    @Test
    fun `Back closes what is beside the list, then the list`() {
        open(DebtsRoute)
        tap("Person 1")
        go { popBackStack() }
        assertShown("Person 1", NOTHING_OPEN)
        go { popBackStack() }
        assertShown("Home")
        assertGone("Person 1", NOTHING_OPEN)
    }

    @Test
    fun `the list keeps its place and the form its text while a phone is folded and unfolded`() {
        open(DebtsRoute)
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Person 60"))
        tap("Person 60")
        rule.onNodeWithTag("field").performTextInput("half written")

        width = 400
        rule.waitForIdle()
        assertShown("Form of Person 60", "half written")
        assertGone("Person 60")
        width = WIDE
        rule.waitForIdle()
        assertShown("Form of Person 60", "half written", "Person 60")
        rule.onNodeWithText("Person 60").assertIsSelected()

        width = 400
        rule.waitForIdle()
        go { popBackStack() }
        assertShown("Person 60")
    }

    @Test
    fun `it is the same when Android builds the screen anew for the other width`() {
        val tester = StateRestorationTester(rule)
        var next = WIDE
        tester.setContent {
            // Set before anything is drawn, as in a new activity
            remember { next.also { width = it } }
            App()
        }
        go { navigate(DebtsRoute) }
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Person 60"))
        tap("Person 60")
        rule.onNodeWithTag("field").performTextInput("half written")

        for (to in listOf(400, WIDE, 400, WIDE)) {
            next = to
            tester.emulateSavedInstanceStateRestore()
            rule.waitForIdle()
            assertShown("Form of Person 60", "half written")
            if (to == WIDE) assertShown("Person 60") else assertGone("Person 60")
        }
        next = 400
        tester.emulateSavedInstanceStateRestore()
        go { popBackStack() }
        assertShown("Person 60")
    }

    @Test
    fun `what was typed is only thrown away when the user says so`() {
        open(DebtsRoute)
        tap("Person 1")
        rule.onNodeWithTag("field").performTextInput("half written")
        tap("Person 2")
        assertShown("Form of Person 1", DISCARD)
        tap(KEEP)
        assertShown("Form of Person 1", "half written")
        assertGone(DISCARD)

        tap("Person 2")
        tap(DISCARD)
        assertShown("Form of Person 2")
        assertGone(DISCARD, "Form of Person 1")
    }

    @Test
    fun `after a tap in the list was taken back, the form's own way out leads to the list again`() {
        open(DebtsRoute)
        tap("Person 1")
        rule.onNodeWithTag("field").performTextInput("half written")
        tap("Person 2")
        tap(KEEP)
        tap("Form of Person 1")
        tap(DISCARD)
        assertShown(NOTHING_OPEN)
    }

    @Test
    fun `nothing takes the place of a form while it is being saved`() {
        open(DebtsRoute)
        tap("Person 1")
        isSaving = true
        tap("Person 2")
        assertShown("Form of Person 1")
        isSaving = false
        tap("Person 2")
        assertShown("Form of Person 2")
    }

    @Test
    fun `the list reads its numbers again when something beside it was closed`() {
        open(DebtsRoute)
        tap("Person 1")
        val before = timesShown
        go { popBackStack() }
        assertThat(timesShown).isGreaterThan(before)
    }

    @Test
    fun `the list is on the left, and on the right in Arabic`() {
        open(DebtsRoute)
        tap("Person 1")
        fun left(text: String) = rule.onNodeWithText(text).getBoundsInRoot().left
        assertThat(left("Person 1") < left("Form of Person 1")).isTrue()
        direction = LayoutDirection.Rtl
        rule.waitForIdle()
        assertThat(left("Person 1") > left("Form of Person 1")).isTrue()
    }

    @Test
    fun `the transactions behind a number are a list of their own, except beside the plans`() {
        open(TransactionListRoute())
        assertShown("What it was spent on", NOTHING_OPEN)
        tap("What it was spent on")
        assertShown("What it was spent on", "One transaction")

        go { popBackStack<HomeRoute>(inclusive = false) }
        go { navigate(PlanningRoute) }
        go { navigate(TransactionListRoute()) }
        assertShown("Planning", "What it was spent on")
        tap("What it was spent on")
        assertShown("Planning", "One transaction")
        assertGone("What it was spent on")
        go { popBackStack() }
        assertShown("Planning", "What it was spent on")
    }

    @Test
    fun `the debts opened from the plans have the window for themselves`() {
        open(PlanningRoute, DebtsRoute)
        assertShown("Person 1", NOTHING_OPEN)
        assertGone("Planning")
        go { popBackStack() }
        assertShown("Planning", NOTHING_OPEN)
        assertThat(navigation.currentDestination!!.hasRoute<PlanningRoute>()).isTrue()
    }

    @Test
    fun `what was open beside a tab is there again when the tab is`() {
        open()
        // The way every tab is opened. Navigation keeps what belongs to a tab only then
        go { openTab(TopLevelTab.PLANNING) }
        go { navigate(TransactionListRoute()) }
        go { openTab(TopLevelTab.HOME) }
        assertShown("Home")
        assertGone("Planning", "What it was spent on")
        go { openTab(TopLevelTab.PLANNING) }
        assertShown("Planning", "What it was spent on")
    }

    private companion object {
        const val WIDE = 1100
        const val NOTHING_OPEN = "Choose something from the list to see it here."
        const val DISCARD = "Discard"
        const val KEEP = "Keep editing"
    }
}
