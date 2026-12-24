package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.left.LeftActions
import com.youssefsolh.personalwallet.presentation.left.LeftCard
import com.youssefsolh.personalwallet.presentation.left.LeftContent
import com.youssefsolh.personalwallet.presentation.left.LeftSettingRow
import com.youssefsolh.personalwallet.presentation.left.LeftUiState
import com.youssefsolh.personalwallet.presentation.left.PayDayDialog
import com.youssefsolh.personalwallet.presentation.left.PayDayOfMonthDialog
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import org.junit.Test
import org.robolectric.annotation.Config

/** "Left until pay day": the card on Home, the page that explains the number, and the choice of the pay day. */
class LeftPicturesTest : ScreenPictures() {

    @Composable
    private fun Card(overview: LeftOverview) = LeftCard(
        overview = overview,
        onOpen = {},
        onPayDayChosen = {},
        onDismiss = {},
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
    )

    // On Home

    @Composable
    private fun Home(overview: LeftOverview) = TabScreen(TopLevelTab.HOME) {
        HomeContent(
            state = HomeSamples.home,
            actions = HomeActions(),
            transactionActions = TransactionActions(),
            left = { Card(overview) }
        )
    }

    @Test
    fun home() = capture("left_home") { Home(LeftSamples.left) }

    @Test
    fun homeInArabic() = captureArabic("left_home") { Home(LeftSamples.left) }

    @Test
    fun homeInLargeText() = captureLargeText("left_home") { Home(LeftSamples.left) }

    @Test
    fun homeAsking() = capture("left_home_question") { Home(LeftSamples.question) }

    /** Everything the card can say, below each other. */
    @Composable
    private fun Cards() = Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Card(LeftSamples.left)
        Card(LeftSamples.missing)
        Card(LeftSamples.lastDay)
        Card(LeftSamples.payDue)
        Card(LeftSamples.question)
        Card(LeftSamples.questionWithoutIncomes)
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun cards() = capture("left_cards") { Cards() }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun cardsInArabic() = captureArabic("left_cards") { Cards() }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun cardsInLargeText() = captureLargeText("left_cards") { Cards() }

    // The page

    @Composable
    private fun Page(overview: LeftOverview) = LeftContent(LeftUiState(overview), LeftActions(), onNavigateBack = {})

    @Test
    @Config(qualifiers = "+h1700dp")
    fun page() = capture("left_page") { Page(LeftSamples.left) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun pageInArabic() = captureArabic("left_page") { Page(LeftSamples.left) }

    @Test
    @Config(qualifiers = "+h4000dp")
    fun pageInLargeText() = captureLargeText("left_page") { Page(LeftSamples.left) }

    /** A phone held sideways. */
    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun pageInLandscape() = capture("left_page_landscape") { Page(LeftSamples.left) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun pageWithMissingMoney() = capture("left_page_missing") { Page(LeftSamples.missing) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun pageWithMissingMoneyInArabic() = captureArabic("left_page_missing") { Page(LeftSamples.missing) }

    @Test
    @Config(qualifiers = "+h3000dp")
    fun pageWithMissingMoneyInLargeText() = captureLargeText("left_page_missing") { Page(LeftSamples.missing) }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun pageWithBudgetsInside() = capture("left_page_budgets") { Page(LeftSamples.budgetsInside) }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun pageWithBudgetsInsideInArabic() = captureArabic("left_page_budgets") { Page(LeftSamples.budgetsInside) }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun pageWithBudgetsInsideInLargeText() = captureLargeText("left_page_budgets") { Page(LeftSamples.budgetsInside) }

    @Test
    fun pageWithPayDue() = capture("left_page_pay_due") { Page(LeftSamples.payDue) }

    @Test
    fun pageWithPayDueInArabic() = captureArabic("left_page_pay_due") { Page(LeftSamples.payDue) }

    @Test
    @Config(qualifiers = "+h1600dp")
    fun pageWithPayDueInLargeText() = captureLargeText("left_page_pay_due") { Page(LeftSamples.payDue) }

    private val asking get() = LeftSamples.question.copy(isOnHome = false)

    @Test
    fun pageAsking() = capture("left_page_question") { Page(asking) }

    @Test
    fun pageAskingInArabic() = captureArabic("left_page_question") { Page(asking) }

    @Test
    fun pageAskingInLargeText() = captureLargeText("left_page_question") { Page(asking) }

    @Test
    fun pageFailed() = capture("left_page_failed") {
        LeftContent(LeftUiState(loadError = uiText(R.string.left_load_failed)), LeftActions(), onNavigateBack = {})
    }

    // The pay day

    @Composable
    private fun PayDay() = PayDayDialog(LeftSamples.left, onChosen = {}, onDismiss = {})

    @Test
    fun payDay() = capture("left_pay_day") { PayDay() }

    @Test
    fun payDayInArabic() = captureArabic("left_pay_day") { PayDay() }

    @Test
    fun payDayInLargeText() = captureLargeText("left_pay_day") { PayDay() }

    @Composable
    private fun DayOfMonth() = PayDayOfMonthDialog(initial = 31, onChosen = {}, onDismiss = {})

    @Test
    fun dayOfMonth() = capture("left_pay_day_grid") { DayOfMonth() }

    @Test
    fun dayOfMonthInArabic() = captureArabic("left_pay_day_grid") { DayOfMonth() }

    @Test
    fun dayOfMonthInLargeText() = captureLargeText("left_pay_day_grid") { DayOfMonth() }

    @Test
    @Config(qualifiers = "+h200dp")
    fun setting() = capture("left_setting") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LeftSettingRow(LeftUiState(LeftSamples.left), onOpen = {})
            LeftSettingRow(LeftUiState(LeftSamples.question), onOpen = {})
        }
    }
}
