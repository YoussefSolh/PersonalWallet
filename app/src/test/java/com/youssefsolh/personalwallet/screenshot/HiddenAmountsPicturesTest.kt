package com.youssefsolh.personalwallet.screenshot

import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.goals.GoalsSummary
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckActions
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckContent
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.pdf.PdfActions
import com.youssefsolh.personalwallet.presentation.pdf.PdfContent
import com.youssefsolh.personalwallet.presentation.pdf.PdfUiState
import com.youssefsolh.personalwallet.presentation.planning.PlanningContent
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import java.math.BigDecimal

/** The main screens while the user has hidden all amounts. */
class HiddenAmountsPicturesTest : ScreenPictures() {

    @get:Rule
    val shownAmounts = ShownAmounts()

    @Before
    fun hide() {
        areAmountsHidden = true
    }

    @Composable
    private fun Home() = TabScreen(TopLevelTab.HOME) {
        HomeContent(state = HomeSamples.homeFull.copy(notice = null), actions = HomeActions(), transactionActions = TransactionActions())
    }

    @Test
    fun home() = capture("hidden_home") { Home() }

    /** The report itself has the amounts, and says so before it is made. */
    @Test
    fun pdf() = capture("hidden_pdf") { PdfContent(PdfUiState(period = ReportPeriod.YEAR, range = PdfSamples.year), PdfActions()) }

    @Test
    fun homeInArabic() = captureArabic("hidden_home") { Home() }

    @Test
    fun homeInLargeText() = captureLargeText("hidden_home") { Home() }

    @Composable
    private fun Wallet() = WalletDetailContent(
        state = HomeSamples.walletDetail, actions = WalletDetailActions(), searchActions = SearchActions(),
        transactionActions = TransactionActions(), onNavigateBack = {}, onAddTransaction = {}, onTransfer = {}, onEditWallet = {}
    )

    @Test
    fun wallet() = capture("hidden_wallet") { Wallet() }

    @Composable
    private fun Reports() = TabScreen(TopLevelTab.REPORTS) { ReportsContent(state = HomeSamples.reports, actions = ReportsActions()) }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun reports() = capture("hidden_reports") { Reports() }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun reportsInArabic() = captureArabic("hidden_reports") { Reports() }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun planning() = capture("hidden_planning") {
        PlanningContent(
            state = PlanningSampleData.planning,
            onOpen = {},
            goals = { GoalsSummary(GoalSampleData.overview, onOpenGoal = {}, onOpenGoals = {}) }
        )
    }

    /** Here the user has to see the numbers, so the eye is at hand. */
    @Test
    fun balanceCheck() = capture("hidden_balance_check") {
        BalanceCheckContent(state = HomeSamples.balanceCheck, actions = BalanceCheckActions(), onNavigateBack = {})
    }

    @Test
    fun widget() = capture("hidden_widget") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (state in listOf(BalanceWidgetState.Hidden, BalanceWidgetState.Balance(BigDecimal("16031.62"), MoneyUnit("$")))) {
                AndroidView(
                    factory = { context -> FrameLayout(context).apply { addView(BalanceWidgetViews.build(context, state).apply(context, this)) } },
                    modifier = Modifier.size(width = 220.dp, height = 72.dp)
                )
            }
        }
    }
}
