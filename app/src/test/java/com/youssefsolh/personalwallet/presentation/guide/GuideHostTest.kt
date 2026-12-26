package com.youssefsolh.personalwallet.presentation.guide

import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.HasDueDatesUseCase
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.HomeRoute
import com.youssefsolh.personalwallet.presentation.navigation.SettingsRoute
import com.youssefsolh.personalwallet.presentation.planning.RemindersRoute
import com.youssefsolh.personalwallet.presentation.start.FirstStartRoute
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.MemorySettings
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The tour over pages that are as simple as can be, on the routes of the real ones. What the real pages have to do
 * for it, they do with the same marks.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi")
class GuideHostTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val hasDueDates = MutableStateFlow(false)
    private val useCase: HasDueDatesUseCase = mockk { coEvery { this@mockk.invoke() } returns flow { hasDueDates.collect { emit(it) } } }
    private var savedState = SavedStateHandle()
    private var guide = viewModel()
    private lateinit var navigation: NavHostController
    private lateinit var view: View

    // What the sample pages show
    private var hasPurse by mutableStateOf(true)
    private var hasEntries by mutableStateOf(false)
    private var linesBefore by mutableStateOf(0)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var above by mutableStateOf(0.dp)
    private var isLoading by mutableStateOf(false)
    private var isRefused by mutableStateOf(false)
    private var fontScale by mutableStateOf(1f)

    private fun viewModel() = GuideViewModel(GuideMemory(MemorySettings()), useCase, FakeAlertStore(), savedState)

    @Composable
    private fun App(start: Any = HomeRoute) {
        view = LocalView.current
        navigation = rememberNavController()
        val targets = remember { GuideTargets() }
        val entry by navigation.currentBackStackEntryAsState()
        CompositionLocalProvider(LocalGuideTargets provides targets, LocalLayoutDirection provides direction, LocalDensity provides Density(1f, fontScale)) {
            Box(Modifier.fillMaxSize()) {
                NavHost(navigation, startDestination = start) {
                    composable<FirstStartRoute> { Text("First start") }
                    composable<HomeRoute> { Home() }
                    composable<EditWalletRoute> { Form(GuideTarget.WALLET_BALANCE, GuideTarget.SAVE_WALLET) { hasPurse = false } }
                    composable<AddWalletRoute> { NewWallet() }
                    composable<AddTransactionRoute> { Form(GuideTarget.AMOUNT, GuideTarget.SAVE_ENTRY) { hasEntries = true } }
                    composable<SettingsRoute> { Text("The settings") }
                    composable<RemindersRoute> {
                        GuideReady(GuidePlace.REMINDERS)
                        Text("The reminders", Modifier.guideTarget(GuideTarget.REMINDER_KINDS))
                    }
                }
                GuideHost(guide, targets, navigation, entry?.destination)
            }
        }
    }

    @Composable
    private fun Home() {
        val list = rememberLazyListState()
        GuideList(list)
        GuideReady(GuidePlace.HOME)
        Column {
            Button(onClick = { navigation.navigate(SettingsRoute) }, Modifier.guideTarget(GuideTarget.SETTINGS)) { Text("Settings") }
            LazyColumn(state = list) {
                item { Text("Total", Modifier.guideTarget(GuideTarget.TOTAL)) }
                if (hasPurse) item { Go("Purse", GuideTarget.FIRST_BALANCE, EditWalletRoute("cash")) }
                items(linesBefore) { Text("Line $it", Modifier.height(100.dp)) }
                item { Go("Add expense", GuideTarget.ADD, AddTransactionRoute()) }
                if (hasEntries) item { Text("Coffee", Modifier.guideTarget(GuideTarget.LATEST)) }
                item { Go("Add wallet", GuideTarget.ADD_WALLET, AddWalletRoute) }
            }
        }
    }

    @Composable
    private fun Go(name: String, target: GuideTarget, route: Any) =
        Button(onClick = { navigation.navigate(route) }, Modifier.guideTarget(target)) { Text(name) }

    /** Asks for the kind first, and then has a form in its place. */
    @Composable
    private fun NewWallet() {
        var kind by rememberSaveable { mutableStateOf<String?>(null) }
        GuideReady(GuidePlace.NEW_WALLET)
        if (kind == null) {
            Button(onClick = { kind = "Bank" }, Modifier.guideTarget(GuideTarget.WALLET_KIND)) { Text("Bank") }
        } else {
            Form(GuideTarget.WALLET_NAME, GuideTarget.SAVE_WALLET) {}
        }
    }

    /** With a button that opens a page with everything there is to choose from, in the place of the form. */
    @Composable
    private fun Categories() {
        var chosen by rememberSaveable { mutableStateOf("Food") }
        var isOpen by rememberSaveable { mutableStateOf(false) }
        if (isOpen) {
            GuidePause()
            Button(onClick = { isOpen = false; chosen = "Books" }) { Text("Books") }
        } else {
            Button(onClick = { isOpen = true }, Modifier.guideTarget(GuideTarget.CATEGORY, done = chosen)) { Text("More than $chosen") }
        }
    }

    @Composable
    private fun Form(field: GuideTarget, save: GuideTarget, onSaved: () -> Unit) {
        var text by rememberSaveable { mutableStateOf("") }
        var isSaved by remember { mutableStateOf(false) }
        if (isLoading) {
            Text("Loading")
            return
        }
        GuideReady(remember(save) { GuidePlace.entries.filter { it.save == save } })
        val leave = askBeforeLeaving(text.isNotEmpty() && !isSaved) { navigation.popBackStack() }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Button(onClick = leave) { Text("Arrow") }
            // Such as the answer to a question for the exchange rate
            Spacer(Modifier.height(above))
            if (field == GuideTarget.AMOUNT) Categories()
            TextField(text, { text = it }, Modifier.fillMaxWidth().testTag("field").guideTarget(field, done = text.ifEmpty { null }))
            val targets = LocalGuideTargets.current
            Button(
                onClick = {
                    targets?.onTriedToSave()
                    if (isRefused) return@Button
                    isSaved = true
                    onSaved()
                    navigation.popBackStack()
                },
                modifier = Modifier.guideTarget(save, done = true.takeIf { isSaved })
            ) { Text("Save") }
        }
    }

    private fun open(start: Any = HomeRoute) {
        rule.setContent { App(start) }
        rule.waitForIdle()
    }

    private fun begin(tour: GuideTour = GuideTour.FIRST_STEPS) = onScreen { guide.start(tour) }

    private fun onScreen(act: () -> Unit) {
        rule.runOnUiThread(act)
        rule.mainClock.advanceTimeBy(PATIENCE)
        rule.waitForIdle()
    }

    private fun text(@StringRes id: Int, vararg args: Any): SemanticsNodeInteraction = rule.onNodeWithText(rule.activity.getString(id, *args))
    private fun tap(@StringRes id: Int) = tap(rule.activity.getString(id))
    private fun tap(name: String) {
        rule.onNodeWithText(name).performClick()
        rule.mainClock.advanceTimeBy(PATIENCE)
        rule.waitForIdle()
    }

    private fun back() = onScreen { rule.activity.onBackPressedDispatcher.onBackPressed() }
    private val target get() = guide.progress.value?.move?.target
    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun turnOnTheScreenReader() = shadowOf(rule.activity.getSystemService(AccessibilityManager::class.java)).run {
        setEnabled(true)
        setTouchExplorationEnabled(true)
    }

    /** Whether a screen reader gets to it. For what is covered there is no answer. */
    private fun isReachable(node: SemanticsNodeInteraction): Boolean =
        view.accessibilityNodeProvider.createAccessibilityNodeInfo(node.fetchSemanticsNode().id) != null

    @Test
    fun `the tour goes on when the user does what it says`() {
        open()
        begin()
        text(R.string.guide_purse).assertIsDisplayed()
        text(R.string.guide_step, 1, 5).assertIsDisplayed()

        tap("Purse")
        text(R.string.guide_purse_amount).assertIsDisplayed()
        rule.onNodeWithTag("field").performTextInput("80")
        // Writing alone does not take the words away, somebody may still be thinking
        text(R.string.guide_purse_amount).assertIsDisplayed()
        tap(R.string.guide_next)
        text(R.string.guide_purse_save).assertIsDisplayed()
        tap("Save")

        text(R.string.guide_elsewhere).assertIsDisplayed()
        text(R.string.guide_step, 2, 5).assertIsDisplayed()
    }

    @Test
    fun `the tour itself saves nothing, and not now leads through all of it`() {
        open()
        begin()
        listOf(R.string.guide_purse, R.string.guide_elsewhere, R.string.guide_expense).forEach {
            text(it).assertIsDisplayed()
            tap(R.string.guide_not_now)
        }
        // There is no expense, so it says only what there is
        text(R.string.guide_total).assertIsDisplayed()
        tap(R.string.guide_next)
        assertThat(target).isEqualTo(GuideTarget.SETTINGS)
        tap(R.string.guide_done)
        assertThat(guide.progress.value).isNull()
        assertThat(hasEntries).isFalse()
        assertThat(hasPurse).isTrue()
    }

    @Test
    fun `not now on a form that has something in it asks before it is lost`() {
        open()
        begin()
        tap("Purse")
        rule.onNodeWithTag("field").performTextInput("80")
        tap(R.string.guide_not_now)
        text(R.string.discard_title).assertIsDisplayed()

        // Whoever stays can finish, and nothing of the tour lies over the button that saves
        tap(R.string.discard_keep)
        rule.onNodeWithText("80").assertIsDisplayed()
        text(R.string.guide_waits).assertDoesNotExist()
        tap("Save")
        text(R.string.guide_elsewhere).assertIsDisplayed()
    }

    @Test
    fun `the tour steps aside when the form can't be saved, and goes on when it was`() {
        open()
        begin()
        tap("Purse")
        tap(R.string.guide_next)
        isRefused = true
        tap("Save")
        text(R.string.guide_purse_save).assertDoesNotExist()
        rule.onNodeWithTag("field").performClick().performTextInput("80")
        isRefused = false
        tap("Save")
        text(R.string.guide_elsewhere).assertIsDisplayed()
    }

    @Test
    fun `not now on an empty form closes it`() {
        open()
        begin()
        tap("Purse")
        tap(R.string.guide_not_now)
        text(R.string.guide_elsewhere).assertIsDisplayed()
    }

    @Test
    fun `everything but the target is out of reach`() {
        turnOnTheScreenReader()
        open()
        begin()
        val inTheDark = rule.onNodeWithText("Add wallet")
        assertThat(isReachable(rule.onNodeWithText("Purse"))).isTrue()
        assertThat(isReachable(text(R.string.guide_purse))).isTrue()
        listOf(inTheDark, rule.onNodeWithText("Settings"), rule.onNodeWithText("Add expense"), rule.onNodeWithText("Total")).forEach {
            assertThat(isReachable(it)).isFalse()
        }
        tap("Add wallet")
        assertThat(target).isEqualTo(GuideTarget.FIRST_BALANCE)
        text(R.string.guide_purse).assertIsDisplayed()

        onScreen(guide::end)
        assertThat(isReachable(inTheDark)).isTrue()
    }

    @Test
    fun `the words never lie on what they speak of, also from right to left`() {
        open()
        begin()
        LayoutDirection.entries.forEach {
            direction = it
            rule.waitForIdle()
            assertWithMessage("$it").that(bounds(text(R.string.guide_purse)).overlaps(bounds(rule.onNodeWithText("Purse")))).isFalse()
        }
        tap("Purse")
        assertThat(target).isEqualTo(GuideTarget.WALLET_BALANCE)
    }

    @Test
    fun `what is further down the list is scrolled to`() {
        linesBefore = 40
        hasPurse = false
        open()
        rule.onNodeWithText("Add wallet").assertDoesNotExist()
        begin()
        text(R.string.guide_elsewhere).assertIsDisplayed()
        // The whole of it
        val button = rule.onNodeWithText("Add wallet").fetchSemanticsNode()
        assertThat(button.boundsInRoot.height).isWithin(1f).of(button.size.height.toFloat())
        // The purse was not there. Nobody has to know that a step was left out
        text(R.string.guide_step, 1, 4).assertIsDisplayed()
    }

    @Test
    fun `a target that goes away is not waited for`() {
        open()
        begin()
        rule.runOnUiThread { hasPurse = false }
        rule.waitUntil(2 * PATIENCE) { text(R.string.guide_elsewhere).isDisplayed() }
    }

    @Test
    fun `what there was to choose from may be gone after the choice`() {
        open()
        begin()
        onScreen(guide::nextStep)
        tap("Add wallet")
        text(R.string.guide_wallet_kind).assertIsDisplayed()
        tap("Bank")
        text(R.string.guide_wallet_name).assertIsDisplayed()
    }

    @Test
    fun `the tour waits while something is chosen on a page of its own`() {
        open()
        begin()
        repeat(2) { onScreen(guide::nextStep) }
        tap("Add expense")
        // Without an amount there is no going on, because the form could not be saved
        text(R.string.guide_expense_amount).assertIsDisplayed()
        text(R.string.guide_next).assertDoesNotExist()
        rule.onNodeWithTag("field").performTextInput("80")
        tap(R.string.guide_next)
        tap("More than Food")
        repeat(3) { onScreen { } }
        rule.onNodeWithText("Books").assertIsDisplayed()
        text(R.string.guide_expense_category).assertDoesNotExist()
        tap("Books")
        assertThat(target).isEqualTo(GuideTarget.SAVE_ENTRY)
    }

    @Test
    fun `the button that saves stays in sight when the page grows above it`() {
        above = 700.dp
        open()
        begin()
        tap("Purse")
        tap(R.string.guide_next)
        rule.onNodeWithText("Save").assertIsDisplayed()

        rule.runOnUiThread { above = 1000.dp }
        rule.waitUntil(PATIENCE) { !rule.onNodeWithText("Save").isDisplayed() }
        rule.waitUntil(PATIENCE) { rule.onNodeWithText("Save").isDisplayed() }
        tap("Save")
        text(R.string.guide_elsewhere).assertIsDisplayed()
    }

    @Test
    fun `a page that takes long to load loses no step`() {
        isLoading = true
        open()
        begin()
        tap("Purse")
        repeat(2) { onScreen { } }
        // Nothing dark lies over it meanwhile
        assertThat(target).isEqualTo(GuideTarget.WALLET_BALANCE)
        text(R.string.guide_purse_amount).assertDoesNotExist()
        rule.onNodeWithText("Loading").assertIsDisplayed()

        rule.runOnUiThread { isLoading = false }
        rule.waitUntil(PATIENCE) { text(R.string.guide_purse_amount).isDisplayed() }
    }

    @Test
    fun `a page that never loads does not hold the tour for ever`() {
        isLoading = true
        open()
        begin()
        tap("Purse")
        rule.mainClock.advanceTimeBy(60_000)
        rule.waitForIdle()
        assertThat(target).isNotEqualTo(GuideTarget.WALLET_BALANCE)
    }

    @Test
    fun `a form that was saved in one step does not count in the next`() {
        open()
        begin()
        tap("Purse")
        tap(R.string.guide_next)
        tap("Save")
        // Only looked at, on the page where the kind is chosen. It has no button that saves
        tap("Add wallet")
        text(R.string.guide_wallet_kind).assertIsDisplayed()
        onScreen { navigation.popBackStack() }
        text(R.string.guide_elsewhere).assertIsDisplayed()
    }

    @Test
    fun `Back ends the tour and nothing else`() {
        open()
        begin()
        tap("Purse")
        back()
        assertThat(guide.progress.value).isNull()
        rule.onNodeWithTag("field").assertIsDisplayed()
        back()
        rule.onNodeWithText("Purse").assertIsDisplayed()
    }

    @Test
    fun `Back ends the tour also on a form that would ask`() {
        open()
        begin()
        tap("Purse")
        rule.onNodeWithTag("field").performTextInput("80")
        back()
        assertThat(guide.progress.value).isNull()
        text(R.string.discard_title).assertDoesNotExist()
        rule.onNodeWithText("80").assertIsDisplayed()
    }

    @Test
    fun `the cross ends the tour and leaves what was entered`() {
        open()
        begin()
        tap("Purse")
        rule.onNodeWithTag("field").performTextInput("80")
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.guide_end)).performClick()
        rule.waitForIdle()
        assertThat(guide.progress.value).isNull()
        rule.onNodeWithText("80").assertIsDisplayed()
    }

    @Test
    fun `on another page the tour waits and lets the user do as they like`() {
        turnOnTheScreenReader()
        open()
        begin()
        onScreen { navigation.navigate(SettingsRoute) }
        text(R.string.guide_waits).assertIsDisplayed()
        assertThat(isReachable(rule.onNodeWithText("The settings"))).isTrue()
        tap(R.string.guide_go_on)
        text(R.string.guide_purse).assertIsDisplayed()
    }

    @Test
    fun `turning the phone changes nothing`() {
        val tester = StateRestorationTester(rule)
        tester.setContent { App() }
        begin()
        tap("Purse")
        rule.onNodeWithTag("field").performTextInput("80")
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.advanceTimeBy(PATIENCE)
        rule.waitForIdle()
        text(R.string.guide_purse_amount).assertIsDisplayed()
        rule.onNodeWithText("80").assertIsDisplayed()
        tap(R.string.guide_next)
        text(R.string.guide_purse_save).assertIsDisplayed()
    }

    @Test
    fun `it goes on after Android has closed the app`() {
        val tester = StateRestorationTester(rule)
        tester.setContent { App() }
        begin()
        tap("Purse")
        savedState = savedState.afterProcessDeath()
        guide = viewModel()
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.advanceTimeBy(PATIENCE)
        rule.waitForIdle()
        text(R.string.guide_purse_amount).assertIsDisplayed()
    }

    @Test
    fun `with something due on a day it offers reminders, and opens them only when asked to`() {
        hasDueDates.value = true
        open()
        begin()
        while (guide.progress.value!!.move.action != GuideAction.ASK) onScreen(guide::nextStep)
        text(R.string.guide_remind).assertIsDisplayed()
        rule.onNodeWithText("The reminders").assertDoesNotExist()
        tap(R.string.guide_yes)
        text(R.string.guide_remind_kinds).assertIsDisplayed()
        tap(R.string.guide_done)
        assertThat(guide.progress.value).isNull()
    }

    @Test
    fun `the first start ends with one question, which is asked once`() {
        turnOnTheScreenReader()
        open()
        onScreen(guide::onSetUp)
        text(R.string.guide_offer_text).assertIsDisplayed()
        assertThat(isReachable(rule.onNodeWithText("Purse"))).isFalse()
        tap(R.string.guide_offer_later)
        text(R.string.guide_offer_text).assertDoesNotExist()
        tap("Purse")
        rule.onNodeWithTag("field").assertIsDisplayed()
    }

    @Test
    fun `nothing lies over the first screen`() {
        open(start = FirstStartRoute)
        onScreen(guide::onSetUp)
        begin()
        rule.onNodeWithText("First start").assertIsDisplayed()
        text(R.string.guide_waits).assertDoesNotExist()
        text(R.string.guide_offer_text).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-mdpi")
    fun `with large text on a small phone the words come first, then the place`() {
        fontScale = 2f
        hasPurse = false
        open()
        begin()
        text(R.string.guide_elsewhere).assertIsDisplayed()
        tap(R.string.guide_show_place)
        text(R.string.guide_elsewhere).assertDoesNotExist()
        text(R.string.guide_not_now).assertIsDisplayed()
        tap("Add wallet")
        text(R.string.guide_wallet_kind).assertExists()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-mdpi")
    fun `on a phone held sideways there is room for both`() {
        open()
        begin()
        text(R.string.guide_purse).assertIsDisplayed()
        tap("Purse")
        text(R.string.guide_purse_amount).assertIsDisplayed()
    }

    private companion object {
        /** Longer than the tour looks for something that is not there. */
        const val PATIENCE = 3000L
    }
}
