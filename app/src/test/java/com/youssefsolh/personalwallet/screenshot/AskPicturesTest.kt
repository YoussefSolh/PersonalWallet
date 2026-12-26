package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.question.AverageStep
import com.youssefsolh.personalwallet.domain.question.CalendarDays
import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.Question
import com.youssefsolh.personalwallet.domain.question.QuestionAnswer
import com.youssefsolh.personalwallet.domain.question.QuestionKind
import com.youssefsolh.personalwallet.domain.usecase.BiggestEntry
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.presentation.ask.AskActions
import com.youssefsolh.personalwallet.presentation.ask.AskContent
import com.youssefsolh.personalwallet.presentation.ask.AskUiState
import com.youssefsolh.personalwallet.presentation.ask.AskedThings
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
import com.youssefsolh.personalwallet.presentation.home.TransactionsContent
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import org.junit.Test
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Calendar
import java.util.TimeZone

/** Asking a question, and the ways that lead there. */
class AskPicturesTest : ScreenPictures() {

    private val now = LocalDate.of(2026, 3, 18).toEpochDay() * 24 * 60 * 60 * 1000
    private val utc = TimeZone.getTimeZone("UTC")
    private val calendar = CalendarDays(now, utc, Periods(1, utc, Calendar.MONDAY))
    private val things = AskedThings(wallets = SampleData.wallets, categories = SampleData.expenseCategories, calendar = calendar)
    private val dollars = SampleData.wallets.first().unit

    private fun total(amount: String, count: Int) = QuestionAnswer.Total(BigDecimal(amount), dollars, count)

    @Composable
    private fun Page(question: Question?, answer: QuestionAnswer?, text: String = "How much did I spend on groceries last month?") = AskContent(
        state = AskUiState(text = text, hasAsked = true, question = question, answer = answer, things = things),
        actions = AskActions(),
        onNavigateBack = {}
    )

    @Composable
    private fun Sum() =
        Page(Question(QuestionKind.SUM, categoryId = "expense_groceries", period = calendar.named(NamedPeriod.LAST_MONTH)), total("412.35", 9))

    @Test
    fun start() = capture("ask") { AskContent(AskUiState(), AskActions(), onNavigateBack = {}) }

    @Test
    fun sum() = capture("ask_sum") { Sum() }

    @Test
    fun sumArabic() = captureArabic("ask_sum") { Sum() }

    @Test
    fun sumLarge() = captureLargeText("ask_sum") { Sum() }

    @Test
    @Config(qualifiers = "+w1000dp-h700dp")
    fun sumTablet() = capture("ask_sum_tablet") { Sum() }

    @Test
    fun notUnderstood() = capture("ask_not_understood") { Page(null, null, text = "What will the weather be like?") }

    @Test
    fun compare() = capture("ask_compare") {
        Page(
            Question(QuestionKind.COMPARE, period = calendar.named(NamedPeriod.THIS_MONTH), comparedWith = calendar.named(NamedPeriod.LAST_MONTH)),
            QuestionAnswer.Comparison(total("2184.40", 31), total("2760.10", 44), laterSoFar = total("2184.40", 31), earlierSoFar = total("1980.10", 28)),
            text = "Did I spend more this month than last month?"
        )
    }

    @Test
    fun biggest() = capture("ask_biggest") {
        val flight = Transaction(
            id = "t", amount = BigDecimal("389.00"), type = TransactionType.EXPENSE, description = "Flight to Lisbon", categoryId = "expense_travel",
            fromWalletId = "w3", toWalletId = null, timestamp = now
        )
        Page(
            Question(QuestionKind.BIGGEST, period = calendar.named(NamedPeriod.THIS_YEAR)),
            QuestionAnswer.Biggest(BiggestEntry(flight, flight.amount, SampleData.wallets[2].unit, BigDecimal("422.83"), dollars)),
            text = "What was my biggest expense this year?"
        )
    }

    @Test
    fun average() = capture("ask_average") {
        Page(
            Question(QuestionKind.AVERAGE, text = "coffee", per = AverageStep.WEEK),
            QuestionAnswer.Average(BigDecimal("11.20"), total("123.20", 27), calendar.named(NamedPeriod.THIS_YEAR)),
            text = "How much do I spend on coffee per week?"
        )
    }

    @Test
    fun noBudget() = capture("ask_no_budget") {
        Page(
            Question(QuestionKind.BUDGET_LEFT, type = null, categoryId = "expense_transport"), QuestionAnswer.BudgetsLeft(emptyList(), dollars),
            text = "How much is left for transport?"
        )
    }

    @Test
    fun reports() = capture("reports_with_ask") {
        TabScreen(TopLevelTab.REPORTS) { ReportsContent(SampleData.reports, ReportsActions(onAsk = {})) }
    }

    @Test
    fun search() = capture("transactions_search_with_ask") {
        TransactionsContent(
            state = TransactionSearchState(text = "coffee", isLoading = false, today = now), searchActions = SearchActions(), transactionActions = TransactionActions(),
            onAdd = {}, onNavigateBack = null, onAsk = {}
        )
    }
}
