package com.youssefsolh.personalwallet.presentation.amounts

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.presentation.compare.CompareActions
import com.youssefsolh.personalwallet.presentation.compare.CompareContent
import com.youssefsolh.personalwallet.presentation.deleted.DeletedActions
import com.youssefsolh.personalwallet.presentation.deleted.DeletedContent
import com.youssefsolh.personalwallet.presentation.fee.FeeFactContent
import com.youssefsolh.personalwallet.presentation.goals.GoalActions
import com.youssefsolh.personalwallet.presentation.goals.GoalContent
import com.youssefsolh.personalwallet.presentation.goals.GoalNavigation
import com.youssefsolh.personalwallet.presentation.goals.GoalUiState
import com.youssefsolh.personalwallet.presentation.goals.GoalsContent
import com.youssefsolh.personalwallet.presentation.goals.GoalsSummary
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckActions
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckContent
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.HomeUiState
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsContent
import com.youssefsolh.personalwallet.presentation.home.TransactionSearchState
import com.youssefsolh.personalwallet.presentation.home.TransactionsContent
import com.youssefsolh.personalwallet.presentation.left.LeftActions
import com.youssefsolh.personalwallet.presentation.left.LeftCard
import com.youssefsolh.personalwallet.presentation.left.LeftContent
import com.youssefsolh.personalwallet.presentation.left.LeftUiState
import com.youssefsolh.personalwallet.presentation.loans.Correction
import com.youssefsolh.personalwallet.presentation.loans.LoanActions
import com.youssefsolh.personalwallet.presentation.loans.LoanContent
import com.youssefsolh.personalwallet.presentation.loans.LoanFormActions
import com.youssefsolh.personalwallet.presentation.loans.LoanFormContent
import com.youssefsolh.personalwallet.presentation.loans.LoanPaymentActions
import com.youssefsolh.personalwallet.presentation.loans.LoanPaymentContent
import com.youssefsolh.personalwallet.presentation.loans.LoansContent
import com.youssefsolh.personalwallet.presentation.people.PersonActions
import com.youssefsolh.personalwallet.presentation.people.PersonContent
import com.youssefsolh.personalwallet.presentation.people.PersonNavigation
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentActions
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentContent
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentUiState
import com.youssefsolh.personalwallet.presentation.people.PersonUiState
import com.youssefsolh.personalwallet.presentation.people.StatementWords
import com.youssefsolh.personalwallet.presentation.planning.PlanningContent
import com.youssefsolh.personalwallet.presentation.ui.chart.ChartGroup
import com.youssefsolh.personalwallet.presentation.ui.chart.IncomeExpenseChart
import com.youssefsolh.personalwallet.presentation.ui.common.HIDDEN_AMOUNT
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtContent
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportsUiState
import com.youssefsolh.personalwallet.presentation.worth.BelongingActions
import com.youssefsolh.personalwallet.presentation.worth.BelongingContent
import com.youssefsolh.personalwallet.presentation.worth.LoansPart
import com.youssefsolh.personalwallet.presentation.worth.NewValue
import com.youssefsolh.personalwallet.presentation.worth.WorthContent
import com.youssefsolh.personalwallet.screenshot.CompareSamples
import com.youssefsolh.personalwallet.screenshot.DeletedSamples
import com.youssefsolh.personalwallet.screenshot.EntrySampleData
import com.youssefsolh.personalwallet.screenshot.GoalSampleData
import com.youssefsolh.personalwallet.screenshot.HomeSamples
import com.youssefsolh.personalwallet.screenshot.LeftSamples
import com.youssefsolh.personalwallet.screenshot.LoanSamples
import com.youssefsolh.personalwallet.screenshot.PeopleSamples
import com.youssefsolh.personalwallet.screenshot.PlanningSampleData
import com.youssefsolh.personalwallet.screenshot.SampleData
import com.youssefsolh.personalwallet.screenshot.TimesSamples
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import java.io.File
import java.math.BigDecimal
import java.util.Locale
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Goes through the main screens with the data of their pictures, and looks for the digits of an amount. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Tall enough to have every line of every list on the screen
@Config(qualifiers = "w400dp-h6000dp-xhdpi")
class HiddenAmountsTest {

    @get:Rule(order = 0)
    val time = FixedTime("UTC", Locale.US)

    @get:Rule(order = 1)
    val shownAmounts = ShownAmounts()

    @get:Rule(order = 2)
    val rule = createComposeRule()

    private var screen by mutableStateOf<Pair<String, @Composable () -> Unit>>("" to {})

    @Before
    fun showScreen() = rule.setContent {
        PersonalWalletTheme {
            SpokenAmounts()
            // Each screen begins anew, with a state of its own
            key(screen.first) { screen.second() }
        }
    }

    private fun show(name: String, content: @Composable () -> Unit) {
        screen = name to content
        rule.waitForIdle()
    }

    private fun setHidden(hidden: Boolean) {
        areAmountsHidden = hidden
        rule.waitForIdle()
    }

    private fun nodes(): List<SemanticsNode> {
        fun SemanticsNode.withChildren(): List<SemanticsNode> = listOf(this) + children.flatMap { it.withChildren() }
        return rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { it.withChildren() }
    }

    /** Everything written on the screen, and everything written for screen readers. */
    private fun texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            listOfNotNull(node.config.getOrNull(SemanticsProperties.StateDescription))
    }

    /** What is left of a text without the numbers that are not amounts. */
    private fun withoutOtherNumbers(text: String): String = NOT_AMOUNTS.fold(text) { rest, pattern -> pattern.replace(rest, "") }

    private fun List<String>.withDigits(): List<String> = filter { text -> withoutOtherNumbers(text).any { it.isDigit() } }

    private val loans = LoanSamples()

    private val screens: Map<String, @Composable () -> Unit> = mapOf(
        "Home" to { Home(HomeSamples.home) },
        "Home with everything" to { Home(HomeSamples.homeFull) },
        "The card about pay day" to {
            Column {
                listOf(LeftSamples.left, LeftSamples.missing).forEach { LeftCard(it, onOpen = {}, onPayDayChosen = {}, onDismiss = {}) }
            }
        },
        "What is left until pay day" to { Left(LeftSamples.left) },
        "What is missing until pay day" to { Left(LeftSamples.missing) },
        "Transactions" to { Transactions(HomeSamples.transactionsTab) },
        "What a search finds" to { Transactions(HomeSamples.found) },
        "An expense" to { Details("shop") },
        "A transfer" to { Details("rest") },
        "A transfer with a fee" to {
            TransactionDetailsContent(HomeSamples.listed("saved"), {}, {}, {}, {}, fee = { FeeFactContent(DeletedSamples.fee) })
        },
        "A wallet" to {
            WalletDetailContent(
                state = HomeSamples.walletDetail, actions = WalletDetailActions(), searchActions = SearchActions(),
                transactionActions = TransactionActions(), onNavigateBack = {}, onAddTransaction = {}, onTransfer = {}, onEditWallet = {}
            )
        },
        "What was deleted" to { DeletedContent(DeletedSamples.chosen, DeletedActions(), onNavigateBack = {}) },
        "The balance check" to { BalanceCheckContent(HomeSamples.balanceCheck, BalanceCheckActions(), onNavigateBack = {}) },
        "Reports" to { Reports(HomeSamples.reports) },
        "Reports of a year" to { Reports(SampleData.reportsYear) },
        "Planning" to {
            PlanningContent(
                state = PlanningSampleData.planning,
                onOpen = {},
                goals = { GoalsSummary(GoalSampleData.overview, onOpenGoal = {}, onOpenGoals = {}) }
            )
        },
        "Budgets" to { BudgetsContent(PlanningSampleData.budgets, BudgetsActions(), onNavigateBack = {}) },
        "Bills" to { RecurringListContent(PlanningSampleData.recurring, RecurringListActions(), onNavigateBack = {}) },
        "Instalments" to { RecurringListContent(TimesSamples.list, RecurringListActions(), onNavigateBack = {}) },
        "Debts" to {
            DebtListContent(
                state = SampleData.debts, people = PeopleSamples.list, actions = DebtListActions(),
                onNavigateBack = {}, onAddDebt = {}, onOpenPerson = {}
            )
        },
        "All debts with one person" to { Person(PeopleSamples.person) },
        "Debts with one person in several currencies" to { Person(PeopleSamples.personSeveralCurrencies) },
        "Settling up" to { Payment(PeopleSamples.settleUp) },
        "A debt" to { PersonDebtContent(SampleData.personDebt, PersonDebtActions(), onNavigateBack = {}, onEdit = {}) },
        "Goals" to { GoalsContent(GoalSampleData.list, onNavigateBack = {}, onAddGoal = {}, onOpenGoal = {}, onRetry = {}) },
        "A goal" to { Goal(GoalSampleData.detail) },
        "A goal that is reached" to { Goal(GoalSampleData.reached) },
        "Loans" to { LoansContent(loans.list, onNavigateBack = {}, onAdd = {}, onOpen = {}, onRetry = {}) },
        "Loans on the Planning tab" to { LoansPart(loans.list, onOpen = {}) },
        "A loan with all its payments and what more would change" to {
            LoanContent(loans.page.copy(effect = loans.pageWithMore.effect), LoanActions(), startsWithPlan = true)
        },
        "A new loan" to { LoanContent(loans.new, LoanActions()) },
        "A loan that is paid off" to { LoanContent(loans.paidOff, LoanActions()) },
        "Everything the user owns" to { Worth(asTable = false) },
        "Everything the user owns, month by month" to { Worth(asTable = true) },
        "Something the user owns" to { BelongingContent(loans.belonging, BelongingActions()) }
    )

    @Composable
    private fun Worth(asTable: Boolean) =
        WorthContent(loans.worth, onNavigateBack = {}, onAdd = {}, onOpen = { _, _ -> }, onRetry = {}, startsWithTable = asTable)

    @Composable
    private fun Home(state: HomeUiState) = HomeContent(state, HomeActions(), TransactionActions())

    @Composable
    private fun Left(overview: LeftOverview) = LeftContent(LeftUiState(overview), LeftActions(), onNavigateBack = {})

    @Composable
    private fun Transactions(state: TransactionSearchState) =
        TransactionsContent(state, SearchActions(), TransactionActions(), onAdd = {}, onNavigateBack = null)

    @Composable
    private fun Details(id: String) = TransactionDetailsContent(HomeSamples.listed(id), {}, {}, {}, {})

    @Composable
    private fun Reports(state: ReportsUiState) = ReportsContent(state, ReportsActions())

    @Composable
    private fun Person(state: PersonUiState) = PersonContent(state, PersonActions(), PersonNavigation())

    @Composable
    private fun Payment(state: PersonPaymentUiState) = PersonPaymentContent(state, PersonPaymentActions(), onNavigateBack = {})

    @Composable
    private fun Goal(state: GoalUiState) = GoalContent(state, GoalActions(), GoalNavigation())

    @Test
    fun `on no main screen a digit of an amount is left`() {
        val left = screens.mapValues { (name, content) ->
            setHidden(false)
            show(name, content)
            val shown = texts()
            assertWithMessage("Amounts on $name").that(shown.withDigits()).isNotEmpty()

            // The same screen, which nobody has told about it
            setHidden(true)
            val found = texts().withDigits()
            assertWithMessage("Dots on $name").that(texts().filter { HIDDEN_AMOUNT in it }).isNotEmpty()

            setHidden(false)
            assertWithMessage("$name afterwards").that(texts()).isEqualTo(shown)
            found
        }
        assertThat(left.filterValues { it.isNotEmpty() }).isEmpty()
    }

    /** Some lines are one sentence for screen readers, and what is written in them is not among the texts. */
    @Test
    fun `while amounts are hidden not one is even written`() {
        setHidden(true)
        mockkObject(MoneyFormatter)
        try {
            screens.forEach { (name, content) ->
                show(name, content)
                // An empty field for an amount shows a zero as an example
                verify(exactly = 0) { MoneyFormatter.format(match { it.signum() != 0 }, any(), any()) }
                verify(exactly = 0) { MoneyFormatter.formatSigned(any(), any(), any(), any()) }
            }
            setHidden(false)
            verify { MoneyFormatter.format(any(), any(), any()) }
        } finally {
            unmockkObject(MoneyFormatter)
        }
    }

    @Test
    fun `nor in the table of a report, nor when a pair of bars is picked`() {
        show("Reports", screens.getValue("Reports"))
        rule.onNodeWithContentDescription("Show as table").performClick()
        setHidden(true)
        assertThat(texts().withDigits()).isEmpty()
        assertThat(texts().filter { it.startsWith("Mar 1") && it.endsWith("income •••, expenses •••") }).isNotEmpty()
    }

    /** The numbers beside a chart are drawn, not written, so they are not among the texts. */
    @Test
    fun `the numbers beside the chart tell nothing about how much it is`() {
        fun picture(name: String, factor: String): Bitmap {
            val groups = listOf("0" to "1486", "3200" to "392", "450" to "305").mapIndexed { index, (income, expense) ->
                ChartGroup("Week $index", BigDecimal(income) * BigDecimal(factor), BigDecimal(expense) * BigDecimal(factor))
            }
            show(name) { IncomeExpenseChart(groups, selectedIndex = null, onSelectedIndexChange = {}, description = "chart") }
            return rule.onNodeWithContentDescription("chart").captureToImage().asAndroidBitmap()
        }
        assertThat(picture("small", "1").sameAs(picture("large", "10"))).isFalse()
        setHidden(true)
        assertThat(picture("small", "1").sameAs(picture("large", "10"))).isTrue()
    }

    @Test
    fun `what the user is typing stays visible, and what comes of it`() {
        setHidden(true)
        show("A transfer to another currency") {
            AddTransactionContent(
                state = EntrySampleData.transferBetweenCurrencies.copy(receivedInput = "180"), actions = AddTransactionActions(),
                onNavigateBack = {}, onNavigateToAddCategory = {}
            )
        }
        val typed = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
        assertThat(typed).containsAtLeast("200", "180")
        assertThat(texts()).contains("At the saved rate: €184.00")
        // But not what is in the wallets
        assertThat(texts()).contains("Balance: •••")
        assertThat(texts().filter { "2,450" in it }).isEmpty()
    }

    @Test
    fun `on the page for a comparison only the balance that was typed is left`() {
        setHidden(true)
        show("A comparison with the bank") {
            CompareContent(CompareSamples.difference, CompareActions(), TransactionActions(), onNavigateBack = {})
        }
        assertThat(texts().withDigits()).containsExactly("2,388.00")
        assertThat(texts()).contains("••• less than what you marked")
    }

    @Test
    fun `on the page for a payment only the amount in its field is left`() {
        setHidden(true)
        show("A payment for several debts") { Payment(PeopleSamples.payment) }
        assertThat(texts().withDigits()).containsExactly("100")
        assertThat(texts().filter { HIDDEN_AMOUNT in it }).isNotEmpty()
    }

    @Test
    fun `the forms of a loan tell nothing but what is in their fields and comes of it`() {
        setHidden(true)
        show("A payment") { LoanPaymentContent(loans.payment, LoanPaymentActions(), onNavigateBack = {}) }
        assertThat(texts().withDigits()).containsExactly("350.37", "54.52", "Pays back \$295.85. After that, ••• is left.")

        show("An extra payment") { LoanPaymentContent(loans.payment.copy(isExtra = true, amount = "500"), LoanPaymentActions(), onNavigateBack = {}) }
        assertThat(texts().withDigits()).containsExactly("500", "Pays back \$500.00. After that, ••• is left.")

        show("What more would change") { LoanContent(loans.pageWithMore, LoanActions()) }
        assertThat(texts().withDigits()).containsExactly("50", "1,000")
        assertThat(texts()).contains("About ••• less interest")

        show("A new loan") { LoanFormContent(loans.form, LoanFormActions(), onChooseCurrency = {}, onNavigateBack = {}) }
        assertThat(texts()).contains("About \$350.37 a month")

        // Of a running loan the debt is not on the form, and its plan would tell it
        show("A running loan") { LoanFormContent(loans.form.copy(isEditMode = true), LoanFormActions(), onChooseCurrency = {}, onNavigateBack = {}) }
        assertThat(texts().withDigits()).containsExactly("350.37")
        assertThat(texts()).containsAtLeast("About ••• a month", "Interest still to pay: about •••", "Balance: •••")
    }

    @Test
    fun `the dialogs of a loan and of a thing have only what is typed in them`() {
        setHidden(true)
        // Their field has the focus, and its cursor would blink for ever
        rule.mainClock.autoAdvance = false
        show("What is left of a loan") { LoanContent(loans.page.copy(correction = Correction("10700")), LoanActions()) }
        rule.mainClock.advanceTimeBy(1_000)
        assertThat(texts().withDigits()).containsExactly("10,700")
        show("A new value") {
            BelongingContent(loans.belonging.copy(newValue = NewValue("1310", day = loans.belonging.today)), BelongingActions())
        }
        rule.mainClock.advanceTimeBy(1_000)
        assertThat(texts().withDigits()).containsExactly("1,310")
    }

    /** It is for somebody else, who could do nothing with dots. */
    @Test
    fun `a summary that is sent to somebody has its amounts`() {
        setHidden(true)
        val statement = PeopleSamples.statement
        val words = StatementWords(ApplicationProvider.getApplicationContext(), statement.units)
        val text = words.textOf(words.linesOf(statement.statement!!))
        assertThat(text).contains("$")
        assertThat(text).doesNotContain(HIDDEN_AMOUNT)
    }

    // For screen readers

    /** What a screen reader says for everything in all windows, a description before a text. */
    private fun spoken(): List<String> = nodes().flatMap { node ->
        val provider = (node.root as ViewRootForTest).view.accessibilityNodeProvider
        // A part of a line that is read out as one has a node with another number for that
        listOf(node.id, node.id + 1_000_000_000, node.id + 2_000_000_000).mapNotNull { id ->
            provider.createAccessibilityNodeInfo(id)?.let { it.contentDescription ?: it.text }?.toString()
        }
    }

    @Test
    fun `a screen reader says that an amount is hidden`() {
        show("Home", screens.getValue("Home"))
        assertThat(spoken()).containsAtLeast("$16,031.62", "Weekly shop, Expense $84.30, Groceries, Everyday account, Today, with a photo")

        setHidden(true)
        assertThat(spoken()).containsAtLeast("hidden", "Weekly shop, Expense hidden, Groceries, Everyday account, Today, with a photo")
        assertThat(spoken().filter { HIDDEN_AMOUNT in it }).isEmpty()

        setHidden(false)
        assertThat(spoken().filter { "hidden" in it }).isEmpty()
    }

    @Test
    fun `also in a sheet and in a menu, which are windows of their own`() {
        setHidden(true)
        show("Home", screens.getValue("Home"))
        rule.onNode(hasContentDescription("Weekly shop", substring = true)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit").assertExists()
        assertThat(spoken().filter { HIDDEN_AMOUNT in it }).isEmpty()
        assertThat(spoken()).contains("hidden")

        show("A field for a wallet") {
            WalletDropdown(label = "From", selected = null, wallets = SampleData.wallets, onSelected = {})
        }
        rule.onNode(hasText("From") and hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Travel fund").assertExists()
        assertThat(spoken().filter { HIDDEN_AMOUNT in it }).isEmpty()
        assertThat(spoken().count { it == "hidden" }).isEqualTo(SampleData.wallets.size)
    }

    @Test
    fun `dots that somebody has typed are read as they are`() {
        show("A name") {
            Column {
                Text("Party •••", style = MaterialTheme.typography.bodyLarge)
                Text(formatMoney(BigDecimal.TEN, MoneyUnit("$")))
            }
        }
        assertThat(spoken()).containsAtLeast("Party •••", "$10.00")
    }

    /** A screen that writes an amount in another way would go on showing it. */
    @Test
    fun `every amount is written by the functions in Formatting`() {
        val others = File("src/main/java").walkTopDown()
            .filter { it.isFile && it.name !in setOf("Formatting.kt", "MoneyFormatter.kt") }
            .filter { file -> Regex("""MoneyFormatter\.format""").containsMatchIn(file.readText()) }
            .map { it.name }.toList()
        assertThat(others).isEmpty()
        // The search does look at the right files
        assertThat(File("src/main/java").walkTopDown().any { it.name == "HomeScreen.kt" }).isTrue()
    }

    private companion object {
        const val MONTH = "(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*"

        /** Dates, percentages and how many of something there are. */
        val NOT_AMOUNTS = listOf(
            """\d+(\.\d+)?%""",
            """$MONTH 20\d\d""",
            """$MONTH \d{1,2}( – ($MONTH )?\d{1,2})?(, 20\d\d)?""",
            """^20\d\d$""",
            """\d{1,2}:\d{2}""",
            """Days before pay day: \d+ of \d+""",
            """\b\d+ (of \d+ done|times?|transactions?|days?|active|settled|finished|more( days?)?|open debts?|earlier (payments?|debts?)|people|person|payments left|months sooner)\b""",
            // On the button for the filters
            """^\d$"""
            // The spaces around the dash of a date are narrower than others
        ).map { Regex(it.replace(" ", "[ \u00A0\u2009\u202F]")) }
    }
}
