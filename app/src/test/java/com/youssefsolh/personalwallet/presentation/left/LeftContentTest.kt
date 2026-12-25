package com.youssefsolh.personalwallet.presentation.left

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.presentation.home.transactionsOf
import com.youssefsolh.personalwallet.presentation.navigation.CurrenciesRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.PersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.WalletDetailRoute
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import com.youssefsolh.personalwallet.screenshot.LeftSamples
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone

/** What the card and the page say, and where their lines lead. */
@RunWith(RobolectricTestRunner::class)
class LeftContentTest {

    @get:Rule
    val rule = createComposeRule()

    private val opened = mutableListOf<Any>()
    private val chosen = mutableListOf<PayDay>()
    private var dismissed = 0
    private val previousZone = TimeZone.getDefault()
    private val previousLocale = Locale.getDefault()

    @Before
    fun setRegion() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreRegion() {
        TimeZone.setDefault(previousZone)
        Locale.setDefault(previousLocale)
    }

    private fun showCard(overview: LeftOverview) = rule.setContent {
        LeftCard(overview, onOpen = { opened += LeftRoute }, onPayDayChosen = { chosen += it }, onDismiss = { dismissed++ })
    }

    private fun showPage(overview: LeftOverview, onShownOnHome: (Boolean) -> Unit = {}) = rule.setContent {
        LeftContent(
            state = LeftUiState(overview),
            actions = LeftActions(onOpen = { opened += it }, onPayDayChosen = { chosen += it }, onShownOnHome = onShownOnHome),
            onNavigateBack = {}
        )
    }

    private fun tap(matcher: SemanticsMatcher) {
        rule.onNode(hasScrollAction()).performScrollToNode(matcher)
        rule.onNode(matcher).performClick()
    }

    private fun choose(answer: String) =
        rule.onNode(hasText(answer) and hasClickAction() and hasAnyAncestor(isDialog())).performScrollTo().performClick()

    // The card

    @Test
    fun `the card says how much is left, until when, and how much that is a day`() {
        showCard(LeftSamples.left)
        // All of it is one thing for a screen reader
        rule.onNode(
            hasText("Left until pay day") and hasText("$1,339.82") and hasText("Until Tue, Mar 24, about $133 a day") and hasClickAction()
        ).performClick()
        assertThat(opened).containsExactly(LeftRoute)
    }

    @Test
    fun `when it is not enough the card says what is missing, without a minus`() {
        showCard(LeftSamples.missing)
        rule.onNode(
            hasText("Missing until pay day") and hasText("$142.35") and hasText("Until Tue, Mar 24, if nothing more comes in") and
                hasText("Left out, because there is no exchange rate: LBP")
        ).assertExists()
    }

    @Test
    fun `on the day before pay day it does not count days`() {
        showCard(LeftSamples.lastDay)
        rule.onNodeWithText("For today. Tomorrow is pay day.").assertExists()
    }

    @Test
    fun `while the pay is due the card says so`() {
        showCard(LeftSamples.payDue)
        rule.onNode(hasText("$0.80") and hasText("Your pay is due. It counts once it has been added.")).assertExists()
    }

    // The question

    @Test
    fun `a recurring income is chosen as the pay with one tap`() {
        showCard(LeftSamples.question)
        rule.onNodeWithText("1st of the month").assertDoesNotExist()
        rule.onNodeWithText("Salary · Wed, Mar 25").performClick()
        assertThat(chosen).containsExactly(PayDay.Income("salary"))
        assertThat(opened).isEmpty()
    }

    @Test
    fun `without a recurring income the usual days take one tap`() {
        showCard(LeftSamples.questionWithoutIncomes)
        rule.onNodeWithText("1st of the month").performClick()
        rule.onNodeWithText("Last day of the month").performClick()
        assertThat(chosen).containsExactly(PayDay.DayOfMonth(1), PayDay.DayOfMonth(31)).inOrder()
    }

    @Test
    fun `the question can be sent away`() {
        showCard(LeftSamples.question)
        rule.onNodeWithContentDescription("Don't ask again").performClick()
        assertThat(dismissed).isEqualTo(1)
        assertThat(chosen).isEmpty()
    }

    @Test
    fun `any other day of the month can be chosen`() {
        showCard(LeftSamples.questionWithoutIncomes)
        rule.onNodeWithText("Another day").performClick()
        choose("Another day of the month")
        choose("15")
        rule.onNodeWithText("In a month with fewer days it is the last day.").assertDoesNotExist()
        rule.onNodeWithText("Save").performClick()
        assertThat(chosen).containsExactly(PayDay.DayOfMonth(15))
        rule.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun `whoever is paid every two weeks picks the next pay day`() {
        showCard(LeftSamples.question)
        rule.onNodeWithText("Another day").performClick()
        choose("Every two weeks")
        // The calendar opens with today
        rule.onNodeWithText("Cancel").performClick()
        choose("Every week")
        rule.onNodeWithText("OK").performClick()
        assertThat(chosen).containsExactly(PayDay.EveryWeeks(1, LocalDate.of(2026, 3, 15).toEpochDay()))
    }

    // The page

    @Test
    fun `every line of the page says what it is and leads to where there is more about it`() {
        showPage(LeftSamples.left)

        tap(hasContentDescription("Everyday account, $2,450.75"))
        tap(hasContentDescription("Travel fund, $695.87, €640.20"))
        // A bill that is due can be added or skipped, what comes later can be changed
        tap(hasContentDescription("Electricity, -$84.20, Sun, Mar 8, not added yet"))
        tap(hasContentDescription("Cleaning, -$60.00, 2 times, first on Mon, Mar 16"))
        tap(hasContentDescription("Rent/mortgage, -$1,200.00, Fri, Mar 20"))
        tap(hasContentDescription("Train tickets, -$58.70, Sat, Mar 21, €54.00"))
        tap(hasContentDescription("Transfer to", substring = true) and hasContentDescription("-$150.00", substring = true))
        tap(hasContentDescription("Maya, -$120.00, You owe · Sun, Mar 22"))
        tap(hasContentDescription("Gas & fuel, -$30.23, $51.20 of $60.00 spent, For the next period: $21.43"))
        tap(hasContentDescription("Child benefit, $200.00, Fri, Mar 20"))

        assertThat(opened).containsExactly(
            WalletDetailRoute("w1"),
            WalletDetailRoute("w3"),
            BillRoute("power"),
            EditRecurringRoute("cleaning"),
            EditRecurringRoute("rent"),
            EditRecurringRoute("train"),
            EditRecurringRoute("save"),
            PersonDebtRoute("maya"),
            transactionsOf(LeftSamples.left.left!!.budgets.first { it.status.budget.id == "b-expense_fuel" }.status),
            EditRecurringRoute("benefit")
        ).inOrder()
    }

    @Test
    fun `the parts of the page add up to the number, and are headings`() {
        showPage(LeftSamples.left)
        val list = rule.onNode(hasScrollAction())
        for (part in listOf(
            "In your wallets, $3,231.62", "Planned before pay day, -$1,697.90", "Still in your budgets, -$193.90",
            "Left until pay day, $1,339.82", "Not counted yet"
        )) {
            list.performScrollToNode(hasContentDescription(part) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        }
        list.performScrollToNode(hasText("Not counted: 🏔️ Summer in Norway and Market stall"))
        list.performScrollToNode(hasText("Nothing more in: Restaurants & bars"))
        list.performScrollToNode(hasText("Amounts in other currencies are converted to USD at the saved exchange rates."))
    }

    @Test
    fun `budgets inside each other say what is counted where`() {
        showPage(LeftSamples.budgetsInside)
        val list = rule.onNode(hasScrollAction())
        for (line in listOf(
            "Restaurants & bars, -$50.00, $65.00 of $150.00 spent, Days before pay day: 10 of 17",
            "Food & dining, -$137.65, $281.00 of $600.00 spent, Days before pay day: 10 of 17, Counted above: $50.00 (Restaurants & bars)",
            "All spending, -$239.35, $964.90 of $1,800.00 spent, Planned payments: $109.20, Days before pay day: 10 of 17, " +
                "Counted above: $187.65 (Food & dining)"
        )) {
            list.performScrollToNode(hasContentDescription(line))
        }
    }

    @Test
    fun `what has no exchange rate is named, with the way to one`() {
        showPage(LeftSamples.missing)
        rule.onNode(hasScrollAction()).performScrollToNode(
            hasText("Left out, because there is no exchange rate: Old account (LBP)")
        )
        tap(hasText("Set exchange rate"))
        assertThat(opened).containsExactly(CurrenciesRoute)
    }

    @Test
    fun `pay that is due can be added from the page`() {
        showPage(LeftSamples.payDue)
        tap(hasContentDescription("Salary, $3,200.00, Today, not added yet"))
        assertThat(opened).containsExactly(BillRoute("salary"))
    }

    @Test
    fun `the pay day can be changed on the page, and the card sent away or brought back`() {
        val shown = mutableListOf<Boolean>()
        showPage(LeftSamples.left, onShownOnHome = { shown += it })
        tap(hasText("Wed, Mar 25 · Salary"))
        rule.onNode(hasText("Salary") and hasAnyAncestor(isDialog())).assertIsSelected()
        choose("My next recurring income")
        assertThat(chosen).containsExactly(PayDay.NextIncome)

        tap(hasText("Show on Home"))
        assertThat(shown).containsExactly(false)
    }

    @Test
    fun `without a pay day the page asks for it`() {
        showPage(LeftSamples.question.copy(isOnHome = false))
        rule.onNodeWithContentDescription("Don't ask again").assertDoesNotExist()
        rule.onNodeWithText("Another day").performClick()
        choose("The day my month starts")
        assertThat(chosen).containsExactly(PayDay.MonthStart)
    }
}
