package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.presentation.entry.CategoryPage
import com.youssefsolh.personalwallet.presentation.goals.GoalsSummary
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionsContent
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.planning.PlanningContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferActions
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import org.junit.Test
import org.robolectric.RuntimeEnvironment

/**
 * What people see most, in other windows than that of an upright phone: on a tablet, on an unfolded
 * phone and on a small phone held sideways. Forms also in what the keyboard leaves of the last one.
 */
class SizePicturesTest : ScreenPictures() {

    private fun captureSizes(name: String, sizes: Map<String, String> = SIZES, content: @Composable () -> Unit) =
        sizes.forEach { (size, qualifiers) ->
            RuntimeEnvironment.setQualifiers(qualifiers)
            draw("size_${name}_$size", ThemeMode.LIGHT, content)
        }

    @Test
    fun home() = captureSizes("home") {
        TabScreen(TopLevelTab.HOME) { HomeContent(HomeSamples.homeFull, HomeActions(), TransactionActions()) }
    }

    @Test
    fun transactions() = captureSizes("transactions") {
        TabScreen(TopLevelTab.TRANSACTIONS) {
            TransactionsContent(HomeSamples.transactionsTab, SearchActions(), TransactionActions(), onAdd = {}, onNavigateBack = null)
        }
    }

    @Test
    fun reports() = captureSizes("reports") {
        TabScreen(TopLevelTab.REPORTS) { ReportsContent(SampleData.reports, ReportsActions()) }
    }

    @Test
    fun planning() = captureSizes("planning") {
        TabScreen(TopLevelTab.PLANNING) {
            PlanningContent(PlanningSampleData.planning, onOpen = {}, goals = {
                GoalsSummary(GoalSampleData.overview, onOpenGoal = {}, onOpenGoals = {})
            })
        }
    }

    @Test
    fun settings() = captureSizes("settings") {
        SettingsContent(SampleData.settings, lockAvailable = true, actions = SettingsActions())
    }

    /** The form that people fill in every day. */
    @Test
    fun entry() = captureSizes("entry") { Entry(EntrySampleData.typing) }

    /** The keyboard is there from the start, for the amount. */
    @Test
    fun entryAboveTheKeyboard() = captureSizes("entry", mapOf(KEYBOARD)) {
        Entry(EntrySampleData.typing.copy(description = "", matches = emptyList()))
    }

    @Composable
    private fun Entry(state: AddTransactionUiState) =
        AddTransactionContent(state, AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {})

    /** One of the other forms: they all have the same page around them. */
    @Test
    fun form() = captureSizes("form", SIZES + KEYBOARD) {
        TransferContent(SampleData.transfer, TransferActions(), onNavigateBack = {}, onAddWallet = {})
    }

    /** The search field stands in the place of the title there, or nothing would be left for the list. */
    @Test
    fun categories() = captureSizes("categories", SIZES + KEYBOARD) {
        CategoryPage(EntrySampleData.expense, "expense_transport", EntrySampleData.categoryUse, {}, {}, {})
    }

    private companion object {
        val SIZES = mapOf(
            "tablet" to "+w1280dp-h800dp-land-mdpi",
            "unfolded" to "+w674dp-h842dp-port-mdpi",
            "sideways" to "+w640dp-h360dp-land-mdpi"
        )
        val KEYBOARD = "sideways_keyboard" to "+w640dp-h160dp-land-mdpi"
    }
}
